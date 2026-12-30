package com.traveldna.backend;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Import({TestcontainersConfiguration.class, TestAuthConfiguration.class})
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "geoapify.api-key=")
class TravelDnaApplicationTests {
    @Value("${local.server.port}")
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Flyway flyway;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired
    private com.traveldna.backend.service.TripService tripService;

    @Autowired
    private com.traveldna.backend.service.ActivityService activityService;

    @BeforeEach
    void clearTrips() {
        var token = TestAuthConfiguration.token(TestAuthConfiguration.USER);
        try {
            var jwt = new TestAuthConfiguration().testDecoder().decode(token);
            org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                    new org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken(jwt, java.util.List.of()));
        } catch (Exception failure) { throw new IllegalStateException(failure); }
        jdbc.update("delete from traveldna.activities");
        jdbc.update("delete from traveldna.trips");
    }

    @org.junit.jupiter.api.AfterEach
    void clearAuthentication() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
    }

    @Test
    void authRejectsMissingInvalidExpiredForeignIssuerAndWrongAudienceTokens() throws Exception {
        for (String token : new String[]{null, "invalid", TestAuthConfiguration.token("not-a-uuid", TestAuthConfiguration.ISSUER,
                "authenticated", java.time.Instant.now().plusSeconds(600)),
                TestAuthConfiguration.token(TestAuthConfiguration.USER.toString(), "https://foreign.example/auth/v1", "authenticated", java.time.Instant.now().plusSeconds(600)),
                TestAuthConfiguration.token(TestAuthConfiguration.USER.toString(), TestAuthConfiguration.ISSUER, "other", java.time.Instant.now().plusSeconds(600)),
                TestAuthConfiguration.token(TestAuthConfiguration.USER.toString(), TestAuthConfiguration.ISSUER, "authenticated", java.time.Instant.now().minusSeconds(120))}) {
            assertThat(requestAs(token, "GET", "/api/trips", null).statusCode()).isEqualTo(401);
        }
        assertThat(requestAs(null, "GET", "/api/places/search?query=Rome", null).statusCode()).isEqualTo(401);
        assertThat(requestAs(null, "GET", "/actuator/health", null).statusCode()).isEqualTo(200);
    }

    @Test
    void authPrivateTripAndAllNestedRoutesAreIsolatedFromAnotherUser() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip;
        var activity = locatedActivity(path + "/activities", "Private museum", "09:00", "2027-05-14");
        var otherToken = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        var list = requestAs(otherToken, "GET", "/api/trips", null);
        assertThat(list.statusCode()).isEqualTo(200);
        assertThat(list.body()).contains("\"items\":[]", "\"totalElements\":0").doesNotContain(trip.toString());
        for (var url : new String[]{path, path + "/activities?date=2027-05-14", path + "/activities/" + activity,
                path + "/activities/map?date=2027-05-14"}) {
            assertThat(requestAs(otherToken, "GET", url, null).statusCode()).as(url).isEqualTo(404);
        }
        assertThat(requestAs(otherToken, "PUT", path, tripJson("Stolen", "2027-05-14", "2027-05-16")).statusCode()).isEqualTo(404);
        assertThat(requestAs(otherToken, "DELETE", path, null).statusCode()).isEqualTo(404);
        var draft = activityJson("2027-05-14", "Stolen", "10:00", "");
        assertThat(requestAs(otherToken, "POST", path + "/activities", draft).statusCode()).isEqualTo(404);
        assertThat(requestAs(otherToken, "PUT", path + "/activities/" + activity, draft).statusCode()).isEqualTo(404);
        assertThat(requestAs(otherToken, "DELETE", path + "/activities/" + activity, null).statusCode()).isEqualTo(404);
        assertThat(requestAs(otherToken, "PUT", path + "/activities/" + activity + "/connection", connectionJson(activity, "BUS")).statusCode()).isEqualTo(404);
        assertThat(requestAs(otherToken, "POST", path + "/activities/overlaps", overlapJson("2027-05-14", "09:00", "60", null)).statusCode()).isEqualTo(404);
        assertThat(requestAs(otherToken, "POST", path + "/activities/previous-location", predecessorJson("2027-05-14", "10:00", null)).statusCode()).isEqualTo(404);
        assertThat(request("GET", path + "/activities/" + activity, null).body()).contains("Private museum");
    }

    @Test
    void authAssignsOwnerFromTokenAndPagesOnlyOwnedTrips() throws Exception {
        var body = tripJson("Owned", "2027-05-14", "2027-05-16");
        var forged = body.substring(0, body.length() - 1) + ",\"ownerId\":\"" + TestAuthConfiguration.OTHER + "\"}";
        var created = request("POST", "/api/trips", forged);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(jdbc.queryForObject("select owner_id from traveldna.trips", UUID.class)).isEqualTo(TestAuthConfiguration.USER);
        request("POST", "/api/trips", body.replace("Owned", "Second"));
        requestAs(TestAuthConfiguration.token(TestAuthConfiguration.OTHER), "POST", "/api/trips", body.replace("Owned", "Other owner"));
        var first = request("GET", "/api/trips?size=1", null);
        assertThat(first.body()).contains("\"totalElements\":2", "\"totalPages\":2", "\"hasNext\":true").doesNotContain("Other owner");
        var next = request("GET", "/api/trips?size=1&page=1", null);
        assertThat(next.body()).contains("\"hasNext\":false");
        assertThat(request("GET", "/api/trips?page=2147483647&size=100", null).statusCode()).isEqualTo(400);
    }

    @Test
    void createsPersistsAndRetrievesTrip() throws Exception {
        var created = request("POST", "/api/trips", """
                {"name":"  Zagreb weekend  ","startDate":"2027-01-15","endDate":"2027-01-15"}
                """);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("\"name\":\"Zagreb weekend\"",
                "\"startDate\":\"2027-01-15\"", "\"endDate\":\"2027-01-15\"");
        var location = URI.create(created.headers().firstValue("Location").orElseThrow());
        var id = UUID.fromString(location.getPath().substring("/api/trips/".length()));
        assertThat(jdbc.queryForObject("select name from traveldna.trips where id = ?", String.class, id))
                .isEqualTo("Zagreb weekend");
        var fetched = request("GET", location.getPath(), null);
        assertThat(fetched.statusCode()).isEqualTo(200);
        assertThat(fetched.body()).isEqualTo(created.body());
    }

    @Test
    void returnsEmptyListAndOrdersTripsByStartDateThenName() throws Exception {
        assertThat(request("GET", "/api/trips", null).body()).contains("\"items\":[]");
        assertThat(request("POST", "/api/trips", """
                {"name":"Later","startDate":"2027-06-01","endDate":"2027-06-03"}
                """).statusCode()).isEqualTo(201);
        assertThat(request("POST", "/api/trips", """
                {"name":"Earlier","startDate":"2027-01-01","endDate":"2027-01-02"}
                """).statusCode()).isEqualTo(201);
        var trips = request("GET", "/api/trips", null);
        assertThat(trips.statusCode()).isEqualTo(200);
        assertThat(trips.body()).contains("Earlier", "Later");
        assertThat(trips.body().indexOf("Earlier")).isLessThan(trips.body().indexOf("Later"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "null",
            "{",
            "{\"name\":\"   \",\"startDate\":\"2027-01-01\",\"endDate\":\"2027-01-02\"}",
            "{\"name\":null,\"startDate\":\"2027-01-01\",\"endDate\":\"2027-01-02\"}",
            "{\"name\":\"Trip\",\"endDate\":\"2027-01-02\"}",
            "{\"name\":\"Trip\",\"startDate\":\"2027-01-01\"}",
            "{\"name\":\"Trip\",\"startDate\":\"2027-01-02\",\"endDate\":\"2027-01-01\"}",
            "{\"name\":\"Trip\",\"startDate\":\"invalid\",\"endDate\":\"2027-01-01\"}"
    })
    void rejectsInvalidRequestsWithoutSaving(String body) throws Exception {
        var response = request("POST", "/api/trips", body);
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.headers().firstValue("Content-Type").orElseThrow())
                .startsWith("application/problem+json");
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trips", Integer.class)).isZero();
    }

    @Test
    void enforcesNameLengthBoundary() throws Exception {
        var format = "{\"name\":\"%s\",\"startDate\":\"2027-01-01\",\"endDate\":\"2027-01-02\"}";
        assertThat(request("POST", "/api/trips", format.formatted("a".repeat(120))).statusCode())
                .isEqualTo(201);
        assertThat(request("POST", "/api/trips", format.formatted("a".repeat(121))).statusCode())
                .isEqualTo(400);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trips", Integer.class)).isEqualTo(1);
    }

    @Test
    void returnsNotFoundForUnknownTripAndBadRequestForInvalidId() throws Exception {
        assertThat(request("GET", "/api/trips/" + UUID.randomUUID(), null).statusCode()).isEqualTo(404);
        assertThat(request("GET", "/api/trips/not-a-uuid", null).statusCode()).isEqualTo(400);
    }

    @Test
    void databaseRejectsBlankNamesAndReversedDates() {
        var sql = "insert into traveldna.trips (id, name, start_date, end_date) values (?, ?, ?::date, ?::date)";
        assertThatThrownBy(() -> jdbc.update(sql, UUID.randomUUID(), " ", "2027-01-01", "2027-01-02"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(sql, UUID.randomUUID(), "Trip", "2027-01-02", "2027-01-01"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private HttpResponse<String> request(String method, String path, String body) throws Exception {
        return requestAs(TestAuthConfiguration.token(TestAuthConfiguration.USER), method, path, body);
    }

    private HttpResponse<String> requestAs(String token, String method, String path, String body) throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(Duration.ofSeconds(10));
            if (token != null) builder.header("Authorization", "Bearer " + token);
            if (body == null) {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            } else {
                builder.header("Content-Type", "application/json")
                        .method(method, HttpRequest.BodyPublishers.ofString(body));
            }
            return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    void startsWithPostgresAndAppliesMigrations() {
        assertThat(jdbc.queryForObject("select 1", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from information_schema.schemata where schema_name = 'traveldna'",
                Integer.class)).isEqualTo(1);
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("9");
        assertThat(flyway.info().pending()).isEmpty();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
    }

    @Test
    void exposesHealthyHttpEndpointWithoutDatabaseDetails() throws Exception {
        try (var client = HttpClient.newHttpClient()) {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health"))
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body()).contains("\"status\":\"UP\"").doesNotContain("components");
        }
    }

    private UUID activityTrip() throws Exception {
        var response = request("POST", "/api/trips", """
                {"name":"Activity trip","startDate":"2027-05-14","endDate":"2027-05-16"}
                """);
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(response.headers().firstValue("Location").orElseThrow().replaceAll(".*/", ""));
    }

    private String activityJson(String date, String name, String time, String notes) {
        return "{\"date\":\"%s\",\"name\":\"%s\",\"startTime\":\"%s\",\"notes\":\"%s\"}"
                .formatted(date, name, time, notes);
    }

    @Test
    void createsActivitiesAndFiltersByTripAndDay() throws Exception {
        var id = activityTrip();
        var other = activityTrip();
        var path = "/api/trips/" + id + "/activities";
        var created = request("POST", path, activityJson("2027-05-14", "  Colosseum  ", "09:00", "  Tickets booked  "));
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("\"name\":\"Colosseum\"", "\"startTime\":\"09:00\"", "\"notes\":\"Tickets booked\"");
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities where trip_id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(request("GET", path + "?date=2027-05-14", null).body()).contains("Colosseum", "\"hasNext\":false");
        assertThat(request("GET", path + "?date=2027-05-15", null).body()).contains("\"items\":[]");
        assertThat(request("GET", "/api/trips/" + other + "/activities?date=2027-05-14", null).body()).contains("\"items\":[]");
    }

    @Test
    void ordersAndPaginatesActivitiesWithStableTimeTies() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        for (var time : new String[]{"23:59", "00:00", "09:00", "09:00"}) {
            assertThat(request("POST", path, activityJson("2027-05-14", time, time, "")).statusCode()).isEqualTo(201);
        }
        var first = request("GET", path + "?date=2027-05-14&page=0&size=2", null);
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.body()).contains("\"hasNext\":true", "\"page\":0", "\"size\":2");
        assertThat(first.body().indexOf("00:00")).isLessThan(first.body().indexOf("09:00"));
        var second = request("GET", path + "?date=2027-05-14&page=1&size=2", null);
        assertThat(second.body()).contains("\"hasNext\":false", "23:59", "09:00");
        var all = request("GET", path + "?date=2027-05-14&size=100", null).body();
        var ids = java.util.regex.Pattern.compile("\"id\":\"([^\"]+)\"").matcher(all)
                .results().map(match -> match.group(1)).toList();
        var tied = jdbc.queryForList("select id::text from traveldna.activities where start_time = '09:00' order by id", String.class);
        assertThat(ids.subList(1, 3)).containsExactlyElementsOf(tied);
        assertThat(request("GET", path + "?date=2027-05-14&page=2&size=2", null).body()).contains("\"items\":[]", "\"hasNext\":false");
    }

    @Test
    void rejectsInvalidActivityFieldsWithoutSaving() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var valid = activityJson("2027-05-14", "Museum", "09:00", "");
        var invalid = java.util.List.of("{}", "null", "{",
                valid.replace("Museum", " "), valid.replace("Museum", "x".repeat(121)),
                valid.replace("09:00", "24:00"), valid.replace("09:00", "9:00"),
                valid.replace("09:00", "09:00:30"), valid.replace("09:00", "12:60"),
                valid.replace("2027-05-14", "2027-05-13"), valid.replace("2027-05-14", "2027-05-17"),
                valid.replace("2027-05-14", "invalid"),
                activityJson("2027-05-14", "Museum", "09:00", "x".repeat(1001)));
        for (var body : invalid) {
            var response = request("POST", path, body);
            assertThat(response.statusCode()).as(body).isEqualTo(400);
            assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
        }
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isZero();
    }

    @Test
    void validatesActivityQueriesAndMissingTrips() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        for (var query : new String[]{"", "?date=invalid", "?date=2027-05-13", "?date=2027-05-17",
                "?date=2027-05-14&page=2147483647"}) {
            assertThat(request("GET", path + query, null).statusCode()).as(query).isEqualTo(400);
        }
        var missing = "/api/trips/" + UUID.randomUUID() + "/activities";
        assertThat(request("GET", missing + "?date=2027-05-14", null).statusCode()).isEqualTo(404);
        assertThat(request("POST", missing, activityJson("2027-05-14", "Museum", "09:00", "")).statusCode()).isEqualTo(404);
        assertThat(request("GET", "/api/trips/not-a-uuid/activities?date=2027-05-14", null).statusCode()).isEqualTo(400);
    }

    @Test
    void resolvesPageableDefaultsAndCapsSizeWhileKeepingTimelineSort() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities?date=2027-05-14";
        assertThat(request("GET", path + "&page=-1&size=0", null).body()).contains("\"page\":0", "\"size\":50");
        assertThat(request("GET", path + "&size=101", null).body()).contains("\"size\":100");
        var createPath = path.substring(0, path.indexOf('?'));
        request("POST", createPath, activityJson("2027-05-14", "Later", "18:00", ""));
        request("POST", createPath, activityJson("2027-05-14", "Earlier", "09:00", ""));
        var response = request("GET", path + "&sort=startTime,desc", null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body().indexOf("Earlier")).isLessThan(response.body().indexOf("Later"));
    }

    @Test
    void acceptsBoundariesAndDatabaseProtectsActivityIntegrity() throws Exception {
        var id = activityTrip();
        var path = "/api/trips/" + id + "/activities";
        assertThat(request("POST", path, activityJson("2027-05-14", "x".repeat(120), "00:00", "x".repeat(1000))).statusCode()).isEqualTo(201);
        assertThat(request("POST", path, activityJson("2027-05-16", "Last day", "23:59", "   ")).body()).contains("\"notes\":null");
        var sql = "insert into traveldna.activities(id, trip_id, activity_date, name, start_time) values (?, ?, '2027-05-14', ?, ?::time)";
        assertThatThrownBy(() -> jdbc.update(sql, UUID.randomUUID(), UUID.randomUUID(), "Museum", "09:00"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(sql, UUID.randomUUID(), id, " ", "09:00"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update(sql, UUID.randomUUID(), id, "Museum", "09:00:30"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void acceptsActivitiesForASingleDayTripOnlyOnThatDate() throws Exception {
        var trip = request("POST", "/api/trips", """
                {"name":"One day","startDate":"2028-02-29","endDate":"2028-02-29"}
                """);
        var path = URI.create(trip.headers().firstValue("Location").orElseThrow()).getPath() + "/activities";
        assertThat(request("POST", path, activityJson("2028-02-29", "Museum", "09:00", "")).statusCode()).isEqualTo(201);
        assertThat(request("GET", path + "?date=2028-02-29", null).body()).contains("Museum");
        assertThat(request("POST", path, activityJson("2028-03-01", "Outside", "09:00", "")).statusCode()).isEqualTo(400);
    }
    private UUID createActivity(String path) throws Exception {
        var response = request("POST", path, activityJson("2027-05-14", "Museum", "09:00", "Original"));
        assertThat(response.statusCode()).isEqualTo(201);
        var matcher = java.util.regex.Pattern.compile("\"id\":\"([^\"]+)\"").matcher(response.body());
        assertThat(matcher.find()).isTrue();
        return UUID.fromString(matcher.group(1));
    }

    @Test
    void updatesActivityInPlaceAndReordersTimeline() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var id = createActivity(path);
        request("POST", path, activityJson("2027-05-14", "Lunch", "13:00", ""));
        var updated = request("PUT", path + "/" + id,
                activityJson("2027-05-14", "  Evening museum  ", "18:30", "  Revised  "));
        assertThat(updated.statusCode()).isEqualTo(200);
        assertThat(updated.body()).contains(id.toString(), "Evening museum", "18:30", "Revised");
        var day = request("GET", path + "?date=2027-05-14", null).body();
        assertThat(day.indexOf("Lunch")).isLessThan(day.indexOf("Evening museum"));
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select name from traveldna.activities where id = ?", String.class, id))
                .isEqualTo("Evening museum");
        assertThat(request("PUT", path + "/" + id,
                activityJson("2027-05-16", "Moved", "00:00", " ")).statusCode()).isEqualTo(200);
        assertThat(request("GET", path + "?date=2027-05-14", null).body()).doesNotContain(id.toString());
        assertThat(request("GET", path + "?date=2027-05-16", null).body()).contains(id.toString(), "\"notes\":null");
    }

    @Test
    void rejectsInvalidUpdatesAndPreservesStoredActivity() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var id = createActivity(path);
        for (var body : java.util.List.of("{}", "null", "{",
                activityJson("2027-05-13", "Outside", "09:00", ""),
                activityJson("2027-05-17", "Outside", "09:00", ""),
                activityJson("2027-05-14", " ", "09:00", ""),
                activityJson("2027-05-14", "x".repeat(121), "09:00", ""),
                activityJson("2027-05-14", "Museum", "24:00", ""),
                activityJson("2027-05-14", "Museum", "09:00:30", ""),
                activityJson("2027-05-14", "Museum", "09:00", "x".repeat(1001)))) {
            assertThat(request("PUT", path + "/" + id, body).statusCode()).as(body).isEqualTo(400);
        }
        assertThat(jdbc.queryForObject("select name from traveldna.activities where id = ?", String.class, id))
                .isEqualTo("Museum");
    }

    @Test
    void scopesUpdatesAndDeletesToParentTripAndHandlesMissingActivities() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var id = createActivity(path);
        var other = "/api/trips/" + activityTrip() + "/activities/" + id;
        var json = activityJson("2027-05-14", "Changed", "10:00", "");
        for (var target : new String[]{other, path + "/" + UUID.randomUUID(),
                "/api/trips/" + UUID.randomUUID() + "/activities/" + id}) {
            assertThat(request("PUT", target, json).statusCode()).isEqualTo(404);
            assertThat(request("DELETE", target, null).statusCode()).isEqualTo(404);
        }
        assertThat(request("PUT", path + "/invalid", json).statusCode()).isEqualTo(400);
        assertThat(request("DELETE", path + "/invalid", null).statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(1);
        assertThat(request("DELETE", path + "/" + id, null).statusCode()).isEqualTo(204);
        assertThat(request("GET", path + "?date=2027-05-14", null).body()).contains("\"items\":[]");
        assertThat(request("DELETE", path + "/" + id, null).statusCode()).isEqualTo(404);
        assertThat(request("PUT", path + "/" + id, json).statusCode()).isEqualTo(404);
    }

    private String tripJson(String name, String start, String end) {
        return "{\"name\":\"%s\",\"startDate\":\"%s\",\"endDate\":\"%s\"}".formatted(name, start, end);
    }

    @Test
    void updatesTripNameAndRangeWithoutReplacingItOrItsActivities() throws Exception {
        var id = activityTrip();
        var path = "/api/trips/" + id;
        var activity = createActivity(path + "/activities");
        var expanded = request("PUT", path, tripJson("  Extended trip  ", "2027-05-13", "2027-05-18"));
        assertThat(expanded.statusCode()).isEqualTo(200);
        assertThat(expanded.body()).contains(id.toString(), "\"name\":\"Extended trip\"", "2027-05-13", "2027-05-18");
        assertThat(request("GET", path, null).body()).isEqualTo(expanded.body());
        assertThat(request("GET", "/api/trips", null).body()).contains("Extended trip");
        var shortened = request("PUT", path, tripJson("One day", "2027-05-14", "2027-05-14"));
        assertThat(shortened.statusCode()).isEqualTo(200);
        assertThat(request("GET", path + "/activities?date=2027-05-14", null).body()).contains(activity.toString());
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trips", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(1);
        assertThat(request("POST", path + "/activities", activityJson("2027-05-15", "Outside", "09:00", "")).statusCode()).isEqualTo(400);
    }

    @Test
    void refusesToExcludeActivitiesAtEitherEndAndLeavesTripUnchanged() throws Exception {
        var id = activityTrip();
        var path = "/api/trips/" + id;
        createActivity(path + "/activities");
        request("POST", path + "/activities", activityJson("2027-05-16", "Last day", "09:00", ""));
        var original = request("GET", path, null).body();
        for (var body : java.util.List.of(tripJson("Changed", "2027-05-15", "2027-05-16"),
                tripJson("Changed", "2027-05-14", "2027-05-15"), tripJson("Changed", "2027-05-15", "2027-05-15"))) {
            var response = request("PUT", path, body);
            assertThat(response.statusCode()).isEqualTo(409);
            assertThat(response.headers().firstValue("Content-Type").orElseThrow()).startsWith("application/problem+json");
            assertThat(request("GET", path, null).body()).isEqualTo(original);
        }
        assertThat(request("PUT", path, tripJson("Renamed", "2027-05-14", "2027-05-16")).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(2);
    }

    @Test
    void movesEmptyTripsAndValidatesUpdatesAndMissingIds() throws Exception {
        var path = "/api/trips/" + activityTrip();
        for (var body : java.util.List.of("null", "{", "{}", tripJson(" ", "2027-05-14", "2027-05-16"),
                tripJson("x".repeat(121), "2027-05-14", "2027-05-16"), tripJson("Trip", "invalid", "2027-05-16"),
                tripJson("Trip", "2027-05-16", "2027-05-14"))) {
            assertThat(request("PUT", path, body).statusCode()).isEqualTo(400);
        }
        assertThat(request("GET", path, null).body()).contains("Activity trip");
        var valid = tripJson("x".repeat(120), "2028-02-29", "2028-02-29");
        assertThat(request("PUT", path, valid).statusCode()).isEqualTo(200);
        assertThat(request("PUT", "/api/trips/" + UUID.randomUUID(), valid).statusCode()).isEqualTo(404);
        assertThat(request("PUT", "/api/trips/invalid", valid).statusCode()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"trip-first-create", "trip-first-update", "activity-first-create", "activity-first-update"})
    void serializesTripDateChangesWithActivityWrites(String scenario) throws Exception {
        var id = activityTrip();
        var tripPath = "/api/trips/" + id;
        var activityPath = tripPath + "/activities";
        var activityId = scenario.endsWith("update") ? createActivity(activityPath) : null;
        var day = java.time.LocalDate.parse("2027-05-16");
        var activityRequest = new com.traveldna.backend.model.CreateActivityRequest(day, "Last day", "09:00", null, null, null, null, null, null);
        var tripRequest = new com.traveldna.backend.model.CreateTripRequest("Shortened",
                java.time.LocalDate.parse("2027-05-14"), java.time.LocalDate.parse("2027-05-15"));
        try (var executor = new org.springframework.security.concurrent.DelegatingSecurityContextExecutorService(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor())) {
            var pending = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<HttpResponse<String>>>();
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                if (scenario.startsWith("trip-first")) {
                    tripService.update(id, tripRequest);
                    pending.set(executor.submit(() -> request(activityId == null ? "POST" : "PUT",
                            activityId == null ? activityPath : activityPath + "/" + activityId,
                            activityJson("2027-05-16", "Last day", "09:00", ""))));
                } else {
                    if (activityId == null) activityService.create(id, activityRequest);
                    else activityService.update(id, activityId, activityRequest);
                    pending.set(executor.submit(() -> request("PUT", tripPath,
                            tripJson("Shortened", "2027-05-14", "2027-05-15"))));
                }
                awaitTripLockWait();
                assertThat(pending.get().isDone()).isFalse();
            });
            var response = pending.get().get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(response.statusCode()).isEqualTo(scenario.startsWith("trip-first") ? 400 : 409);
        }
        assertThat(jdbc.queryForObject("""
                select count(*) from traveldna.activities a join traveldna.trips t on a.trip_id = t.id
                where a.activity_date < t.start_date or a.activity_date > t.end_date
                """, Integer.class)).isZero();
    }

    @Test
    void deletesEmptyTripAndHandlesMissingAndInvalidIds() throws Exception {
        var id = activityTrip();
        var response = request("DELETE", "/api/trips/" + id, null);
        assertThat(response.statusCode()).isEqualTo(204);
        assertThat(response.body()).isEmpty();
        assertThat(request("GET", "/api/trips/" + id, null).statusCode()).isEqualTo(404);
        assertThat(request("GET", "/api/trips", null).body()).contains("\"items\":[]");
        assertThat(request("DELETE", "/api/trips/" + id, null).statusCode()).isEqualTo(404);
        assertThat(request("DELETE", "/api/trips/" + UUID.randomUUID(), null).statusCode()).isEqualTo(404);
        assertThat(request("DELETE", "/api/trips/invalid", null).statusCode()).isEqualTo(400);
    }

    @Test
    void deletesAllActivitiesAcrossDaysAndPagesButPreservesOtherTrips() throws Exception {
        var id = activityTrip();
        var other = activityTrip();
        var keptActivity = createActivity("/api/trips/" + other + "/activities");
        jdbc.update("""
                insert into traveldna.activities(id, trip_id, activity_date, name, start_time)
                select gen_random_uuid(), ?, date '2027-05-14' + (n % 3), 'Visit ' || n, time '09:00'
                from generate_series(1, 165) as n
                """, id);
        assertThat(request("DELETE", "/api/trips/" + id, null).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities where trip_id = ?", Integer.class, id)).isZero();
        assertThat(request("GET", "/api/trips/" + other, null).statusCode()).isEqualTo(200);
        assertThat(request("GET", "/api/trips/" + other + "/activities?date=2027-05-14", null).body()).contains(keptActivity.toString());
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(1);
    }

    @Test
    void rollsBackTripAndActivityDeletionTogether() throws Exception {
        var id = activityTrip();
        var activity = createActivity("/api/trips/" + id + "/activities");
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            tripService.delete(id);
            status.setRollbackOnly();
        });
        assertThat(request("GET", "/api/trips/" + id, null).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities where id = ?", Integer.class, activity)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"delete-first-create", "delete-first-activity", "delete-first-trip", "delete-first-delete",
            "write-first-create", "write-first-activity", "write-first-trip"})
    void serializesTripDeletionWithConcurrentWrites(String scenario) throws Exception {
        var id = activityTrip();
        var path = "/api/trips/" + id;
        var activityId = createActivity(path + "/activities");
        var day = java.time.LocalDate.parse("2027-05-14");
        var tripRequest = new com.traveldna.backend.model.CreateTripRequest("Edited", day, day.plusDays(2));
        var activityRequest = new com.traveldna.backend.model.CreateActivityRequest(day, "Edited", "12:00", null, null, null, null, null, null);
        try (var executor = new org.springframework.security.concurrent.DelegatingSecurityContextExecutorService(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor())) {
            var pending = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<HttpResponse<String>>>();
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                if (scenario.startsWith("delete-first")) {
                    tripService.delete(id);
                    pending.set(executor.submit(() -> {
                        if (scenario.endsWith("create")) return request("POST", path + "/activities", activityJson("2027-05-14", "New", "12:00", ""));
                        if (scenario.endsWith("activity")) return request("PUT", path + "/activities/" + activityId, activityJson("2027-05-14", "Edited", "12:00", ""));
                        if (scenario.endsWith("trip")) return request("PUT", path, tripJson("Edited", "2027-05-14", "2027-05-16"));
                        return request("DELETE", path, null);
                    }));
                } else {
                    if (scenario.endsWith("create")) activityService.create(id, activityRequest);
                    else if (scenario.endsWith("activity")) activityService.update(id, activityId, activityRequest);
                    else tripService.update(id, tripRequest);
                    pending.set(executor.submit(() -> request("DELETE", path, null)));
                }
                awaitTripLockWait();
                assertThat(pending.get().isDone()).isFalse();
            });
            assertThat(pending.get().get(10, java.util.concurrent.TimeUnit.SECONDS).statusCode())
                    .isEqualTo(scenario.startsWith("delete-first") ? 404 : 204);
        }
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trips", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isZero();
    }

    @Test
    void movesActivityBetweenBoundaryDaysPreservingIdentityAndContent() throws Exception {
        var tripId = activityTrip();
        var path = "/api/trips/" + tripId + "/activities";
        var id = createActivity(path);
        request("POST", path, activityJson("2027-05-16", "Morning", "08:00", ""));
        request("POST", path, activityJson("2027-05-16", "Evening", "18:00", ""));
        var moved = request("PUT", path + "/" + id, activityJson("2027-05-16", "Museum", "09:00", "Original"));
        assertThat(moved.statusCode()).isEqualTo(200);
        assertThat(moved.body()).contains(id.toString(), "\"date\":\"2027-05-16\"", "\"name\":\"Museum\"",
                "\"startTime\":\"09:00\"", "\"notes\":\"Original\"");
        assertThat(request("GET", path + "?date=2027-05-14", null).body()).contains("\"items\":[]");
        var target = request("GET", path + "?date=2027-05-16", null).body();
        assertThat(target.indexOf("Morning")).isLessThan(target.indexOf("Museum"));
        assertThat(target.indexOf("Museum")).isLessThan(target.indexOf("Evening"));
        assertThat(request("PUT", path + "/" + id, activityJson("2027-05-14", "Museum", "09:00", "Original")).statusCode()).isEqualTo(200);
        assertThat(request("GET", path + "?date=2027-05-16", null).body()).doesNotContain(id.toString());
        var original = request("GET", path + "/" + id, null).body();
        for (var date : new String[]{"2027-05-13", "2027-05-17"}) {
            assertThat(request("PUT", path + "/" + id, activityJson(date, "Changed", "10:00", "Changed")).statusCode()).isEqualTo(400);
            assertThat(request("GET", path + "/" + id, null).body()).isEqualTo(original);
        }
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select trip_id from traveldna.activities where id = ?", UUID.class, id)).isEqualTo(tripId);
    }

    @Test
    void readsSingleActivityForMoveReviewOnlyWithinItsParentTrip() throws Exception {
        var tripId = activityTrip();
        var path = "/api/trips/" + tripId + "/activities";
        var id = createActivity(path);
        var single = path + "/" + id;
        var response = request("GET", single, null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains(id.toString(), "Museum", "Original", "2027-05-14");
        assertThat(request("GET", "/api/trips/" + activityTrip() + "/activities/" + id, null).statusCode()).isEqualTo(404);
        assertThat(request("GET", path + "/" + UUID.randomUUID(), null).statusCode()).isEqualTo(404);
        assertThat(request("GET", path + "/invalid", null).statusCode()).isEqualTo(400);
        request("DELETE", single, null);
        assertThat(request("GET", single, null).statusCode()).isEqualTo(404);
    }

    private String locationJson() {
        return """
                {"placeId":"geoapify-test-place","name":"Colosseum","address":"Piazza del Colosseo, Rome",
                 "latitude":41.89021,"longitude":12.49223}
                """.strip();
    }

    private String withLocation(String activity, String location) {
        return activity.substring(0, activity.length() - 1) + ",\"location\":" + location + "}";
    }

    @Test
    void persistsEditsMovesAndRemovesSelectedLocation() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var created = request("POST", path, withLocation(activityJson("2027-05-14", "Visit", "09:00", "Tickets"), locationJson()));
        assertThat(created.statusCode()).isEqualTo(201);
        var matcher = java.util.regex.Pattern.compile("\"id\":\"([^\"]+)\"").matcher(created.body());
        assertThat(matcher.find()).isTrue();
        var id = UUID.fromString(matcher.group(1));
        var single = path + "/" + id;
        assertThat(created.body()).contains("Colosseum", "41.89021", "12.49223", "geoapify-test-place");
        assertThat(jdbc.queryForObject("select place_name from traveldna.activities where id = ?", String.class, id)).isEqualTo("Colosseum");
        assertThat(request("GET", path + "?date=2027-05-14", null).body()).contains("Piazza del Colosseo");
        var changed = locationJson().replace("Colosseum", "Roman Forum");
        assertThat(request("PUT", single, withLocation(activityJson("2027-05-16", "Visit", "09:00", "Tickets"), changed)).statusCode()).isEqualTo(200);
        assertThat(request("GET", single, null).body()).contains("Roman Forum", "geoapify-test-place", "2027-05-16");
        assertThat(request("PUT", single, withLocation(activityJson("2027-05-16", "Visit", "09:00", "Tickets"), "null")).statusCode()).isEqualTo(200);
        assertThat(request("GET", single, null).body()).contains("\"location\":null");
        assertThat(jdbc.queryForObject("select place_id from traveldna.activities where id = ?", String.class, id)).isNull();
    }

    @Test
    void rejectsIncompleteOrOutOfRangeLocationsWithoutChangingActivity() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var id = createActivity(path);
        var original = request("GET", path + "/" + id, null).body();
        for (var location : java.util.List.of("{}", locationJson().replace("41.89021", "91"),
                locationJson().replace("12.49223", "-181"), locationJson().replace("Colosseum", " "),
                locationJson().replace("geoapify-test-place", "x".repeat(1025)), locationJson().replace("Colosseum", "x".repeat(201)),
                locationJson().replace("Piazza del Colosseo, Rome", "x".repeat(501)))) {
            var body = withLocation(activityJson("2027-05-14", "Changed", "10:00", "Changed"), location);
            assertThat(request("PUT", path + "/" + id, body).statusCode()).isEqualTo(400);
            assertThat(request("POST", path, body).statusCode()).isEqualTo(400);
            assertThat(request("GET", path + "/" + id, null).body()).isEqualTo(original);
        }
    }

    @Test
    void databaseRejectsPartialLocationsAndInvalidCoordinates() throws Exception {
        var id = createActivity("/api/trips/" + activityTrip() + "/activities");
        assertThatThrownBy(() -> jdbc.update("update traveldna.activities set place_id = 'partial' where id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("""
                update traveldna.activities set place_id = 'id', place_name = 'Name', place_address = 'Address',
                place_latitude = 91, place_longitude = 12 where id = ?
                """, id)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void placeSearchRejectsInvalidInputAndWorksWithoutConfiguredKeyForOtherFeatures() throws Exception {
        assertThat(request("GET", "/api/places/search", null).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/places/search?query=a", null).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/places/search?query=Co", null).statusCode()).isEqualTo(503);
        assertThat(request("GET", "/api/places/search?query=Rome", null).statusCode()).isEqualTo(503);
        assertThat(request("GET", "/api/trips", null).statusCode()).isEqualTo(200);
    }

    private String withActivityDetails(String json, String duration, String category) {
        return json.substring(0, json.length() - 1) + ",\"durationMinutes\":" + duration + ",\"category\":" + category + "}";
    }

    @Test
    void persistsEditsMovesAndClearsActivityDurationAndCategoryAlongsideLocation() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var body = withLocation(withActivityDetails(activityJson("2027-05-14", "Visit", "23:30", "Tickets"), "90", "\"SIGHTSEEING\""), locationJson());
        var created = request("POST", path, body);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("\"durationMinutes\":90", "\"category\":\"SIGHTSEEING\"", "Colosseum");
        var id = UUID.fromString(created.body().split("\"id\":\"")[1].split("\"")[0]);
        var single = path + "/" + id;
        assertThat(jdbc.queryForObject("select duration_minutes from traveldna.activities where id = ?", Integer.class, id)).isEqualTo(90);
        assertThat(jdbc.queryForObject("select category from traveldna.activities where id = ?", String.class, id)).isEqualTo("SIGHTSEEING");
        assertThat(request("GET", path + "?date=2027-05-14", null).body()).contains("\"durationMinutes\":90", "\"category\":\"SIGHTSEEING\"");
        var moved = request("PUT", single, body.replace("2027-05-14", "2027-05-16").replace("90,", "120,").replace("SIGHTSEEING", "TRANSPORT"));
        assertThat(moved.statusCode()).isEqualTo(200);
        assertThat(moved.body()).contains("\"durationMinutes\":120", "\"category\":\"TRANSPORT\"", "\"date\":\"2027-05-16\"", "Colosseum");
        assertThat(request("GET", single, null).body()).contains(id.toString(), "\"durationMinutes\":120", "\"category\":\"TRANSPORT\"",
                "\"date\":\"2027-05-16\"", "Colosseum");
        assertThat(jdbc.queryForObject("select place_latitude from traveldna.activities where id = ?", java.math.BigDecimal.class, id))
                .isEqualByComparingTo("41.89021");
        assertThat(request("GET", path + "?date=2027-05-14", null).body()).doesNotContain(id.toString());
        var cleared = request("PUT", single, withActivityDetails(activityJson("2027-05-16", "Visit", "23:30", "Tickets"), "null", "null"));
        assertThat(cleared.statusCode()).isEqualTo(200);
        assertThat(cleared.body()).contains("\"durationMinutes\":null", "\"category\":null");
    }

    @Test
    void acceptsOptionalFieldsAndAllCategoriesWithDurationBoundaries() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var legacy = request("POST", path, activityJson("2027-05-14", "Old client", "09:00", ""));
        assertThat(legacy.statusCode()).isEqualTo(201);
        assertThat(legacy.body()).contains("\"durationMinutes\":null", "\"category\":null");
        var id = createActivity(path);
        for (var category : com.traveldna.backend.model.ActivityCategory.values()) {
            for (var duration : new String[]{"1", "1440", "null"}) {
                var response = request("PUT", path + "/" + id,
                        withActivityDetails(activityJson("2027-05-16", "Plan", "23:59", ""), duration, "\"" + category + "\""));
                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(response.body()).contains("\"durationMinutes\":" + duration, "\"category\":\"" + category + "\"");
            }
        }
        var omitted = request("PUT", path + "/" + id, activityJson("2027-05-14", "Cleared", "09:00", ""));
        assertThat(omitted.statusCode()).isEqualTo(200);
        assertThat(omitted.body()).contains("\"durationMinutes\":null", "\"category\":null");
    }

    @Test
    void invalidDurationOrCategoryCannotCreateOrMutateAnActivity() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var id = createActivity(path);
        var original = request("GET", path + "/" + id, null).body();
        var base = activityJson("2027-05-14", "Changed", "10:00", "Changed");
        for (var invalid : new String[]{
                withActivityDetails(base, "0", "null"), withActivityDetails(base, "-1", "null"),
                withActivityDetails(base, "1441", "null"), withActivityDetails(base, "1.5", "null"),
                withActivityDetails(base, "2147483648", "null"), withActivityDetails(base, "\"bad\"", "null"),
                withActivityDetails(base, "60", "\"UNKNOWN\""), withActivityDetails(base, "60", "\"food_drink\""),
                withActivityDetails(base, "60", "0"), withActivityDetails(base, "60", "{}")}) {
            assertThat(request("POST", path, invalid).statusCode()).isEqualTo(400);
            assertThat(request("PUT", path + "/" + id, invalid).statusCode()).isEqualTo(400);
            assertThat(request("GET", path + "/" + id, null).body()).isEqualTo(original);
        }
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(1);
    }

    @Test
    void databaseRejectsInvalidDurationAndCategoryWithoutRequiringEither() throws Exception {
        var id = createActivity("/api/trips/" + activityTrip() + "/activities");
        for (int invalid : new int[]{0, -1, 1441}) {
            assertThatThrownBy(() -> jdbc.update("update traveldna.activities set duration_minutes = ? where id = ?", invalid, id))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        assertThatThrownBy(() -> jdbc.update("update traveldna.activities set category = 'UNKNOWN' where id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbc.queryForObject("select duration_minutes from traveldna.activities where id = ?", Integer.class, id)).isNull();
        assertThat(jdbc.queryForObject("select category from traveldna.activities where id = ?", String.class, id)).isNull();
    }

    private String overlapJson(String date, String time, String duration, UUID excluded) {
        return "{\"date\":\"%s\",\"startTime\":\"%s\",\"durationMinutes\":%s,\"excludeActivityId\":%s}"
                .formatted(date, time, duration, excluded == null ? "null" : "\"" + excluded + "\"");
    }

    private UUID locatedActivity(String path, String name, String time, String date) throws Exception {
        var response = request("POST", path, withLocation(activityJson(date, name, time, ""), locationJson()));
        assertThat(response.statusCode()).isEqualTo(201);
        return UUID.fromString(tools.jackson.databind.json.JsonMapper.builder().build().readTree(response.body()).path("id").asText());
    }

    private String connectionJson(UUID target, String mode) {
        return "{\"targetActivityId\":\"%s\",\"mode\":%s}".formatted(target, mode == null ? "null" : "\"" + mode + "\"");
    }

    private String withIncoming(String body, UUID source, String mode) {
        return body.substring(0, body.length() - 1) + ",\"incomingConnection\":{\"sourceActivityId\":"
                + (source == null ? "null" : "\"" + source + "\"") + ",\"mode\":"
                + (mode == null ? "null" : "\"" + mode + "\"") + "}}";
    }

    private String predecessorJson(String date, String time, UUID excluded) {
        return "{\"date\":\"%s\",\"startTime\":\"%s\",\"excludeActivityId\":%s}"
                .formatted(date, time, excluded == null ? "null" : "\"" + excluded + "\"");
    }

    @Test
    void incomingTravelPreviewFindsPreviousAcrossTimelinePagesAndHandlesTiesAndSelf() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip + "/activities";
        assertThat(request("POST", path + "/previous-location", predecessorJson("2027-05-14", "09:00", null)).body())
                .contains("\"previous\":null", "\"ambiguous\":false");
        jdbc.update("""
                insert into traveldna.activities(id, trip_id, activity_date, name, start_time)
                select gen_random_uuid(), ?, '2027-05-14', 'No location ' || n, time '07:00'
                from generate_series(1, 55) n
                """, trip);
        var first = locatedActivity(path, "Hotel", "08:00", "2027-05-14");
        var preview = request("POST", path + "/previous-location", predecessorJson("2027-05-14", "09:00", null));
        assertThat(preview.statusCode()).isEqualTo(200);
        assertThat(preview.body()).contains(first.toString(), "Hotel").doesNotContain("No location");
        assertThat(request("POST", path + "/previous-location", predecessorJson("2027-05-14", "09:00", first)).body())
                .contains("\"previous\":null");
        locatedActivity(path, "Other at same time", "08:00", "2027-05-14");
        assertThat(request("POST", path + "/previous-location", predecessorJson("2027-05-14", "08:00", null)).body())
                .contains("\"previous\":null", "\"ambiguous\":true");
        var ids = jdbc.queryForList("select id from traveldna.activities where trip_id = ? and place_id is not null order by id", UUID.class, trip);
        var tiedEdit = request("POST", path + "/previous-location", predecessorJson("2027-05-14", "08:00", ids.getLast()));
        assertThat(tiedEdit.statusCode()).isEqualTo(200);
        assertThat(tiedEdit.body()).contains(ids.getFirst().toString(), "\"ambiguous\":false").doesNotContain(ids.getLast().toString());
    }

    @Test
    void incomingTravelSavesAtomicallyWithCreateEditMoveAndClearAndPreservesOmittedChoice() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var first = locatedActivity(path, "Hotel", "08:00", "2027-05-14");
        var body = withLocation(activityJson("2027-05-14", "Museum", "09:00", ""), locationJson());
        var created = request("POST", path, withIncoming(body, first, "BUS"));
        assertThat(created.statusCode()).isEqualTo(201);
        var id = UUID.fromString(tools.jackson.databind.json.JsonMapper.builder().build().readTree(created.body()).path("id").asText());
        assertThat(jdbc.queryForObject("select target_id from traveldna.activity_connections where source_id = ?", UUID.class, first)).isEqualTo(id);
        assertThat(jdbc.queryForObject("select mode from traveldna.activity_connections where source_id = ?", String.class, first)).isEqualTo("BUS");
        assertThat(request("PUT", path + "/" + id, withIncoming(body.replace("Museum", "Edited museum"), first, "CAR")).statusCode()).isEqualTo(200);
        assertThat(request("PUT", path + "/" + id, body).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select mode from traveldna.activity_connections where source_id = ?", String.class, first)).isEqualTo("CAR");
        var preview = request("POST", path + "/previous-location", predecessorJson("2027-05-14", "09:00", id));
        assertThat(preview.body()).contains("\"transportMode\":\"CAR\"", "\"targetActivityId\":\"" + id + "\"");
        assertThat(request("PUT", path + "/" + id, withIncoming(body, first, null)).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isZero();
        var nextDaySource = locatedActivity(path, "Port", "08:00", "2027-05-15");
        assertThat(request("PUT", path + "/" + id, withIncoming(body.replace("2027-05-14", "2027-05-15"), nextDaySource, "BOAT")).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select target_id from traveldna.activity_connections where source_id = ?", UUID.class, nextDaySource)).isEqualTo(id);
        assertThat(request("GET", path + "/map?date=2027-05-15", null).body()).contains("\"transportMode\":\"BOAT\"");
    }

    @Test
    void incomingTravelRejectsStalePairWithoutSavingAnyPartOfActivity() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip + "/activities";
        var first = locatedActivity(path, "Hotel", "08:00", "2027-05-14");
        var body = withLocation(activityJson("2027-05-14", "Museum", "10:00", ""), locationJson());
        var inserted = locatedActivity(path, "Inserted after preview", "09:00", "2027-05-14");
        assertThat(request("POST", path, withIncoming(body, first, "BUS")).statusCode()).isEqualTo(409);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities where trip_id = ?", Integer.class, trip)).isEqualTo(2);
        var id = locatedActivity(path, "Original", "10:00", "2027-05-14");
        var original = request("GET", path + "/" + id, null).body();
        assertThat(request("PUT", path + "/" + id, withIncoming(body, first, "BUS")).statusCode()).isEqualTo(409);
        assertThat(request("GET", path + "/" + id, null).body()).isEqualTo(original);
        assertThat(request("POST", path, withIncoming(body.replace("10:00", "08:00"), first, "BUS")).statusCode()).isEqualTo(409);
        assertThat(request("POST", path, withIncoming(body, null, "BUS")).statusCode()).isEqualTo(400);
        assertThat(request("POST", path, withIncoming(activityJson("2027-05-14", "No location", "11:00", ""), inserted, "BUS")).statusCode()).isEqualTo(400);
        var other = locatedActivity("/api/trips/" + activityTrip() + "/activities", "Other trip", "09:00", "2027-05-14");
        assertThat(request("POST", path, withIncoming(body.replace("10:00", "11:00"), other, "BUS")).statusCode()).isEqualTo(409);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isZero();
    }

    @Test
    void incomingTravelPreviewValidatesTripDateTimeAndEditingOwnership() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities/previous-location";
        for (var body : new String[]{"{}", predecessorJson("2027-05-13", "09:00", null), predecessorJson("2027-05-14", "24:00", null)}) {
            assertThat(request("POST", path, body).statusCode()).isEqualTo(400);
        }
        var otherId = createActivity("/api/trips/" + activityTrip() + "/activities");
        assertThat(request("POST", path, predecessorJson("2027-05-14", "09:00", otherId)).statusCode()).isEqualTo(404);
        assertThat(request("POST", "/api/trips/" + UUID.randomUUID() + "/activities/previous-location", predecessorJson("2027-05-14", "09:00", null)).statusCode()).isEqualTo(404);
    }

    @Test
    void activityConnectionSavesChangesClearsAndReadsWithMapProjection() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var source = locatedActivity(path, "Hotel", "08:00", "2027-05-14");
        request("POST", path, activityJson("2027-05-14", "No location", "08:30", ""));
        var target = locatedActivity(path, "Museum", "09:00", "2027-05-14");
        for (var mode : new String[]{"WALK", "CAR", "BUS", "FLIGHT", "BOAT"}) {
            assertThat(request("PUT", path + "/" + source + "/connection", connectionJson(target, mode)).statusCode()).isEqualTo(204);
            var map = request("GET", path + "/map?date=2027-05-14", null);
            assertThat(map.statusCode()).isEqualTo(200);
            assertThat(map.body()).contains("\"targetActivityId\":\"" + target + "\"", "\"transportMode\":\"" + mode + "\"");
            assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isEqualTo(1);
        }
        assertThat(request("PUT", path + "/" + source + "/connection", connectionJson(target, null)).statusCode()).isEqualTo(204);
        assertThat(request("PUT", path + "/" + source + "/connection", connectionJson(target, null)).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isZero();
    }

    @Test
    void activityConnectionRejectsNonAdjacentCrossDayCrossTripAndInvalidChoices() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip + "/activities";
        var source = locatedActivity(path, "First", "08:00", "2027-05-14");
        var target = locatedActivity(path, "Second", "09:00", "2027-05-14");
        var last = locatedActivity(path, "Last", "10:00", "2027-05-14");
        var otherDay = locatedActivity(path, "Other day", "09:00", "2027-05-15");
        var otherTrip = locatedActivity("/api/trips/" + activityTrip() + "/activities", "Other trip", "09:00", "2027-05-14");
        for (var invalid : new UUID[]{source, last, otherDay, otherTrip, UUID.randomUUID()}) {
            assertThat(request("PUT", path + "/" + source + "/connection", connectionJson(invalid, "BUS")).statusCode()).isEqualTo(409);
        }
        for (var invalid : new String[]{"{}", "null", connectionJson(target, "TRAIN"), "{\"targetActivityId\":\"" + target + "\",\"mode\":1}"}) {
            assertThat(request("PUT", path + "/" + source + "/connection", invalid).statusCode()).isEqualTo(400);
        }
        var noLocation = createActivity(path);
        assertThat(request("PUT", path + "/" + noLocation + "/connection", connectionJson(target, "BUS")).statusCode()).isEqualTo(400);
        assertThat(request("PUT", path + "/" + UUID.randomUUID() + "/connection", connectionJson(target, "BUS")).statusCode()).isEqualTo(404);
        assertThat(request("PUT", "/api/trips/" + UUID.randomUUID() + "/activities/" + source + "/connection", connectionJson(target, "BUS")).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isZero();
        assertThatThrownBy(() -> jdbc.update("insert into traveldna.activity_connections(source_id, target_id, mode) values (?, ?, 'BUS')", source, source))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void activityConnectionRemainsBoundToPairAndCascadesWhenEitherEndpointOrTripIsDeleted() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip + "/activities";
        var first = locatedActivity(path, "First", "08:00", "2027-05-14");
        var second = locatedActivity(path, "Second", "09:00", "2027-05-14");
        request("PUT", path + "/" + first + "/connection", connectionJson(second, "CAR"));
        var inserted = locatedActivity(path, "Inserted", "08:30", "2027-05-14");
        // A schedule change must never silently reassign an old mode to a different target.
        assertThat(jdbc.queryForObject("select target_id from traveldna.activity_connections where source_id = ?", UUID.class, first)).isEqualTo(second);
        assertThat(request("PUT", path + "/" + first + "/connection", connectionJson(second, "BUS")).statusCode()).isEqualTo(409);
        assertThat(request("PUT", path + "/" + first + "/connection", connectionJson(inserted, "WALK")).statusCode()).isEqualTo(204);
        assertThat(request("DELETE", path + "/" + inserted, null).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isZero();
        request("PUT", path + "/" + first + "/connection", connectionJson(second, "CAR"));
        assertThat(request("DELETE", path + "/" + first, null).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isZero();
        var third = locatedActivity(path, "Third", "10:00", "2027-05-14");
        request("PUT", path + "/" + second + "/connection", connectionJson(third, "BUS"));
        assertThat(request("DELETE", "/api/trips/" + trip, null).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isZero();
    }

    @Test
    void activityConnectionValidatesAfterConcurrentScheduleChangeCommits() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip + "/activities";
        var first = locatedActivity(path, "First", "08:00", "2027-05-14");
        var second = locatedActivity(path, "Second", "09:00", "2027-05-14");
        var last = locatedActivity(path, "Last", "10:00", "2027-05-14");
        var pending = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<HttpResponse<String>>>();
        try (var executor = new org.springframework.security.concurrent.DelegatingSecurityContextExecutorService(java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor())) {
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbc.queryForObject("select id from traveldna.trips where id = ? for update", UUID.class, trip);
                pending.set(executor.submit(() -> request("PUT", path + "/" + first + "/connection", connectionJson(second, "BUS"))));
                org.awaitility.Awaitility.await().during(Duration.ofMillis(200)).atMost(Duration.ofSeconds(2))
                        .untilAsserted(() -> assertThat(pending.get().isDone()).isFalse());
                jdbc.update("update traveldna.activities set start_time = '08:30' where id = ?", last);
            });
            assertThat(pending.get().get(10, java.util.concurrent.TimeUnit.SECONDS).statusCode()).isEqualTo(409);
        }
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isZero();
    }

    @Test
    void activityMapFiltersLocationsByTripDayAndPagesIndependentlyOfTimeline() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip + "/activities";
        jdbc.update("""
                insert into traveldna.activities(id, trip_id, activity_date, name, start_time)
                select gen_random_uuid(), ?, '2027-05-14', 'No location ' || n, time '07:00'
                from generate_series(1, 55) n
                """, trip);
        request("POST", path, withLocation(withActivityDetails(
                activityJson("2027-05-14", "Morning museum", "09:00", "Private notes"), "60", "null"), locationJson()));
        request("POST", path, withLocation(activityJson("2027-05-14", "Afternoon museum", "14:00", ""), locationJson()));
        request("POST", path, withLocation(activityJson("2027-05-15", "Another day", "09:00", ""), locationJson()));
        request("POST", "/api/trips/" + activityTrip() + "/activities",
                withLocation(activityJson("2027-05-14", "Another trip", "09:00", ""), locationJson()));
        var first = request("GET", path + "/map?date=2027-05-14&size=1&sort=name,desc", null);
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.body()).contains("Morning museum", "\"startTime\":\"09:00\"", "\"durationMinutes\":60", "Colosseum", "\"hasNext\":true")
                .doesNotContain("Afternoon museum", "Another day", "Another trip", "No location", "Private notes", "placeId", "\"notes\"", "\"link\"");
        var second = request("GET", path + "/map?date=2027-05-14&size=1&page=1", null);
        assertThat(second.statusCode()).isEqualTo(200);
        assertThat(second.body()).contains("Afternoon museum", "\"hasNext\":false").doesNotContain("Morning museum");
        assertThat(request("GET", path + "/map?date=2027-05-16", null).body())
                .contains("\"items\":[]", "\"hasNext\":false");
    }

    @Test
    void activityMapValidatesDayTripAndOffsetAndClampsPageSize() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities/map";
        assertThat(request("GET", path + "?date=2027-05-13", null).statusCode()).isEqualTo(400);
        assertThat(request("GET", path + "?date=invalid", null).statusCode()).isEqualTo(400);
        assertThat(request("GET", path, null).statusCode()).isEqualTo(400);
        assertThat(request("GET", path + "?date=2027-05-14&page=2147483647&size=100", null).statusCode()).isEqualTo(400);
        assertThat(request("GET", "/api/trips/" + UUID.randomUUID() + "/activities/map?date=2027-05-14", null).statusCode()).isEqualTo(404);
        var bounded = request("GET", path + "?date=2027-05-14&size=100000", null);
        assertThat(bounded.statusCode()).isEqualTo(200);
        assertThat(bounded.body()).contains("\"size\":100");
    }

    @Test
    void overlapCheckUsesHalfOpenIntervalsAndExcludesSelfUnknownDurationAndOtherTrips() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var created = request("POST", path, withActivityDetails(activityJson("2027-05-14", "Museum", "09:00", ""), "90", "null"));
        var id = UUID.fromString(created.body().split("\"id\":\"")[1].split("\"")[0]);
        request("POST", path, activityJson("2027-05-14", "Unknown duration", "09:45", ""));
        request("POST", path, withActivityDetails(activityJson("2027-05-14", "Ends at start", "08:00", ""), "60", "null"));
        request("POST", path, withActivityDetails(activityJson("2027-05-14", "Starts at end", "10:30", ""), "60", "null"));
        request("POST", "/api/trips/" + activityTrip() + "/activities",
                withActivityDetails(activityJson("2027-05-14", "Another trip", "09:30", ""), "60", "null"));
        var result = request("POST", path + "/overlaps", overlapJson("2027-05-14", "09:00", "90", null));
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(result.body()).contains("Museum", "\"hasMore\":false").doesNotContain("Unknown duration", "Ends at start", "Starts at end", "Another trip");
        assertThat(request("POST", path + "/overlaps", overlapJson("2027-05-14", "09:00", "90", id)).body())
                .isEqualTo("{\"items\":[],\"hasMore\":false}");
        assertThat(request("POST", path + "/overlaps", overlapJson("2027-05-14", "09:00", "null", null)).body())
                .isEqualTo("{\"items\":[],\"hasMore\":false}");
        // The preview is advisory: saving a known overlap must still succeed.
        assertThat(request("POST", path, withActivityDetails(activityJson("2027-05-14", "Intentional overlap", "09:30", ""), "30", "null")).statusCode())
                .isEqualTo(201);
    }

    @Test
    void overlapCheckHandlesMidnightAndBoundsResultsAcrossAllActivityPages() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        request("POST", path, withActivityDetails(activityJson("2027-05-14", "Overnight", "23:30", ""), "90", "null"));
        request("POST", path, withActivityDetails(activityJson("2027-05-16", "Next day", "00:00", ""), "60", "null"));
        assertThat(request("POST", path + "/overlaps", overlapJson("2027-05-15", "00:30", "30", null)).body()).contains("Overnight");
        assertThat(request("POST", path + "/overlaps", overlapJson("2027-05-15", "01:00", "30", null)).body()).doesNotContain("Overnight");
        assertThat(request("POST", path + "/overlaps", overlapJson("2027-05-15", "23:30", "90", null)).body()).contains("Next day");
        assertThat(request("POST", path + "/overlaps", overlapJson("2027-05-14", "23:30", "1440", null)).body()).contains("Overnight");
        // Conflicts must be checked in SQL, including rows beyond the first mobile page.
        jdbc.update("""
                insert into traveldna.activities(id, trip_id, activity_date, name, start_time)
                select gen_random_uuid(), ?::uuid, '2027-05-15', 'No duration ' || n, time '07:00'
                from generate_series(1, 55) n
                """, UUID.fromString(path.split("/")[3]));
        for (int i = 0; i < 7; i++) request("POST", path,
                withActivityDetails(activityJson("2027-05-15", "Conflict " + i, "09:0" + i, ""), "60", "null"));
        var result = request("POST", path + "/overlaps", overlapJson("2027-05-15", "09:00", "60", null));
        var json = tools.jackson.databind.json.JsonMapper.builder().build().readTree(result.body());
        assertThat(result.statusCode()).isEqualTo(200);
        assertThat(json.path("items").size()).isEqualTo(5);
        assertThat(json.path("hasMore").asBoolean()).isTrue();
        assertThat(result.body()).contains("Conflict 0", "Conflict 4").doesNotContain("Conflict 5", "Conflict 6");
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(64);
    }

    @Test
    void overlapCheckValidatesInputAndExcludedActivityOwnershipWithoutWriting() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var otherId = createActivity("/api/trips/" + activityTrip() + "/activities");
        for (var body : new String[]{overlapJson("2027-05-13", "09:00", "60", null),
                overlapJson("2027-05-14", "24:00", "60", null), overlapJson("2027-05-14", "09:00", "0", null),
                overlapJson("2027-05-14", "09:00", "1441", null), overlapJson("2027-05-14", "09:00", "1.5", null), "{}"}) {
            assertThat(request("POST", path + "/overlaps", body).statusCode()).isEqualTo(400);
        }
        assertThat(request("POST", path + "/overlaps", overlapJson("2027-05-14", "09:00", "60", otherId)).statusCode()).isEqualTo(404);
        assertThat(request("POST", path + "/overlaps", overlapJson("2027-05-14", "09:00", "60", UUID.randomUUID())).statusCode()).isEqualTo(404);
        assertThat(request("POST", "/api/trips/" + UUID.randomUUID() + "/activities/overlaps",
                overlapJson("2027-05-14", "09:00", "60", null)).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(1);
    }

    private String withActivityLink(String json, String link) throws Exception {
        return json.substring(0, json.length() - 1) + ",\"link\":"
                + tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(link) + "}";
    }

    @Test
    void activityLinkPersistsChangesMovesAndClearsAlongsideOtherDetails() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var body = withLocation(withActivityDetails(activityJson("2027-05-14", "Museum", "09:00", "Tickets"), "90", "\"SIGHTSEEING\""), locationJson());
        var created = request("POST", path, withActivityLink(body, "  https://example.com/tickets?day=1&lang=en#entry  "));
        assertThat(created.statusCode()).isEqualTo(201);
        var id = UUID.fromString(created.body().split("\"id\":\"")[1].split("\"")[0]);
        var single = path + "/" + id;
        assertThat(jdbc.queryForObject("select link from traveldna.activities where id = ?", String.class, id))
                .isEqualTo("https://example.com/tickets?day=1&lang=en#entry");
        assertThat(request("GET", path + "?date=2027-05-14", null).body()).contains("https://example.com/tickets?day=1&lang=en#entry");
        var changed = withActivityLink(body.replace("2027-05-14", "2027-05-16"), "http://example.org/reservation");
        assertThat(request("PUT", single, changed).statusCode()).isEqualTo(200);
        assertThat(request("GET", single, null).body()).contains("\"link\":\"http://example.org/reservation\"", "\"durationMinutes\":90", "\"category\":\"SIGHTSEEING\"", "Colosseum");
        var copied = request("POST", path, changed);
        assertThat(copied.statusCode()).isEqualTo(201);
        assertThat(copied.body()).contains("\"link\":\"http://example.org/reservation\"").doesNotContain(id.toString());
        assertThat(request("PUT", single, withActivityLink(body, "")).statusCode()).isEqualTo(200);
        assertThat(request("GET", single, null).body()).contains("\"link\":null");
    }

    @Test
    void activityLinkRejectsInvalidAddressesWithoutCreatingOrChangingRows() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var id = createActivity(path);
        var original = request("GET", path + "/" + id, null).body();
        for (var link : new String[]{"example.com", "javascript:alert(1)", "data:text/html,test", "file:///tmp/test", "intent://example.com",
                "//example.com", "https://", "https:///path", "https://user:pass@example.com", "https://example.com/a b",
                "https://example.com/a\nb", "https://example.com/\\path", "https://example.com/%zz", "https://example.com:0/path",
                "https://example.com:65536/path", "https://example.com/" + "x".repeat(2048)}) {
            var body = withActivityLink(activityJson("2027-05-14", "Changed", "10:00", "Changed"), link);
            assertThat(request("POST", path, body).statusCode()).as(link).isEqualTo(400);
            assertThat(request("PUT", path + "/" + id, body).statusCode()).as(link).isEqualTo(400);
        }
        assertThat(request("GET", path + "/" + id, null).body()).isEqualTo(original);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(1);
    }

    @Test
    void activityLinkSupportsEmptyLegacyValuesAndLengthBoundaryWithDatabaseGuards() throws Exception {
        var path = "/api/trips/" + activityTrip() + "/activities";
        var body = activityJson("2027-05-14", "Museum", "09:00", "");
        var id = createActivity(path);
        var single = path + "/" + id;
        var prefix = "https://example.com/";
        var boundary = prefix + "x".repeat(2048 - prefix.length());
        assertThat(request("PUT", single, withActivityLink(body, boundary)).statusCode()).isEqualTo(200);
        for (var link : new String[]{null, "", "  "}) {
            assertThat(request("PUT", single, withActivityLink(body, link)).statusCode()).isEqualTo(200);
            assertThat(request("GET", single, null).body()).contains("\"link\":null");
        }
        assertThat(request("PUT", single, withActivityLink(body, "https://example.com/tickets")).statusCode()).isEqualTo(200);
        assertThat(request("PUT", single, body).body()).contains("\"link\":null");
        for (var invalid : new String[]{"", "javascript:alert(1)", "https://example.com/a b", boundary + "x"}) {
            assertThatThrownBy(() -> jdbc.update("update traveldna.activities set link = ? where id = ?", invalid, id))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Test
    void tripDuplicateCopiesAllFieldsBeyondPaginationAndRemapsTiedConnectionsIndependently() throws Exception {
        var source = activityTrip();
        var path = "/api/trips/" + source + "/activities";
        var rich = withActivityLink(withLocation(withActivityDetails(
                activityJson("2027-05-14", "Museum", "09:00", "Tickets and meeting point"), "90", "\"SIGHTSEEING\""),
                locationJson()), "https://example.com/tickets");
        assertThat(request("POST", path, rich).statusCode()).isEqualTo(201);
        locatedActivity(path, "Hotel", "09:00", "2027-05-14");
        var tied = jdbc.queryForList("select id from traveldna.activities where trip_id = ? order by id", UUID.class, source);
        assertThat(request("PUT", path + "/" + tied.getFirst() + "/connection", connectionJson(tied.getLast(), "BUS")).statusCode()).isEqualTo(204);
        jdbc.update("""
                insert into traveldna.activities (id, trip_id, activity_date, name, start_time)
                select gen_random_uuid(), ?, date '2027-05-16', 'Extra ' || n, time '14:00'
                from generate_series(1, 31) n
                """, source);
        var created = request("POST", "/api/trips/" + source + "/duplicate", duplicateTripJson("  Another adventure  ", "2028-02-28"));
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("Another adventure", "2028-02-28", "2028-03-01");
        var copyPath = URI.create(created.headers().firstValue("Location").orElseThrow()).getPath();
        var copy = UUID.fromString(copyPath.substring("/api/trips/".length()));
        assertThat(copy).isNotEqualTo(source);
        assertThat(request("GET", copyPath, null).body()).isEqualTo(created.body());
        var contentSql = """
                select activity_date - cast(? as date) as relative_day, name, start_time, notes, duration_minutes,
                       category, link, place_id, place_name, place_address, place_latitude, place_longitude
                from traveldna.activities where trip_id = ? order by activity_date, start_time, id
                """;
        assertThat(jdbc.queryForList(contentSql, "2028-02-28", copy))
                .isEqualTo(jdbc.queryForList(contentSql, "2027-05-14", source)).hasSize(33);
        var sourceIds = jdbc.queryForList("select id from traveldna.activities where trip_id = ?", UUID.class, source);
        var copyIds = jdbc.queryForList("select id from traveldna.activities where trip_id = ?", UUID.class, copy);
        assertThat(copyIds).doesNotContainAnyElementsOf(sourceIds);
        var copiedConnection = jdbc.queryForMap("""
                select s.trip_id as source_trip, t.trip_id as target_trip, c.mode
                from traveldna.activity_connections c join traveldna.activities s on s.id = c.source_id
                join traveldna.activities t on t.id = c.target_id where s.trip_id = ?
                """, copy);
        assertThat(copiedConnection).containsEntry("source_trip", copy).containsEntry("target_trip", copy).containsEntry("mode", "BUS");
        var map = request("GET", copyPath + "/activities/map?date=2028-02-28", null);
        assertThat(map.body()).contains("BUS", "targetActivityId");
        jdbc.update("update traveldna.activities set name = 'Changed copy' where id = ?", copyIds.getFirst());
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities where trip_id = ? and name = 'Changed copy'", Integer.class, source)).isZero();
        assertThat(request("DELETE", copyPath, null).statusCode()).isEqualTo(204);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities where trip_id = ?", Integer.class, source)).isEqualTo(33);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isEqualTo(1);
    }

    @Test
    void tripDuplicateSupportsEmptySingleDayAndKeepsOwnershipOnServer() throws Exception {
        var created = request("POST", "/api/trips", tripJson("Empty", "2027-01-01", "2027-01-01"));
        var path = URI.create(created.headers().firstValue("Location").orElseThrow()).getPath();
        var json = duplicateTripJson("Leap day", "2028-02-29");
        json = json.substring(0, json.length() - 1) + ",\"ownerId\":\"" + TestAuthConfiguration.OTHER + "\"}";
        var copy = request("POST", path + "/duplicate", json);
        assertThat(copy.statusCode()).isEqualTo(201);
        assertThat(copy.body()).contains("\"startDate\":\"2028-02-29\"", "\"endDate\":\"2028-02-29\"");
        var copyPath = URI.create(copy.headers().firstValue("Location").orElseThrow()).getPath();
        assertThat(requestAs(TestAuthConfiguration.token(TestAuthConfiguration.OTHER), "GET", copyPath, null).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trips where owner_id = ?", Integer.class, TestAuthConfiguration.USER)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isZero();
    }

    @Test
    void tripDuplicateRejectsInvalidDatesNamesAndForeignTripsWithoutWriting() throws Exception {
        var source = activityTrip();
        var path = "/api/trips/" + source + "/duplicate";
        for (var body : new String[]{"{}", "null", duplicateTripJson(" ", "2028-01-01"),
                duplicateTripJson("x".repeat(121), "2028-01-01"), duplicateTripJson("Copy", "not-a-date"),
                duplicateTripJson("Copy", "0000-01-01"), duplicateTripJson("Copy", "9999-12-31")}) {
            assertThat(request("POST", path, body).statusCode()).as(body).isEqualTo(400);
        }
        var body = duplicateTripJson("Copy", "2028-01-01");
        assertThat(request("POST", "/api/trips/" + UUID.randomUUID() + "/duplicate", body).statusCode()).isEqualTo(404);
        assertThat(requestAs(TestAuthConfiguration.token(TestAuthConfiguration.OTHER), "POST", path, body).statusCode()).isEqualTo(404);
        assertThat(requestAs(null, "POST", path, body).statusCode()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trips", Integer.class)).isEqualTo(1);
    }

    @Test
    void tripDuplicateRollsBackTripAndBulkCopiedContentsTogether() throws Exception {
        var source = activityTrip();
        var path = "/api/trips/" + source + "/activities";
        var first = locatedActivity(path, "Hotel", "08:00", "2027-05-14");
        var second = locatedActivity(path, "Museum", "09:00", "2027-05-14");
        request("PUT", path + "/" + first + "/connection", connectionJson(second, "CAR"));
        new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            tripService.duplicate(source, new com.traveldna.backend.model.DuplicateTripRequest("Rollback", java.time.LocalDate.of(2028, 1, 1)));
            assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(4);
            assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isEqualTo(2);
            status.setRollbackOnly();
        });
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trips", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activity_connections", Integer.class)).isEqualTo(1);
    }

    @Test
    void tripDuplicateWaitsForConcurrentChangesBeforeTakingItsSnapshot() throws Exception {
        var source = activityTrip();
        var activity = createActivity("/api/trips/" + source + "/activities");
        var pending = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<HttpResponse<String>>>();
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbc.queryForObject("select id from traveldna.trips where id = ? for update", UUID.class, source);
                pending.set(executor.submit(() -> request("POST", "/api/trips/" + source + "/duplicate", duplicateTripJson("Snapshot", "2028-01-01"))));
                awaitTripLockWait();
                jdbc.update("update traveldna.activities set name = 'Latest saved plan' where id = ?", activity);
            });
            var result = pending.get().get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(result.statusCode()).isEqualTo(201);
            var copied = URI.create(result.headers().firstValue("Location").orElseThrow()).getPath();
            assertThat(request("GET", copied + "/activities?date=2028-01-01", null).body()).contains("Latest saved plan");
        }
    }

    private String duplicateTripJson(String name, String startDate) {
        return "{\"name\":\"%s\",\"startDate\":\"%s\"}".formatted(name, startDate);
    }

    @Test
    void sharingViewerCanReadAllTripDataButCannotMutateDuplicateOrShareIt() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip;
        var first = locatedActivity(path + "/activities", "Hotel", "08:00", "2027-05-14");
        var next = locatedActivity(path + "/activities", "Museum", "09:00", "2027-05-14");
        request("PUT", path + "/activities/" + first + "/connection", connectionJson(next, "BUS"));
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        var code = sharingCode(trip);
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(code)).body()).contains("\"access\":\"VIEWER\"");
        for (var read : new String[]{path, path + "/activities?date=2027-05-14", path + "/activities/" + first,
                path + "/activities/map?date=2027-05-14"}) assertThat(requestAs(viewer, "GET", read, null).statusCode()).isEqualTo(200);
        assertThat(requestAs(viewer, "POST", path + "/activities/overlaps", overlapJson("2027-05-14", "09:00", "60", null)).statusCode()).isEqualTo(200);
        assertThat(requestAs(viewer, "POST", path + "/activities/previous-location", predecessorJson("2027-05-14", "10:00", null)).statusCode()).isEqualTo(200);
        assertThat(requestAs(viewer, "PUT", path, tripJson("Changed", "2027-05-14", "2027-05-16")).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "DELETE", path, null).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "POST", path + "/duplicate", duplicateTripJson("Stolen", "2028-01-01")).statusCode()).isEqualTo(404);
        var activity = activityJson("2027-05-14", "Changed", "10:00", "");
        assertThat(requestAs(viewer, "POST", path + "/activities", activity).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "PUT", path + "/activities/" + first, activity).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "DELETE", path + "/activities/" + first, null).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "PUT", path + "/activities/" + first + "/connection", connectionJson(next, "CAR")).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "POST", path + "/invitation", null).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "DELETE", path + "/sharing", null).statusCode()).isEqualTo(404);
        assertThat(request("GET", path, null).body()).contains("Activity trip", "\"access\":\"OWNER\"");
        assertThat(jdbc.queryForObject("select count(*) from traveldna.activities", Integer.class)).isEqualTo(2);
    }

    @Test
    void sharingInvitationRotatesExpiresAndStoresOnlyItsHash() throws Exception {
        var trip = activityTrip();
        var first = sharingCode(trip);
        var latest = sharingCode(trip);
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        assertThat(first).hasSize(43).isNotEqualTo(latest);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_invitations", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select token_hash from traveldna.trip_invitations", String.class)).hasSize(64).isNotEqualTo(latest);
        assertThat(jdbc.queryForObject("select expires_at between now() + interval '6 days' and now() + interval '8 days' from traveldna.trip_invitations", Boolean.class)).isTrue();
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(first)).statusCode()).isEqualTo(404);
        jdbc.update("update traveldna.trip_invitations set expires_at = now() - interval '1 minute'");
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(latest)).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_members", Integer.class)).isZero();
    }

    @Test
    void sharingGroupCodeAcceptsMultipleRecipientsAndIsIdempotentUnderConcurrency() throws Exception {
        var trip = activityTrip();
        var code = sharingCode(trip);
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        var third = TestAuthConfiguration.token(UUID.fromString("33333333-3333-4333-8333-333333333333"));
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var one = executor.submit(() -> requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(code)));
            var two = executor.submit(() -> requestAs(third, "POST", "/api/trip-invitations/accept", joinJson(code)));
            var a = one.get(10, java.util.concurrent.TimeUnit.SECONDS);
            var b = two.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(java.util.List.of(a.statusCode(), b.statusCode())).containsOnly(200);
            var winner = a.statusCode() == 200 ? viewer : third;
            jdbc.update("update traveldna.trip_invitations set expires_at = now() - interval '1 minute'");
            assertThat(requestAs(winner, "POST", "/api/trip-invitations/accept", joinJson(code)).statusCode()).isEqualTo(200);
        }
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_members", Integer.class)).isEqualTo(2);
    }

    @Test
    void sharingStopRevokesAllMembersAndCodesIncludingWaitingAcceptance() throws Exception {
        var trip = activityTrip();
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        var used = sharingCode(trip);
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(used)).statusCode()).isEqualTo(200);
        var active = sharingCode(trip);
        var pending = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<HttpResponse<String>>>();
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbc.queryForObject("select id from traveldna.trips where id = ? for update", UUID.class, trip);
                pending.set(executor.submit(() -> requestAs(TestAuthConfiguration.token(UUID.fromString("33333333-3333-4333-8333-333333333333")),
                        "POST", "/api/trip-invitations/accept", joinJson(active))));
                awaitTripLockWait();
                jdbc.update("delete from traveldna.trip_invitations where trip_id = ?", trip);
                jdbc.update("delete from traveldna.trip_members where trip_id = ?", trip);
            });
            assertThat(pending.get().get(10, java.util.concurrent.TimeUnit.SECONDS).statusCode()).isEqualTo(404);
        }
        assertThat(requestAs(viewer, "GET", "/api/trips/" + trip, null).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "GET", "/api/trips/" + trip + "/activities?date=2027-05-14", null).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "GET", "/api/trips/" + trip + "/activities/map?date=2027-05-14", null).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(used)).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "GET", "/api/trips?scope=SHARED", null).body()).contains("\"totalElements\":0");
        var again = sharingCode(trip);
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(again)).statusCode()).isEqualTo(200);
        assertThat(request("DELETE", "/api/trips/" + trip + "/sharing", null).statusCode()).isEqualTo(204);
        assertThat(request("DELETE", "/api/trips/" + trip + "/sharing", null).statusCode()).isEqualTo(204);
        assertThat(requestAs(viewer, "GET", "/api/trips/" + trip, null).statusCode()).isEqualTo(404);
    }

    @Test
    void sharingListsArePaginatedPrivateAndSeparateFromOwnedTrips() throws Exception {
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        for (int i = 0; i < 3; i++) {
            var trip = activityTrip();
            assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(sharingCode(trip))).statusCode()).isEqualTo(200);
        }
        requestAs(viewer, "POST", "/api/trips", tripJson("Viewer own trip", "2028-01-01", "2028-01-02"));
        var shared = requestAs(viewer, "GET", "/api/trips?scope=SHARED&size=1", null);
        assertThat(shared.statusCode()).isEqualTo(200);
        assertThat(shared.body()).contains("\"totalElements\":3", "\"totalPages\":3", "\"hasNext\":true", "\"access\":\"VIEWER\"")
                .doesNotContain("Viewer own trip");
        assertThat(requestAs(viewer, "GET", "/api/trips?scope=SHARED&size=1&page=2", null).body()).contains("\"hasNext\":false");
        assertThat(requestAs(viewer, "GET", "/api/trips", null).body()).contains("Viewer own trip", "\"totalElements\":1").doesNotContain("Activity trip");
        assertThat(request("GET", "/api/trips?scope=SHARED", null).body()).contains("\"totalElements\":0");
        assertThat(request("GET", "/api/trips?scope=INVALID", null).statusCode()).isEqualTo(400);
    }

    @Test
    void sharingValidatesAuthenticationAndCodeWithoutAllowingOwnerOrRoleForgery() throws Exception {
        var trip = activityTrip();
        var code = sharingCode(trip);
        assertThat(requestAs(null, "POST", "/api/trips/" + trip + "/invitation", null).statusCode()).isEqualTo(401);
        assertThat(requestAs(null, "POST", "/api/trip-invitations/accept", joinJson(code)).statusCode()).isEqualTo(401);
        assertThat(requestAs(null, "DELETE", "/api/trips/" + trip + "/sharing", null).statusCode()).isEqualTo(401);
        assertThat(request("POST", "/api/trip-invitations/accept", joinJson(code)).statusCode()).isEqualTo(400);
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        for (var invalid : new String[]{"{}", "null", joinJson("short"), joinJson("!".repeat(43))})
            assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", invalid).statusCode()).isEqualTo(400);
        var forged = "{\"code\":\"" + code + "\",\"role\":\"OWNER\",\"userId\":\"" + TestAuthConfiguration.USER + "\"}";
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", forged).body()).contains("\"access\":\"VIEWER\"");
        assertThat(jdbc.queryForObject("select user_id from traveldna.trip_members", UUID.class)).isEqualTo(TestAuthConfiguration.OTHER);
    }

    @Test
    void sharingDoesNotCopyMembershipAndCascadesWhenTripIsDeleted() throws Exception {
        var trip = activityTrip();
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        requestAs(viewer, "POST", "/api/trip-invitations/accept", joinJson(sharingCode(trip)));
        var copy = request("POST", "/api/trips/" + trip + "/duplicate", duplicateTripJson("Private copy", "2028-01-01"));
        var copyPath = URI.create(copy.headers().firstValue("Location").orElseThrow()).getPath();
        assertThat(requestAs(viewer, "GET", copyPath, null).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_members", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_invitations", Integer.class)).isEqualTo(1);
        request("DELETE", "/api/trips/" + trip, null);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_members", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_invitations", Integer.class)).isZero();
    }

    @Test
    void groupRosterIsPaginatedVisibleOnlyToGroupAndUsesPublicNames() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip;
        var code = sharingCode(trip);
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        var third = TestAuthConfiguration.token(UUID.fromString("33333333-3333-4333-8333-333333333333"));
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "  Ana  ")).statusCode()).isEqualTo(200);
        assertThat(requestAs(third, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "Marko")).statusCode()).isEqualTo(200);
        var group = request("GET", path + "/group?size=1", null);
        assertThat(group.statusCode()).isEqualTo(200);
        assertThat(group.body()).contains("Trip owner", "\"role\":\"OWNER\"", "Ana", "\"totalElements\":2", "\"hasNext\":true").doesNotContain("email");
        assertThat(request("GET", path + "/group?size=1&page=1", null).body()).contains("Marko", "\"hasNext\":false");
        assertThat(requestAs(viewer, "GET", path + "/group", null).body()).contains("\"displayName\":\"Ana\",\"role\":\"VIEWER\",\"currentUser\":true");
        var offPageSelf = tools.jackson.databind.json.JsonMapper.builder().build().readTree(
                requestAs(viewer, "GET", path + "/group?size=1&page=1", null).body());
        assertThat(offPageSelf.get("self").get("displayName").asString()).isEqualTo("Ana");
        assertThat(offPageSelf.get("self").get("currentUser").asBoolean()).isTrue();
        assertThat(offPageSelf.get("items").get(0).get("displayName").asString()).isEqualTo("Marko");
        var stranger = TestAuthConfiguration.token(UUID.fromString("44444444-4444-4444-8444-444444444444"));
        assertThat(requestAs(stranger, "GET", path + "/group", null).statusCode()).isEqualTo(404);
        assertThat(request("GET", path + "/group?page=2147483647&size=100", null).statusCode()).isEqualTo(400);
    }

    @Test
    void groupRemovalBlocksCurrentCodeForThatMemberButNewCodeAllowsReinvitation() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip;
        var code = sharingCode(trip);
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        var third = TestAuthConfiguration.token(UUID.fromString("33333333-3333-4333-8333-333333333333"));
        requestAs(viewer, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "Ana"));
        assertThat(request("DELETE", path + "/members/" + TestAuthConfiguration.OTHER, null).statusCode()).isEqualTo(204);
        assertThat(request("DELETE", path + "/members/" + TestAuthConfiguration.OTHER, null).statusCode()).isEqualTo(204);
        assertThat(requestAs(viewer, "GET", path, null).statusCode()).isEqualTo(404);
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "Ana")).statusCode()).isEqualTo(404);
        assertThat(requestAs(third, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "Marko")).statusCode()).isEqualTo(200);
        assertThat(requestAs(third, "DELETE", path + "/members/" + TestAuthConfiguration.OTHER, null).statusCode()).isEqualTo(404);
        assertThat(request("DELETE", path + "/members/" + TestAuthConfiguration.USER, null).statusCode()).isEqualTo(400);
        var next = sharingCode(trip);
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", groupJoinJson(next, "Ana again")).statusCode()).isEqualTo(200);
        assertThat(requestAs(third, "GET", path, null).statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_member_blocks", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_members", Integer.class)).isEqualTo(2);
    }

    @Test
    void groupMemberCanRenameSelfAndLeaveWhileOwnerCannotLeave() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip;
        var code = sharingCode(trip);
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        requestAs(viewer, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "Ana"));
        assertThat(requestAs(viewer, "PUT", path + "/members/me", "{\"displayName\":\"  New name  \"}").statusCode()).isEqualTo(204);
        assertThat(request("GET", path + "/group", null).body()).contains("New name").doesNotContain("\"displayName\":\"Ana\"");
        for (var body : new String[]{"{}", "{\"displayName\":\" \"}", "{\"displayName\":\"" + "x".repeat(81) + "\"}"})
            assertThat(requestAs(viewer, "PUT", path + "/members/me", body).statusCode()).isEqualTo(400);
        assertThat(request("DELETE", path + "/members/me", null).statusCode()).isEqualTo(400);
        assertThat(request("PUT", path + "/members/me", "{\"displayName\":\"Owner\"}").statusCode()).isEqualTo(400);
        assertThat(requestAs(viewer, "DELETE", path + "/members/me", null).statusCode()).isEqualTo(204);
        assertThat(requestAs(viewer, "GET", path + "/group", null).statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_member_blocks", Integer.class)).isZero();
        assertThat(requestAs(viewer, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "Back again")).statusCode()).isEqualTo(200);
        request("DELETE", path + "/members/" + TestAuthConfiguration.OTHER, null);
        request("DELETE", path + "/sharing", null);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_member_blocks", Integer.class)).isZero();
    }

    @Test
    void groupRemovalCannotBeUndoneByAConcurrentJoinAndBlocksCascadeOnDelete() throws Exception {
        var trip = activityTrip();
        var path = "/api/trips/" + trip;
        var viewer = TestAuthConfiguration.token(TestAuthConfiguration.OTHER);
        var code = sharingCode(trip);
        requestAs(viewer, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "Ana"));
        var pending = new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<HttpResponse<String>>>();
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            new org.springframework.transaction.support.TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                jdbc.queryForObject("select id from traveldna.trips where id = ? for update", UUID.class, trip);
                pending.set(executor.submit(() -> requestAs(viewer, "POST", "/api/trip-invitations/accept", groupJoinJson(code, "Ana"))));
                awaitTripLockWait();
                jdbc.update("delete from traveldna.trip_members where trip_id = ? and user_id = ?", trip, TestAuthConfiguration.OTHER);
                jdbc.update("insert into traveldna.trip_member_blocks(trip_id,user_id) values (?,?)", trip, TestAuthConfiguration.OTHER);
            });
            assertThat(pending.get().get(10, java.util.concurrent.TimeUnit.SECONDS).statusCode()).isEqualTo(404);
        }
        var copy = request("POST", path + "/duplicate", duplicateTripJson("Private copy", "2028-01-01"));
        assertThat(copy.statusCode()).isEqualTo(201);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_member_blocks", Integer.class)).isEqualTo(1);
        request("DELETE", path, null);
        assertThat(jdbc.queryForObject("select count(*) from traveldna.trip_member_blocks", Integer.class)).isZero();
    }

    private String groupJoinJson(String code, String name) {
        return "{\"code\":\"%s\",\"displayName\":\"%s\"}".formatted(code, name);
    }

    private String sharingCode(UUID trip) throws Exception {
        var result = request("POST", "/api/trips/" + trip + "/invitation", null);
        assertThat(result.statusCode()).isEqualTo(201);
        return tools.jackson.databind.json.JsonMapper.builder().build().readTree(result.body()).get("code").asString();
    }

    private String joinJson(String code) { return "{\"code\":\"" + code + "\"}"; }

    private void awaitTripLockWait() {
        var deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (System.nanoTime() < deadline) {
            jdbc.execute("select pg_stat_clear_snapshot()");
            if (jdbc.queryForObject("""
                    select count(*) from pg_stat_activity where datname = current_database()
                    and wait_event_type = 'Lock' and query like '%trips%'
                    """, Integer.class) > 0) return;
            try { Thread.sleep(20); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
        }
        throw new AssertionError("Expected the concurrent request to wait for the trip row lock");
    }
}
