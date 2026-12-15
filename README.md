# TravelDNA Backend

Java REST API for the TravelDNA travel planning app. The companion Android/iOS application is maintained separately in [traveldna-mobile](https://github.com/ipintar/traveldna-mobile).

## Stack

| Technology | Version / policy |
| --- | --- |
| Java | 25 LTS; verified with Eclipse Temurin 25.0.5.1 |
| Spring Boot | 4.2.0 |
| Maven / Wrapper | 3.9.16 / 3.3.4 |
| PostgreSQL image | postgres:18.7-bookworm |
| Persistence | Spring Data JPA, Hibernate, Flyway |
| HTTP / validation | Spring MVC, Jakarta Bean Validation, Problem Details |
| Tests | JUnit, AssertJ, Testcontainers; Spring Boot dependency management |

Maven 3.9.16 is used because the installed IntelliJ IDEA 2025.3.3 importer fails with Maven 3.10.2. Spring Boot manages dependency and plugin versions. PostgreSQL uses a fixed supported 18.x version. Sources: [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html), [Maven releases](https://maven.apache.org/docs/history.html), [PostgreSQL image](https://hub.docker.com/_/postgres).

## Local development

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

Flyway owns schema changes; Hibernate uses ddl-auto=validate and open-in-view=false. Migration V1 creates schema traveldna; V2 creates traveldna.trips. Flyway history is explicitly stored in public.flyway_schema_history to keep repeated starts reliable. In pgAdmin connect to localhost:5433 as traveldna using the .env password, then inspect Schemas > traveldna > Tables > trips.

| Method | Path | Behavior |
| --- | --- | --- |
| GET | /actuator/health | 200 with status UP; includes database health without internal details |
| POST | /api/trips | 201 with a trip and Location header |
| GET | /api/trips | 200 array, sorted by startDate, name, UUID; empty array when no trips |
| GET | /api/trips/{id} | 200 for a trip, 404 if missing; invalid UUID returns 400 |

```json
{
  "name": "Zagreb weekend",
  "startDate": "2027-01-15",
  "endDate": "2027-01-17"
}
```

Responses add a generated UUID id. Names are stripped and must contain 1–120 characters. Dates are required ISO calendar dates and endDate must not precede startDate. Same-day and past trips are allowed. Database constraints also reject nulls, blank names, and reversed dates. Validation/malformed input returns 400 with application/problem+json. No authentication, ownership, edit/delete, or pagination is implemented. The server is configured for local development.

## Verification

```powershell
.\mvnw.cmd verify
```

Docker must be running. Testcontainers creates an isolated PostgreSQL database on a random port and removes it afterward; development data is never cleared by the tests. The 16 tests cover persistence, migrations and reruns, HTTP create/read/list, input validation, status codes, database constraints, and health. The original source was built successfully with JDK 25, and migrations V1/V2 were verified on the existing local database. See the migration summary supplied with the repository split for checks rerun from this standalone path.

Mockito may emit a dynamic-agent warning on JDK 25; tests still run. Stop an application launched with java -jar before rebuilding the same JAR on Windows to avoid its file lock. No CI/CD or production deployment is configured.

## Repository split

This standalone repository preserves the backend subtree history from the original TravelDNA monorepo. The original repository and checkout are retained as a fallback. Repository-specific documentation and agent instructions live here; mobile changes are tracked only in the companion repository. Coordinate API changes with that client.

Standalone checkout verification on December 15, 2026: Maven Wrapper verify under Temurin 25 completed with BUILD SUCCESS; 16 tests, 0 failures/errors/skips. A process-local maven.repo.local pointed to the existing ignored download cache in the old checkout only to avoid downloading dependencies twice; no project configuration depends on that cache path. All 49 backend/mobile source files transferred across the split were compared to their originals and matched exactly.
