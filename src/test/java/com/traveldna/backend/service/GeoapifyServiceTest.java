package com.traveldna.backend.service;

import com.sun.net.httpserver.HttpServer;
import com.traveldna.backend.configuration.GeoapifyProperties;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.*;

class GeoapifyServiceTest {
    private static String place(String id, String name) {
        return "{\"place_id\":\"%s\",\"name\":\"%s\",\"formatted\":\"Rome, Italy\",\"lat\":41.89,\"lon\":12.49}".formatted(id, name);
    }

    @Test
    void returnsValidatedUniqueSuggestionsWithCoordinatesAndAtMostFiveResults() throws Exception {
        var body = new StringBuilder("{\"results\":[{},");
        body.append(place("a", "Colosseum")).append(',').append(place("a", "Duplicate"));
        for (int i = 0; i < 7; i++) body.append(',').append(place("p" + i, "Museum"));
        body.append("]}");
        try (var fixture = new Fixture(200, body.toString(), Duration.ofSeconds(2), 0)) {
            var results = fixture.service.search("  Colosseum, Rome  ");
            assertThat(results).hasSize(5);
            assertThat(results.getFirst().name()).isEqualTo("Colosseum");
            assertThat(results.getFirst().latitude()).isEqualByComparingTo("41.89");
            assertThat(fixture.query).contains("limit=5", "format=json", "text=Colosseum%2C+Rome", "apiKey=test-key").doesNotContain("bias=");
            assertThat(fixture.path).isEqualTo("/v1/geocode/search");
        }
    }

    @Test
    void usesAddressLineWhenNameIsAbsentAndSkipsInvalidCoordinates() throws Exception {
        var body = "{\"results\":[" + place("bad", "Invalid").replace("41.89", "91") + ","
                + place("valid", "Fallback").replace("\"name\":\"Fallback\"", "\"address_line1\":\"Main square\"") + "]}";
        try (var fixture = new Fixture(200, body, Duration.ofSeconds(2), 0)) {
            assertThat(fixture.service.search("Rome")).singleElement().satisfies(p -> assertThat(p.name()).isEqualTo("Main square"));
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 429, 500, 503})
    void sanitizesProviderErrors(int status) throws Exception {
        try (var fixture = new Fixture(status, "Secret test-key provider internals", Duration.ofSeconds(2), 0)) {
            assertThatThrownBy(() -> fixture.service.search("Rome"))
                    .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                        assertThat(error.getStatusCode().value()).isEqualTo(status == 429 ? 429 : status == 401 || status == 403 ? 503 : 502);
                        assertThat(error.toString()).doesNotContain("test-key", "internals");
                        assertThat(error.getCause()).isNull();
                    });
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"invalid JSON", "{}", "{\"results\":{}}"})
    void rejectsMalformedProviderResponses(String body) throws Exception {
        try (var fixture = new Fixture(200, body, Duration.ofSeconds(2), 0)) {
            assertThatThrownBy(() -> fixture.service.search("Rome")).isInstanceOfSatisfying(ResponseStatusException.class,
                    e -> assertThat(e.getStatusCode().value()).isEqualTo(502));
        }
    }

    @Test
    void timesOutWithoutExposingRequestUriOrKey() throws Exception {
        try (var fixture = new Fixture(200, "{\"results\":[]}", Duration.ofMillis(100), 500)) {
            assertThatThrownBy(() -> fixture.service.search("Rome")).isInstanceOfSatisfying(ResponseStatusException.class, e -> {
                assertThat(e.getStatusCode().value()).isEqualTo(504);
                assertThat(e.toString()).doesNotContain("test-key", "http://");
            });
        }
    }

    @Test
    void missingKeyAndInvalidQueriesDoNotCallProvider() throws Exception {
        try (var fixture = new Fixture(200, "{\"results\":[]}", Duration.ofSeconds(2), 0);
             var factory = Validation.buildDefaultValidatorFactory()) {
            for (var query : new String[]{" ", "a", "x".repeat(201)}) {
                assertThatThrownBy(() -> fixture.service.search(query)).isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(400));
            }
            var config = fixture.settings("");
            var service = new GeoapifyService(config, JsonMapper.builder().build(), factory.getValidator());
            try {
                assertThatThrownBy(() -> service.search("Rome")).isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode().value()).isEqualTo(503));
                assertThat(fixture.calls.get()).isZero();
                assertThat(fixture.settings("private-key").toString()).doesNotContain("private-key");
            } finally { service.close(); }
        }
    }

    @Test
    void enforcesSpacingDailyBudgetAndUtcReset() {
        var clock = new MutableClock();
        var settings = new GeoapifyProperties("test", URI.create("https://api.geoapify.com"), Duration.ofSeconds(1), Duration.ofSeconds(2), 4, 2);
        var limiter = new PlaceSearchLimiter(settings, clock);
        assertThat(limiter.acquire()).isTrue();
        assertThat(limiter.acquire()).isFalse();
        clock.now = clock.now.plusMillis(250);
        assertThat(limiter.acquire()).isTrue();
        clock.now = clock.now.plusSeconds(1);
        assertThat(limiter.acquire()).isFalse();
        clock.now = clock.now.plus(Duration.ofDays(1));
        assertThat(limiter.acquire()).isTrue();
    }

    @Test
    void simultaneousSearchesShareOneRateLimit() {
        var limiter = new PlaceSearchLimiter(new GeoapifyProperties("test", URI.create("https://api.geoapify.com"),
                Duration.ofSeconds(1), Duration.ofSeconds(2), 4, 2500), new MutableClock());
        var admitted = IntStream.range(0, 32).parallel().filter(i -> limiter.acquire()).count();
        assertThat(admitted).isEqualTo(1);
    }

    private static final class MutableClock extends Clock {
        Instant now = Instant.parse("2027-01-01T10:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }

    private static final class Fixture implements AutoCloseable {
        final HttpServer server;
        final GeoapifyService service;
        final ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        final AtomicInteger calls = new AtomicInteger();
        final Duration timeout;
        volatile String query;
        volatile String path;

        Fixture(int status, String body, Duration timeout, int delay) throws Exception {
            this.timeout = timeout;
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/v1/geocode/search", exchange -> {
                calls.incrementAndGet();
                path = exchange.getRequestURI().getPath();
                query = exchange.getRequestURI().getRawQuery();
                if (delay > 0) try { Thread.sleep(delay); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                try (exchange) {
                    var data = body.getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(status, data.length);
                    exchange.getResponseBody().write(data);
                } catch (IOException ignored) { /* A timed-out client may close the test connection. */ }
            });
            server.start();
            service = new GeoapifyService(settings("test-key"), JsonMapper.builder().build(), factory.getValidator());
        }
        GeoapifyProperties settings(String key) {
            return new GeoapifyProperties(key, URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                    Duration.ofSeconds(1), timeout, 4, 2500);
        }
        public void close() { service.close(); server.stop(0); factory.close(); }
    }
}
