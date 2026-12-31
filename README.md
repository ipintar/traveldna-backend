# TravelDNA Backend

API requests now require Supabase user authentication. See [Supabase Auth and private trips](#supabase-auth-and-private-trips) before manual API testing. PostgreSQL remains local for this development step.

Java REST API for the TravelDNA travel planning app. The companion Android/iOS application is maintained separately in [traveldna-mobile](https://github.com/ipintar/traveldna-mobile).

## Stack

| Technology | Version / policy |
| --- | --- |
| Java | 25 LTS; verified with Eclipse Temurin 25.0.5.1 |
| Spring Boot | 4.2.0 |
| Maven / Wrapper | 3.9.16 / 3.3.4 |
| PostgreSQL image | postgres:18.7-bookworm |
| Lombok | 1.18.48, managed by Spring Boot; compile-time annotation processing only |
| Persistence | Spring Data JPA, Hibernate, Flyway |
| HTTP / validation | Spring MVC, Jakarta Bean Validation, Problem Details |
| Tests | JUnit, AssertJ, Testcontainers; Spring Boot dependency management |

Maven 3.9.16 is used because the installed IntelliJ IDEA 2025.3.3 importer fails with Maven 3.10.2. Spring Boot manages dependency and plugin versions. PostgreSQL uses a fixed supported 18.x version. Sources: [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html), [Maven releases](https://maven.apache.org/docs/history.html), [PostgreSQL image](https://hub.docker.com/_/postgres).

Lombok removes repetitive getters and constructor wiring: entities use `@Getter` and a protected `@NoArgsConstructor`; services/controllers use `@RequiredArgsConstructor` with final dependency fields. DTOs remain Java records and entity update methods remain explicit. Avoid `@Data` and blanket setters on JPA entities so generated equality, string output, and unrestricted mutation do not bypass intentional entity behavior. The compiler processor is configured explicitly for JDK 25; Lombok is provided-only and excluded from the executable JAR. Generated methods are ordinary Java methods with no runtime reflection or Lombok initialization. Sources: [Lombok Maven setup](https://projectlombok.org/setup/maven), [generated getters](https://projectlombok.org/features/GetterSetter), [release notes](https://projectlombok.org/changelog).

## Local development

Backend Java code is grouped by layer under `com.traveldna.backend`: `controller` for REST endpoints, `service` for use cases and transactions, `repository` for persistence queries, `entity` for JPA entities, and `model` for API requests and responses. Additional packages are introduced only when needed.

Install JDK 25 and Docker Desktop with the Linux engine running. Open pom.xml in IntelliJ, choose Temurin 25 for Project SDK, Module SDK, Maven importer/runner, and the application run configuration. Use the Maven Wrapper. Set the working directory to this repository root.

An ignored .env file is already copied from the original local project. On a fresh checkout, copy .env.example to .env and set a unique DB_PASSWORD. Do not commit .env. Spring imports it as properties relative to the working directory; Docker Compose reads the same file. Environment variables take precedence.

From the repository root in PowerShell:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-25.0.5.10002-hotspot'
docker compose up -d --wait
.\mvnw.cmd spring-boot:run
```

Alternatively run com.traveldna.backend.TravelDnaApplication from IntelliJ. Stop the old monorepo backend first to avoid a port 8080 conflict. On macOS/Linux, use sh ./mvnw and your local JDK path.

Default addresses: backend http://127.0.0.1:8080, database localhost:5433, database/user traveldna. Password: DB_PASSWORD in .env. Configure DB_HOST, DB_PORT, DB_NAME, DB_USER, DB_PASSWORD, SERVER_ADDRESS, and SERVER_PORT as needed. The emulator accesses the host backend through http://10.0.2.2:8080. No CORS configuration is needed for the native mobile client.

The Compose project name remains traveldna, reusing the existing traveldna_postgres-data volume; splitting repositories does not create or delete the development database. The volume is mounted at /var/lib/postgresql for PostgreSQL 18. Stop containers with docker compose down, keeping the data. Database initialization variables do not change credentials on an existing volume.

## Database and API

Flyway owns schema changes; Hibernate uses ddl-auto=validate and open-in-view=false. Migration V1 creates schema traveldna; V2 creates traveldna.trips; V3 adds activities and the trip/day/time index; V4 adds optional activity location fields without changing existing activity data. Flyway history is explicitly stored in public.flyway_schema_history to keep repeated starts reliable. In pgAdmin connect to localhost:5433 as traveldna using the .env password, then inspect Schemas > traveldna > Tables.

| Method | Path | Behavior |
| --- | --- | --- |
| GET | /api/places/search?query=Colosseum%2C%20Rome | Up to five place suggestions; 400 invalid query, 429 rate/budget limit, 503 unavailable/unconfigured, 502/504 provider failure/timeout |
| GET | /actuator/health | 200 with status UP; includes database health without internal details |
| POST | /api/trips | 201 with a trip and Location header |
| GET | /api/trips | 200 array, sorted by startDate, name, UUID; empty array when no trips |
| GET | /api/trips/{id} | 200 for a trip, 404 if missing; invalid UUID returns 400 |
| DELETE | /api/trips/{id} | 204 with no body; removes the trip and all its activities; 404 if missing |
| PUT | /api/trips/{id} | 200 with the saved trip; 400 for invalid input, 404 if missing, 409 if dates exclude activities |
| POST | /api/trips/{id}/activities | 201 with the persisted activity; 400 for invalid input, 404 for a missing trip |
| GET | /api/trips/{id}/activities/{activityId} | 200 with a single activity for reviewing saved state; 404 if missing or under another trip |
| GET | /api/trips/{id}/activities?date=YYYY-MM-DD&page=0&size=50 | 200 with a bounded page of the selected day's activities; 404 for a missing trip |

```json
{
  "name": "Zagreb weekend",
  "startDate": "2027-01-15",
  "endDate": "2027-01-17"
}
```

Responses add a generated UUID id. Names are stripped and must contain 1–120 characters. Dates are required ISO calendar dates and endDate must not precede startDate. Same-day and past trips are allowed. Database constraints also reject nulls, blank names, and reversed dates. Validation/malformed input returns 400 with application/problem+json. Supabase authentication, ownership and trip-list pagination are described below. The server is configured for local development.

### Editing a trip

PUT `/api/trips/{id}` accepts the same name/startDate/endDate body and validation as POST, using the existing request model. Expanding or moving an empty trip is allowed. Shortening a trip is allowed only if every activity remains within the new inclusive range. Otherwise the server returns 409 with application/problem+json and changes neither the trip nor its activities. Activities are never moved or deleted automatically.

Trip updates and activity creation/update acquire the same parent trip row lock before validating dates. This prevents a concurrent activity write from escaping a shortened range. Existence queries use the existing trip/day index without loading activity collections. No migration or dependency changes are required. Concurrent trip edits use last-write-wins semantics.

### Activities

Create an activity using the selected date and a local, minute-precision clock time. Times are not instants and are not converted between timezones:

```json
{
  "date": "2027-01-15",
  "name": "Museum visit",
  "startTime": "09:00",
  "notes": "Tickets booked"
}
```

The date must be within the trip, inclusive. The trimmed name must have 1–120 characters; startTime must be HH:mm from 00:00 to 23:59. Optional plain-text notes are trimmed, limited to 1,000 characters, and normalized to null when blank. Responses add id and retain the same date/name/startTime/notes fields. Multiple activities may share a time.

The day query sorts by startTime, then UUID. The response is `{ "items": [], "page": 0, "size": 50, "hasNext": false }` for a valid empty day. Page is zero-based, size defaults to 50 and is capped at 100. Spring Data resolves Pageable, normalizes negative pages to zero, and replaces non-positive sizes with the default. Offsets beyond the JPA integer offset limit are rejected. A Slice query fetches one extra row instead of calculating a total count; total elements/pages are intentionally omitted for the timeline. Client sort parameters do not override the stable timeline order. Missing trips return 404; malformed queries and dates outside the trip return 400. Refresh the first page after changes; offset pages do not promise a live snapshot across concurrent inserts. POST is not idempotent and must not be automatically retried after an ambiguous response.

PUT `/api/trips/{tripId}/activities/{activityId}` replaces the activity fields using the same JSON body and validation as creation; it returns 200 with the saved activity. The date may be changed within the parent trip. DELETE at the same path returns 204 with no body. Both operations return 404 for an unknown activity or an activity belonging to another trip. Updates and deletion lock the matching database row for the transaction; concurrent updates use last-write-wins semantics. No schema migration is required. The request model is shared with creation to keep field normalization and validation identical.

GET `/api/trips/{tripId}/activities/{activityId}` returns one activity by its stable ID, regardless of its day. The parent trip ID scopes the query; unknown activities or a different trip return 404, and malformed UUIDs return 400. The mobile app uses this bounded lookup to review an uncertain move without scanning paginated days. It does not acquire a write lock or change data. Moving an activity continues to use the existing PUT body with a different date; identity, time, name, and notes are retained when those fields are unchanged. Existing parent locking protects moves against concurrent trip shortening.

### Deleting a trip

DELETE `/api/trips/{id}` acquires the same parent row lock as trip edits and activity writes, bulk-deletes the trip's activities, then deletes the trip in one transaction. Activities are not loaded into memory and the existing trip/day index supports the bulk delete. A rollback preserves both the trip and its activities. Success returns 204 with an empty body; missing trips return 404, and invalid UUIDs return 400. Concurrent creates/edits either complete before deletion or return 404 after it. There is no restore/archive endpoint and no new schema migration.

### Place search and API key setup

1. Sign in at [Geoapify My projects](https://myprojects.geoapify.com/) and create a project for TravelDNA. Open its API keys tab and copy the key.
2. Add `GEOAPIFY_API_KEY=your_key_here` as a new line in the existing ignored backend `.env` file. Do not replace the file: it also holds local database settings. Use the plain value without wrapping quotes, and never commit or paste the key into chat/logs.
3. Restart the backend from this repository root so `.env` is loaded. Flyway applies V4 automatically. Without a key the backend still starts and all trip/activity operations remain available; only place search returns 503.
4. Run the mobile app, open Add/Edit activity, and search for a place plus a city, for example `Colosseum, Rome`. Select a result before saving. The API key is never part of the mobile build or response.

GET `/api/places/search?query=...` trims the query and accepts 3–200 characters. The Java HTTP client calls the documented Geoapify Forward Geocoding endpoint with the complete query, five results, and English language. The default IP-based country preference is preserved. Forward geocoding avoids address autocomplete suggestions dominated by a trailing input fragment; incomplete city names and misspellings can still produce different matches. Only validated placeId/name/address/latitude/longitude fields are returned. The backend filters incomplete results, deduplicates IDs, does not follow redirects, uses a 2-second connect / 4-second request timeout, and returns sanitized errors without provider bodies, request URIs, or key-bearing exception causes.

The default per-process limiter allows one upstream call per 250 ms (at most four per second) and 2,500 attempts per UTC day. Limits can be changed through `GEOAPIFY_REQUESTS_PER_SECOND` (1–5) and `GEOAPIFY_DAILY_LIMIT`. There are no automatic retries or new SDK dependencies. Counts are in memory, reset on restart, and do not coordinate multiple backend instances or other projects sharing the same account. Monitor provider usage and use appropriate account-wide limits before scaling deployment. Nearby device-location prioritization is deferred and disabled by default; no device coordinates are used for search. Current free-plan quota and attribution rules are described by [Geoapify pricing](https://www.geoapify.com/pricing/) and [autocomplete documentation](https://apidocs.geoapify.com/docs/geocoding/address-autocomplete/).

Activity requests/responses have an optional `location` object: `{ "placeId": "provider-id", "name": "Colosseum", "address": "Piazza del Colosseo, Rome", "latitude": 41.89021, "longitude": 12.49223 }`. All five fields are required inside a non-null location. Limits are 1,024/200/500 characters for ID/name/address, latitude −90…90 and longitude −180…180. Coordinates use NUMERIC(12,9). A null/omitted location creates no location, or clears it on a full activity PUT; clients must include the saved location when retaining it during edits/moves. The database enforces an all-or-none location. Saving uses the selected snapshot and does not spend another geocoding request. Geoapify/OpenStreetMap attribution is displayed alongside search results and saved places in the app.

Automated provider tests use a local HTTP stub and dummy keys; no real Geoapify key or quota is required. Live provider results and the mobile layout must be checked manually after setting the local key. For a deployed server, restrict the server key to its public egress IP where practical; browser referrer/CORS restrictions are not a substitute for server restrictions.

## Verification

```powershell
.\mvnw.cmd verify
```

Docker must be running. Testcontainers creates an isolated PostgreSQL database on a random port and removes it afterward; development data is never cleared by the tests. The backend test suite covers trip/activity persistence, migrations and reruns, HTTP create/read/list/update/delete, input validation, status codes, database constraints, stable activity ordering, pagination, single-day boundaries, trip date conflicts, concurrent trip/activity writes in both orders, trip deletion/rollback/isolation, concurrent deletion/writes, Pageable bounds and stable sorting, activity moves between boundary days, single-activity review scoped by trip, location validation/persistence/removal, provider errors/timeouts, search limits, and health. Tests passed with JDK 25. Migration V3 was also applied when the local backend was restarted; existing trip reads remained available.

Mockito may emit a dynamic-agent warning on JDK 25; tests still run. Stop an application launched with java -jar before rebuilding the same JAR on Windows to avoid its file lock. No CI/CD or production deployment is configured.

## Repository split

This standalone repository preserves the backend subtree history from the original TravelDNA monorepo. The original repository and checkout are retained as a fallback. Repository-specific documentation and agent instructions live here; mobile changes are tracked only in the companion repository. Coordinate API changes with that client.

Standalone checkout verification on December 15, 2026: Maven Wrapper verify under Temurin 25 completed with BUILD SUCCESS; 16 tests, 0 failures/errors/skips. A process-local maven.repo.local pointed to the existing ignored download cache in the old checkout only to avoid downloading dependencies twice; no project configuration depends on that cache path. All 49 backend/mobile source files transferred across the split were compared to their originals and matched exactly.

### Optional activity duration and category

Activity create/update requests and responses include nullable `durationMinutes` (whole minutes, 1-1440) and `category` (`SIGHTSEEING`, `FOOD_DRINK`, `TRANSPORT`, `ACCOMMODATION`, `SHOPPING`, `OTHER`). Missing/null values mean unset; a full PUT clears either omitted value. Decimal durations and numeric/unknown categories are rejected. V5 adds nullable columns and database constraints, preserving existing rows. No new indexes or database queries are needed.

Duration describes planned local clock time without timezone conversion. An activity remains on its start date, including when its derived finish crosses midnight or the trip's final date. Conflict detection and automatic schedule changes are not included. Restart the backend normally to apply V5; do not edit existing migrations or clear the database. Existing Maven Wrapper verification uses JDK 25 and Docker.

### Advisory activity overlap preview

`POST /api/trips/{tripId}/activities/overlaps` accepts `{ "date": "2027-05-14", "startTime": "09:30", "durationMinutes": 60, "excludeActivityId": null }` and returns `{ "items": [], "hasMore": false }`. Conflict items include id, date, name, startTime and durationMinutes; at most five are returned. The query reads at most six matching rows to establish hasMore, uses the existing trip/day index to restrict candidate start dates, and does not depend on mobile pagination or run a total-count query. No migration or dependency changes are required.

Intervals are half-open: touching endpoints do not conflict. Activities without a duration are excluded. The query checks the previous day and any following day reached by the draft, so existing and proposed overnight activities are covered. An excluded ID must belong to this trip; missing trips/activities return 404 and invalid times, durations or dates outside the trip return 400. A null duration returns an empty preview. The endpoint does not write or lock activities. The preview is advisory and may become stale after concurrent edits; saving remains allowed and existing write behavior is unchanged.

Verification for this change: JDK 25, `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#overlapCheck*' verify` (three targeted integration tests). Restart the backend normally before manual testing.

### Optional activity link

Activity create/update requests and responses include nullable `link`. Blank input is normalized to null; a full PUT clears an omitted/null/blank link. Accepted values are absolute HTTP/HTTPS URLs of at most 2048 characters, without credentials, internal whitespace or control characters, with a valid host and optional port 1-65535. URI syntax and scheme are checked without resolving hosts or sending requests. V6 adds one nullable VARCHAR column and basic database guards; existing activities remain unset. No index, external integration, dependency or version changes are required.

Restart the backend normally to apply V6 before manual testing. Relevant verification on JDK 25: `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#activityLink*' verify` (three targeted tests). The full suite was not rerun.

### Selected-day activity map

`GET /api/trips/{tripId}/activities/map?date=2027-05-14&page=0&size=100` returns `{ "date": "2027-05-14", "items": [], "page": 0, "size": 100, "hasNext": false }`. Items contain `id`, `name`, minute-precision `startTime`, nullable `durationMinutes`, `placeName`, `address`, `latitude` and `longitude`. Only activities with a saved location in that trip/day are selected. This projection excludes notes, links and provider IDs, independently of timeline pagination. Pageable size is capped at 100 and ordering is fixed to startTime/id; Slice reads one extra row for hasNext without a count query. The existing trip/day/time index supports the query; no migration, dependency or version change is needed.

Missing trips return 404; missing/invalid dates, dates outside the trip and overflowing offsets return 400. Concurrent edits can shift offset-based pages; Refresh resets the mobile map to current data. The mobile app loads pages explicitly and caps retained markers at 500 with a visible partial-results notice. Tiles are loaded directly by MapLibre from OpenFreeMap, so this endpoint never forwards tile requests or exposes the Geoapify key.

Verification: JDK 25, `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#activityMap*' verify` passed (two integration tests covering trip/day isolation, locations beyond the first timeline page, DTO fields, stable pagination, invalid input and page-size bounds). Restart the backend normally before manual testing; no database reset is required.

### Schematic connections between activities

`PUT /api/trips/{tripId}/activities/{sourceId}/connection` accepts `{ "targetActivityId": "UUID", "mode": "BUS" }` and returns 204. Modes are `WALK`, `CAR`, `BUS`, `FLIGHT` and `BOAT`; null mode removes the saved choice. The target must be the next activity with a saved location in the source's trip/day, ordered by startTime/id. Unlocated activities are skipped, with no cross-day connection. Invalid input or a source without a location returns 400, missing source/trip returns 404, and a non-adjacent/cross-day/cross-trip target returns 409. Null mode uses the same adjacency checks. The request is idempotent and never changes either activity.

V7 adds `activity_connections` with one outgoing choice per source, an explicit target ID, a constrained mode, and cascading foreign keys for both endpoints. An index on target_id supports incoming cascade deletion; source_id is the primary key. Deleting either endpoint or its trip removes associated choices. Reordering/moving activities or changing locations does not reassign the choice to a new pair: clients apply a saved mode only when its explicit target is still the next located activity in the current day. If that pair becomes consecutive again, its saved mode applies again. A new choice replaces the source's old pair, so storage stays bounded to one choice per source.

Map projection items now include nullable `targetActivityId` and `transportMode`, read through a single left join without entity loading, N+1 queries or extra map requests. These fields describe the saved pair, which may no longer be adjacent after schedule edits. A client must match targetActivityId against the next loaded point before applying the mode. Page boundaries retain the source's target ID, allowing the client to join the pair after loading the next page. All connection writes take the same parent-trip lock as schedule writes; activity deletion now also takes that lock before its existing activity lock. Adjacency is checked with a bounded indexed query after obtaining the lock.

These are schematic links only: there is no routing provider, road/ferry path, distance, ETA or additional external API. Existing dependency and toolchain versions remain unchanged.

Verification: JDK 25, `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#activityConnection*+activityMap*+startsWithPostgresAndAppliesMigrations' verify` passed (seven targeted integration tests). Coverage includes modes/clear, map projection, trip/day isolation and invalid targets, deleting either endpoint/whole trip, a concurrent schedule change, and applying/rerunning V7. Restart the backend normally before manual testing; preserve the database volume. This enhancement is delivered together with incoming travel in activity forms below.

### Incoming travel in activity forms

Activity POST/PUT optionally accepts `incomingConnection: { "sourceActivityId": "UUID", "mode": "BUS" }`. The supplied source must be the previous located activity in the requested day/time/UUID order, excluding the edited activity itself. The target needs a saved location. A supplied null mode clears that source's outgoing choice; omitting/nulling the entire incomingConnection leaves choices unchanged for backward compatibility. Activity changes and the connection are validated/saved in the same trip-locked transaction: a stale/non-adjacent/cross-trip source returns 409 and neither part is saved. Invalid/missing source IDs or an incoming choice without a location return 400. Existing explicit-pair rules still apply after moves/reorders.

`POST /api/trips/{tripId}/activities/previous-location` accepts `{ "date": "2027-05-14", "startTime": "09:00", "excludeActivityId": null }` and returns `{ "previous": null, "ambiguous": false }` or one existing map projection. The previous projection includes its saved target/mode, so an editor can display that mode only when its target matches the edited activity. This advisory preview uses bounded indexed queries, independently of mobile pagination. Missing trip/foreign editing IDs return 404; invalid dates/times or dates outside the trip return 400. Writes revalidate the preview under the parent lock.

New activities do not yet have a stable UUID tie-breaker. If another located activity starts at exactly the requested time, the preview returns ambiguous=true and the form offers incoming travel after choosing another minute, or through Map after saving. Editing uses the existing UUID to resolve equal-time order. No migration beyond V7, dependency or version change is needed.

Verification on JDK 25: `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#incomingTravel*+activityConnection*+activityMap*+startsWithPostgresAndAppliesMigrations' verify` passed (11 targeted tests). These cover preview isolation/self-exclusion/ties/pagination, atomic create/edit/move/clear, omitted-field compatibility, rejection without partial saves, connection deletion/concurrency and V7. The full suite was not rerun. Restart the backend normally before running the updated mobile app.

## Supabase Auth and private trips

The API is a stateless Spring Security OAuth2 resource server. Spring Boot 4.2.0 manages Spring Security 7.2.0; no independent security version is pinned. All endpoints except `/actuator/health` require a user Bearer token. The decoder accepts the configured Supabase project's ES256/RS256 signing keys via its public JWKS endpoint, validates issuer/time/audience (`authenticated`), and requires a canonical UUID subject, the authenticated role and a non-anonymous user. Legacy HS256 tokens, publishable keys and service-role/secret keys are not user credentials for this API. Missing configuration fails closed; tokens are not accepted until the project URL is configured. Keys are cached/refreshed by the standard decoder, not downloaded on every request.

`CurrentUser` reads the verified subject. `TripAccess` centralizes owned reads and locked writes, keeping permission checks consistent across trip, activity, map, connection, overlap and predecessor endpoints. Owners are never accepted from request bodies. Another user's resource returns 404; missing/invalid authentication returns 401. Place search also requires authentication. SQL filters by owner before returning/locking a trip. Activity/connection operations keep their parent-trip locking and transaction behavior. No local passwords or duplicate user profiles are stored.

V8 adds owner_id and an owner/startDate/name/id index. Existing local rows remain unassigned and invisible. A NOT VALID owner check preserves those legacy rows while enforcing non-null owners for new inserts/updates; new trips always receive the token subject. After migration, adopt existing local test trips explicitly using the selected Supabase user UUID in your local database:

```sql
UPDATE traveldna.trips
SET owner_id = '<YOUR-SUPABASE-USER-UUID>'::uuid
WHERE owner_id IS NULL;
```

Run this only after checking the chosen account and local database. No adoption, database reset, `.env` overwrite or production migration was performed by the implementation.

`GET /api/trips?page=0&size=20` now returns `{ "items": [], "page": 0, "size": 20, "hasNext": false, "totalElements": 0, "totalPages": 0 }`. It uses Pageable plus an owner-filtered Page/count query; size is capped at 100 and ordering is fixed to startDate/name/id. Activity/map paging contracts remain unchanged.

### Configure Supabase for local development

1. Create a development Supabase project. Its database is not used by this slice; retain the existing local PostgreSQL connection/volume.
2. Enable Email/password sign-in in Authentication settings. Keep anonymous sign-ins disabled. Public registration is not part of this slice; test users can be created administratively without enabling signup.
3. In Authentication > Signing Keys, use an active asymmetric key (ECC P-256/ES256, or RSA/RS256). If the project still issues legacy HS256 tokens, follow the dashboard's migration/rotation steps before testing and sign in again afterward. The backend deliberately does not accept a shared JWT secret.
4. In Authentication > Users, add two test users with email/password and confirmed email (the dashboard's create-user/auto-confirm option). Keep passwords private. Copy the first user's UUID only if you want to adopt existing local trips.
5. From the project's Connect/API settings, obtain the HTTPS project URL. Add **only this additional setting** to the backend's existing ignored `.env`, preserving every current database and Geoapify value:

```properties
SUPABASE_URL=https://YOUR-PROJECT.supabase.co
```

The backend needs no publishable key, service-role key, secret key or Supabase database password for JWT verification. Restart the backend normally to apply V8. Configure the mobile app with the same project URL and its `sb_publishable_...` key as documented in its README. No Render deployment or cloud database move is included.

Sources: [Supabase signing keys](https://supabase.com/docs/guides/auth/signing-keys), [API key types](https://supabase.com/docs/guides/getting-started/api-keys), [Spring JWT resource server](https://docs.spring.io/spring-security/reference/servlet/oauth2/resource-server/jwt.html).

Verification: JDK 25, `./mvnw.cmd '-Dtest=TravelDnaApplicationTests' verify` passed all 72 HTTP/persistence integration cases under real signed test JWTs, including two-user isolation and all nested routes. Production Supabase credentials were not used; live login/JWKS rotation and manual account-switch testing remain pending. A local JWT may remain valid until expiry after provider sign-out; refresh-token revocation and device credential cleanup do not constitute immediate JWT revocation. Registration/recovery, groups, realtime and deployment remain separate steps. No commit/push is authorized for this slice.

Final verification: `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#auth*,SecurityConfigurationTest' verify` passed all five selected tests (three auth integration cases plus two configuration tests) and packaged the backend. An initial repeat could not access the Docker named pipe; rerunning with the required Docker access passed against an isolated Testcontainers PostgreSQL database.

## Duplicate a trip

`POST /api/trips/{id}/duplicate` accepts `{ "name": "Another adventure", "startDate": "2028-02-28" }` and returns 201 with the new TripResponse and `/api/trips/{newId}` Location. The server preserves inclusive trip duration, derives the end date, and shifts every activity by the same number of calendar days. Names are trimmed and limited to 120 characters. Dates and the derived end must fit years 1..9999. Empty and one-day trips are supported. Missing/foreign trips return 404; unauthenticated requests return 401 and invalid input returns 400. Ownership comes from the authenticated user.

TripService locks the owned source using the same parent lock as activity/connection/date writes, then saves the new trip and copies all activity fields and saved transport pairs in one transaction. TripDuplicationRepository uses a PostgreSQL bulk insert CTE, retaining the existing trip/day index and keeping all source rows out of Java/API memory. New activity UUIDs are mapped in chronological/UUID order to preserve tied-time ordering. Connection endpoints point exclusively to the copied activities. Both populated and null optional fields are preserved, including places, coordinates, notes, duration, category and links. Copies are independent; changing/deleting one does not modify the source. JPA and JDBC participate in the same transaction, including rollback.

This POST is not idempotent and is not automatically retried. After a lost/cancelled response the mobile client requires checking My trips before explicitly creating another copy. No database migration, new dependency or version change is required. Restart the backend normally before manual testing; preserve the existing database volume and .env.

JDK 25 verification passed: `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#tripDuplicate*' verify` (five targeted PostgreSQL/HTTP integration tests). Coverage includes more activities than the first API page, every copied field, tied-time connections, leap-day shifts, independent edits/deletion, empty/single-day copies, validation, owner isolation, rollback and waiting for concurrent writes. The full suite was not rerun. No commit/push was performed.

## Read-only trip groups

V9 creates the final trip-group schema: trip_members, trip_invitations and trip_member_blocks, all cascading on trip deletion. Before the first production release, the unpublished sharing/group migrations were consolidated into V9__create_trip_groups.sql; there is no separate single-use sharing migration or V10. Invitations store only a SHA-256 digest of a standard SecureRandom-generated 32-byte URL-safe code and a seven-day expiry. Raw codes are returned once and excluded from DTO string output. Creating a new code replaces the previous one, retains active members and clears removal blocks, allowing removed accounts to be explicitly invited again with the new code.

Owner-only endpoints:

- POST /api/trips/{id}/invitation returns 201 with `{ "code": "...", "expiresAt": "..." }`.
- DELETE /api/trips/{id}/sharing returns 204 and atomically removes every group membership and the current invitation. It is safe to repeat.
- DELETE /api/trips/{id}/members/{memberId} returns 204, removes one member and blocks their re-entry with the current code. Repeating removal is safe; removing the owner returns 400. Other members retain access.

Authenticated POST /api/trip-invitations/accept accepts `{ "code": "...", "displayName": "Ana" }` and returns 200 with a VIEWER TripResponse for a new member (or the existing member's current role). One code admits multiple users. Existing members can retry the current code idempotently even after expiry; retrying does not change their name. Nonmembers with an expired code, removed users blocked for the current code, replaced codes and revoked codes receive the same generic 404. Owners cannot join their own trip. An omitted name remains compatible with older clients and produces a generic Traveler label. Public names are trimmed, limited to 80 characters and cannot contain control characters. No email/profile lookup or Supabase admin key is needed.

GET /api/trips/{id}/group is readable only by the owner and current members. It returns owner metadata, self metadata independent of the requested page, and a Pageable result of members: items, page, size, hasNext, totalElements and totalPages. Totals exclude the separate owner. The default page size is 20 and the existing global maximum is 100; ordering uses the indexed (trip_id, joined_at, user_id) columns. It uses a count and bounded page query, plus indexed access/self lookups, without N+1 queries. The owner is shown as Trip owner; member names are public only within this group.

PUT /api/trips/{id}/members/me accepts `{ "displayName": "Ana" }` and renames the caller's membership (204). DELETE at the same path leaves voluntarily (204), without blocking a later rejoin with a valid code. Owners cannot rename a membership or leave their own trip (400). Invitation acceptance, replacement, removal, leave, rename, revocation and trip writes use the same parent-trip lock order, preventing a concurrent join from undoing removal. Removal blocks have a trip/user primary key and cascade on trip deletion; Stop sharing clears them too.

TripResponse includes access (OWNER, EDITOR or VIEWER). GET /api/trips defaults to scope=OWNED; scope=SHARED returns the caller's shared trips with their current roles. Both use Pageable/Page with existing bounds and stable ordering. Shared roles use one bounded batch lookup, not one query per trip. Owners and editors may change trip name/dates, activities and travel connections. Duplication, deletion of the whole trip, invitation creation, role changes, member removal and Stop sharing are owner-only. Non-authorized writes return 404. Any member can rename their own membership or leave. Activity lists, maps and non-mutating previews remain readable by all members. Duplication does not copy memberships or invitations; deletion cascades them.

Revocation applies to subsequent API requests and closes unauthorized active trip WebSocket connections (see below). Groups belong to a trip; independent reusable groups, editing roles, email/deep-link invitations and push notifications remain deferred. Existing unassigned local trips remain private/invisible. The group schema requires no dependency/version or Supabase configuration changes. Fresh databases apply V9 normally. The local development database was aligned transactionally with the consolidated V9 after confirming sharing tables were empty and backing up those tables and Flyway history; trip/activity data and the database volume were retained. Other development databases that ran the superseded scripts require an explicit schema/history alignment before restart, not a blind Flyway repair. Preserve the database volume and .env. Duplicating a trip copies neither members nor removal blocks.

JDK 25 verification passed: `./mvnw.cmd '-Dtest=TravelDnaApplicationTests,SecurityConfigurationTest' verify` (90 tests, zero failures/errors). Group cases cover concurrent multi-user joining, idempotent acceptance, expiry, roster pagination/privacy, self metadata outside the current page, removal/re-invitation, rename, voluntary leave, concurrent removal/join, duplication isolation and cascade cleanup, alongside the existing viewer read/write security cases. Native/manual checks remain with the developer. No commit/push was performed.

After consolidating the unpublished migrations, `./mvnw.cmd clean '-Dtest=TravelDnaApplicationTests#startsWithPostgresAndAppliesMigrations+group*+sharing*' verify` passed (12 targeted tests, zero failures/errors). This clean build verified the final nine-migration chain and avoids stale V9/V10 resources in the packaged application. The earlier 90-test run preceded consolidation; mobile code was unchanged by this migration-only cleanup, so its build/tests were not repeated. The one-time local schema/history alignment was also checked directly against PostgreSQL. A pre-alignment SQL backup is retained outside the build directory in the local temporary directory.

## Single-instance live trip updates

Authenticated `GET /api/trips/{id}/events` upgrades to a raw WebSocket. The mobile client sends its current Supabase bearer token in the Authorization header, never the URL. The handshake requires current ownership/membership and an unexpired token; unauthenticated requests return 401 and inaccessible trips return 404. Native Android/iOS clients use the existing API host/port, with ws for local HTTP and wss for HTTPS. Browser cross-origin support is not enabled.

The socket is read-only. Server frames are `{"type":"changed"}` and `{"type":"ping"}`; the only accepted client text is `pong`. No trip/activity payload, account email or token is broadcast. Clients re-read the existing permission-checked REST endpoints. Trip metadata updates/deletion, activity creation/edit/move/deletion, travel-connection changes and membership join/rename/removal/leave/Stop sharing publish TripChanged inside their transaction. The listener runs only after a successful commit; rolled-back/rejected writes emit nothing. New connections receive an initial changed signal to cover missed updates while disconnected.

TripSocketHandler handles each TripChanged event immediately after a successful transaction commit, without a change-delivery scheduler or dirty-trip queue. Each event runs one bounded permission query for currently connected user IDs, without loading the complete group or querying once per recipient; socket sends are then dispatched asynchronously. Rolled-back transactions do not publish changes. Users whose access disappeared are disconnected with 1008; others receive invalidation. Registration precedes a second access check to cover concurrent revocation. A 25-second application heartbeat closes expired-token connections and peers without pong for 75 seconds. Slow/failing sockets do not run on the write transaction thread: virtual-thread sends keep one sender and one pending coalesced signal per connection, with Spring's concurrent-session decorator (5-second send limit and 4 KiB buffer). Connection admission is bounded to 1,000 per instance and five per account; overflow closes with 1013. These are MVP resource limits, not measured capacity guarantees.

The only new backend dependency is the official spring-boot-starter-websocket, managed by existing Spring Boot 4.2.0. Existing Java 25/Spring/JPA versions remain unchanged. No database migration, broker, Redis, Supabase Realtime setup or additional server is needed. This delivery is intentionally in-memory for one backend instance: restart/network gaps are recovered through reconnect plus REST reads, not event replay. Multiple instances would require shared event delivery before deployment. No chat or push notifications are included. A future reverse proxy must forward WebSocket upgrade headers and allow heartbeat traffic.

Restart the backend normally before manual testing; no database reset is needed. On two clients signed into different accounts in the same trip group, keep the member's trip open while the owner changes metadata, adds/edits/moves/deletes activities and changes map transport. Verify automatic plan/map refresh, including moving the selected activity off the day. Remove the member or stop sharing and confirm details become unavailable. Disconnect/reconnect the network or background/foreground the app and confirm the current authorized plan is reloaded. Manual device/UI checks remain with the developer.

JDK 25 verification passed: `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#websocket*+sharing*+group*,SecurityConfigurationTest' verify` (17 tests, zero failures/errors). Integration tests use real HTTP/WebSocket connections and isolated PostgreSQL to cover authentication, viewer invalidation, committed reads, activity/transport/metadata mutations, rollback silence, reconnection, individual removal, Stop sharing and deletion. The full suite was not rerun. No commit/push was performed.

Subscriber permission SQL lives in TripSharingRepository.findAllowedSubscriberIds; TripSocketHandler only coordinates connections and notifications. Its helpers are queueNotification, sendPendingNotifications and closeConnection. This organization keeps the same single-query lookup and delivery behavior. After this refactor, `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#websocket*' verify` passed (five integration tests), including requested-reader filtering, empty input, missing trips and removed membership. No dependency, schema, API or mobile changes were needed; mobile builds were not repeated for this backend-only refactor.

## Persisted in-app notifications

V10__create_notifications.sql adds notifications (one content row per meaningful plan change) and notification_recipients (one receipt per current recipient). Receipts hold read_at and dismissed independently for each user. There is no Supabase profile/admin lookup. A single INSERT ... SELECT creates receipts directly from current trip membership, excluding the actor, without loading the complete group into application memory or issuing one insert per recipient. Private trips without recipients create no notification rows; new members do not receive earlier notifications. All persistence runs in the same transaction and parent-trip lock scope as the plan mutation. Rollback removes the event and receipts together.

Notifications describe activity addition, actual field changes, moves, deletion, travel choices and trip name/date changes. Descriptions include old/new times, dates, names, duration and category; notes/link changes are identified without copying their content. Equivalent decimal coordinate scales do not generate false location changes, and unchanged saves/travel selections create no notification. Duplicating a trip copies no notification history. Trip deletion cascades events and receipts. Dismissal immediately hides only that user's receipt; automatic retention is described below.

Authenticated API:

- GET /api/notifications?page=0&size=20 returns items, page, size, hasNext, totalElements, totalPages and unreadCount. The maximum size is 100; items sort by descending event ID. The list and count are scoped to the caller's non-dismissed receipts and current trip access.
- GET /api/notifications/unread-count returns unreadCount, using an unread-only partial index. The inbox has a separate partial index for user/event ordering.
- PUT /api/notifications/{id}/read returns the notification with read=true and its current navigation target. Reading keeps it on the list and is idempotent. Current activity data supplies the day if the activity moved again; deleted activities return activityId=null and fall back to the original day, clamped to the current trip dates.
- DELETE /api/notifications/{id} dismisses only the caller's receipt (204, repeat-safe). A foreign receipt, revoked trip access or missing event returns 404. Read/dismiss operations lock the caller's receipt to serialize concurrent interactions.

NotificationRepository owns all SQL; NotificationService records descriptions and enforces transaction/access behavior; NotificationController exposes the inbox API. Plan mutations require owner/editor access; administrative mutations remain owner-only. Current access is checked on every list, count and interaction, so previously received content grants no ongoing API access after removal.

The signed-in foreground client subscribes to /api/notifications/live/events with its bearer header, independently of any open trip. The extra path segment avoids Spring MVC matching the REST /notifications/{id} route. NotificationPublished is delivered only after commit; the handler resolves recipients among active inbox users in one bounded query and sends the existing generic changed signal. No notification text or trip ID is broadcast. Read/dismiss updates invalidate that user's other connected inboxes. Rare membership removal/leave/Stop sharing/trip deletion events invalidate all active inboxes with the generic signal to remove stale access/counts; ordinary plan notifications target only recipients. Account and trip sockets share the existing per-instance and per-user connection limits. No system push, chat, broker, new library or version change is included.

Restart the backend normally for V10, then Run the app on both test clients. Existing trip/activity/group data is retained. As the owner, add or reschedule an activity; the other account should see an unread badge even from the trip list. Open the bell and verify the exact description; opening marks read, navigates to the trip/day and shows the activity when available. X hides the notification only for that member. Confirm persistence after app restart, independence between two members, revoked-access filtering, and deletion fallback. The actor sees no notification for their own changes. There is no historical backfill.

JDK 25 verification passed: `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#notifications*+websocket*+startsWithPostgresAndAppliesMigrations+group*+sharing*,SecurityConfigurationTest' verify` (26 tests, zero failures/errors). Targeted integration tests cover migration, persistence, pagination, no-op/coordinate handling, actor exclusion, membership snapshots, read/dismiss isolation, revocation, navigation after move/deletion, rollback, private duplication/cascade cleanup, real account WebSockets and cross-device read state, plus existing group/security regressions. The full suite was not rerun. Manual UI/device checks remain with the developer; no commit/push was performed.

## Automatic notification retention

V11__add_notification_retention.sql adds dismissed_at, a consistency constraint and partial indexes for read/dismissed expiry. Existing dismissed receipts receive the migration timestamp because their original dismissal time was not recorded, giving them the full seven-day grace period. Read receipts expire 30 days after the first read; dismissed receipts expire seven days after the first dismissal and disappear from the UI immediately. Repeated read/dismiss requests do not extend either deadline. Unread, non-dismissed receipts are not expired by age.

Retention is per recipient. Another member's unread/recent receipt protects the shared notification content. Only event IDs affected by the current cleanup batch are checked for zero remaining recipients; the cleanup never scans all event history for orphans. NotificationRepository owns the SQL, NotificationRetentionService owns one transactional batch and publishes existing per-user inbox invalidations after commit, and NotificationCleanupTask triggers the bounded work. SKIP LOCKED avoids waiting for receipts being used or notification content locked by trip deletion. Each transaction removes at most 500 old read and 500 old dismissed receipts, and a run stops after at most ten batches. Larger backlogs and locked records continue on the next run.

The first run starts 60 seconds after scheduler startup, then repeats one hour after the preceding run finishes. Expired items are removed on the next cleanup, not by an exact per-item timer. NotificationCleanupConfiguration explicitly separates the one-thread retention scheduler from the default WebSocket scheduler so cleanup database work does not delay heartbeat/invalidation jobs. Tests disable the trigger with notifications.cleanup.enabled=false and invoke the transactional batch against controlled timestamps; normal application startup enables it by default. Retention cutoffs and batch limits are centralized in the retention service/task. No libraries, versions, API contracts, client code or Supabase settings change.

Restart the backend normally to apply V11; no mobile rebuild or database reset is needed. The existing inbox socket refreshes affected users' open inboxes. Retention modifies notification receipts/content only, never trips or activities. Verification commands (JDK 25): `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#notificationRetention*+notifications*+startsWithPostgresAndAppliesMigrations' verify` (13 tests), `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#notificationRetention*+websocket*' verify` (ten tests), and the final concurrency-focused `./mvnw.cmd '-Dtest=TravelDnaApplicationTests#notificationRetention*' verify`. Coverage includes exact cutoff boundaries, independent recipients, preserving unread records regardless of event age, atomic rollback, orphan deletion after the last receipt, bounded batches, locked-receipt retry, trip deletion and idempotent deadline handling. The full suite/mobile builds are not rerun for this backend-only change. No commit/push is performed.

### Notification inbox filters

`GET /api/notifications` defaults to `unreadOnly=true`. Use `unreadOnly=false` for all non-dismissed notifications. Filtering happens in the repository before pagination; totals describe the selected filter, while `unreadCount` remains the account-wide unread count. Existing access checks and retention rules apply to both views. The unread query uses the existing partial unread index; no migration or dependency changes are needed.

Verified with JDK 25: `./mvnw.cmd "-Dtest=TravelDnaApplicationTests#notifications*+notificationRetention*" verify` (14 tests passed).

Direct after-commit WebSocket delivery verified with JDK 25: `./mvnw.cmd "-Dtest=TravelDnaApplicationTests#websocket*+notifications*+notificationRetention*" verify` (19 tests passed). Restart the backend for manual testing; no mobile rebuild or schema change is needed for this change.

## Trip group roles

V12 adds `trip_members.role` with default VIEWER and a database check allowing only VIEWER/EDITOR; existing members remain readers. OWNER continues to come from trips.owner_id and cannot be assigned or transferred through membership APIs.

`PUT /api/trips/{id}/members/{memberId}/role` accepts `{ "role": "EDITOR" }` or `{ "role": "VIEWER" }` and returns 204. Only the owner may call it; null/unknown/OWNER roles or changing the owner return 400, and absent members return 404. A repeated identical assignment does nothing. Rejoining an existing membership preserves its role. Removed/left users who rejoin start as readers.

All plan writes and role changes serialize on the same parent trip lock. Authorization is checked again after locking, so a queued editor write cannot bypass a committed downgrade. Role changes publish after-commit invalidation for live trip screens and account lists. No new scheduler, dependency or infrastructure is introduced. Restart the backend for V12 before running the updated mobile client.

Verified with JDK 25: `./mvnw.cmd "-Dtest=TravelDnaApplicationTests#group*+sharing*+websocket*+notifications*+startsWithPostgresAndAppliesMigrations,SecurityConfigurationTest" verify` (30 tests passed, including migration/default-role behavior, editor permissions, admin restrictions and concurrent downgrade).

## Trip checklist

V13 creates checklist_items with a trip foreign key (ON DELETE CASCADE), 200-character text, completion flag and creation time. The (trip_id, created_at, id) index supports stable newest-first pagination. Existing memberships/roles from V12 are unchanged. No new dependency or infrastructure is required.

- GET /api/trips/{tripId}/checklist accepts Pageable (20 by default, global maximum 100). Returns items (id, text, completed), page, size, hasNext, totalElements and totalPages. Current owner/members may read.
- POST on the same path accepts `{ "text": "Passport" }` and returns 201 with an unchecked item.
- PUT /api/trips/{tripId}/checklist/{id} changes text only; PUT .../{id}/completion accepts `{ "completed": true }` and changes completion only. Both return the current item. Separate requests prevent a rename from undoing a concurrent check mark.
- DELETE .../{id} returns 204. Unknown/foreign items and unauthorized writes return 404. Text is trimmed, nonblank, at most 200 characters and contains no control characters; invalid requests return 400.

All writes require owner/editor access and share the parent-trip lock with role changes and other plan writes. No-op rename/completion emits no event. Actual changes publish TripChanged after commit through the existing WebSocket; rolled-back writes emit nothing. Checklist changes do not create persisted inbox notifications in this scope. Trip deletion cascades items. Duplicating a trip copies checklist text into new IDs with completion reset to false; no group memberships are copied.

Restart backend to apply V12/V13 before using the updated client. Roles and checklist have not been manually tested; manual testing is deferred at the developer's request. Do not treat automated checks as manual sign-off.

JDK 25 verification: `./mvnw.cmd "-Dtest=TravelDnaApplicationTests#checklist*+groupRole*+websocket*+startsWithPostgresAndAppliesMigrations" verify` passed all 13 selected tests. Includes CRUD, paginated DTO projection, validation, reader/editor access, item trip scoping, copy/reset/cascade, concurrent text/completion changes, rollback and committed live delivery.

## Trip expenses

V14 adds trips.expense_currency (EUR default) and indexed expenses. GET/POST /api/trips/{id}/expenses, PUT/DELETE .../{expenseId}, PUT .../currency. Page totals and per-category sums cover the entire trip and share a repeatable-read snapshot. Amounts use BigDecimal/NUMERIC(15,3) and decimal strings on the wire, with currency-specific fractional precision (0–3), positive values and at most 12 integer digits. No exchange conversion or splitting. Currency may change only while there are no expenses; write requests carry the expected currency to reject concurrent changes. Owner/editor writes use the parent lock, readers only view. Existing live invalidations refresh the UI. Copies retain currency but start with no expenses; deletion cascades expenses. No new dependency/version.
Verification: JDK25 `./mvnw.cmd "-Dtest=TravelDnaApplicationTests#expenses*+startsWithPostgresAndAppliesMigrations" verify` passed 3 tests. Manual testing pending. Restart backend for V14 when testing resumes.

## Offline itinerary snapshot
GET /api/trips/{id}/snapshot returns a repeatable-read snapshot of authorized trip metadata and ordered activities (date/time/id), with a server timestamp. A bounded slice caps the download at 500 activities; larger trips return 409 rather than silently truncating. No files, map tiles, expenses, checklist or membership details are downloaded. Snapshot reads perform no writes. No dependency/schema change.
Verification: JDK25 `./mvnw.cmd "-Dtest=TravelDnaApplicationTests#snapshot*" verify` passed (1 test: access, order, bound, revocation). Manual testing pending.

## Private activity attachments
V15 stores metadata separately from bytea content; metadata list/permission/delete queries never load binary data. GET/POST /api/trips/{trip}/activities/{activity}/attachments, DELETE .../{id}, GET .../{id}/content. Owners/editors upload/delete, current readers may list/download. Activity/trip/item IDs are checked together. No public links, external object-store keys or additional service setup. Uploaded bytes are stored transactionally with metadata; activity/trip deletion cascades both. Plan copies do not duplicate attachments.
Limits: PDF/PNG/JPEG signatures only, 5 MiB per file, 10 files and 20 MiB per trip, enforced under the parent lock. Lists are therefore bounded to ten metadata rows, with an indexed trip/activity ordering query. Multipart limits are 5MB file/6MB request. Original paths/control characters are stripped; extension and response MIME come from the detected signature. Binary content is fetched only after authorization on explicit download and returned as attachment with no-store/nosniff headers. Signature checks are not full document parsing; the server does not render uploads. Keeping small, quota-bounded files in PostgreSQL avoids cross-store consistency/cleanup and another service for this MVP; reassess object storage before larger attachment limits or production volume.
Verification: JDK25 `./mvnw.cmd "-Dtest=TravelDnaApplicationTests#attachments*+startsWithPostgresAndAppliesMigrations" verify` passed (3 tests: privacy/reader/editor roles, download headers, content separation, quotas/type/size rejection, rollback/no signal, copy exclusion and cascades). Manual testing remains pending. Restart backend for V14/V15 when testing resumes.
