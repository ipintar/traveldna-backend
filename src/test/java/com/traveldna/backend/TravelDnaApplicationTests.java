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

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TravelDnaApplicationTests {
    @Value("${local.server.port}")
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private Flyway flyway;

    @BeforeEach
    void clearTrips() {
        jdbc.update("delete from traveldna.trips");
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
        assertThat(request("GET", "/api/trips", null).body()).isEqualTo("[]");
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
        try (var client = HttpClient.newHttpClient()) {
            var builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .timeout(Duration.ofSeconds(10));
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
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("2");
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
}
