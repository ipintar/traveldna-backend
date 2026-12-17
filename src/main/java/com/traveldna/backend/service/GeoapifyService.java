package com.traveldna.backend.service;

import com.traveldna.backend.configuration.GeoapifyProperties;
import com.traveldna.backend.model.PlaceLocation;
import jakarta.annotation.PreDestroy;
import jakarta.validation.Validator;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class GeoapifyService {
    private final GeoapifyProperties settings;
    private final JsonMapper json;
    private final Validator validator;
    private final HttpClient client;
    private final PlaceSearchLimiter limiter;

    public GeoapifyService(GeoapifyProperties settings, JsonMapper json, Validator validator) {
        this.settings = settings;
        this.json = json;
        this.validator = validator;
        client = HttpClient.newBuilder().connectTimeout(settings.connectTimeout()).followRedirects(HttpClient.Redirect.NEVER).build();
        limiter = new PlaceSearchLimiter(settings, Clock.systemUTC());
    }

    public List<PlaceLocation> search(String query) {
        var text = query.strip();
        if (text.length() < 2 || text.length() > 200) throw failure(HttpStatus.BAD_REQUEST, "Search must contain 2 to 200 characters");
        if (settings.apiKey() == null || settings.apiKey().isBlank()) throw failure(HttpStatus.SERVICE_UNAVAILABLE, "Place search is currently unavailable");
        if (!limiter.acquire()) throw failure(HttpStatus.TOO_MANY_REQUESTS, "Place search limit reached. Please try again later");
        try {
            // Keep the full place-and-city query; nearby prioritization is deferred and disabled by default.
            var uri = URI.create(settings.baseUrl().toString().replaceAll("/$", "") + "/v1/geocode/search?format=json&limit=5&lang=en&text="
                    + encode(text) + "&apiKey=" + encode(settings.apiKey()));
            var request = HttpRequest.newBuilder(uri).timeout(settings.requestTimeout()).header("Accept", "application/json").GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() == 429) throw failure(HttpStatus.TOO_MANY_REQUESTS, "Place search limit reached. Please try again later");
            if (response.statusCode() == 401 || response.statusCode() == 403) throw failure(HttpStatus.SERVICE_UNAVAILABLE, "Place search is currently unavailable");
            if (response.statusCode() != 200 || response.body().length() > 65536) throw failure(HttpStatus.BAD_GATEWAY, "Could not search places. Please try again");
            var results = json.readTree(response.body()).path("results");
            if (!results.isArray()) throw failure(HttpStatus.BAD_GATEWAY, "Could not search places. Please try again");
            var locations = new LinkedHashMap<String, PlaceLocation>();
            for (var item : results) {
                var name = item.path("name").asString("");
                if (name.isBlank()) name = item.path("address_line1").asString("");
                var location = new PlaceLocation(item.path("place_id").asString(""), name,
                        item.path("formatted").asString(""), item.path("lat").decimalValueOpt().orElse(null),
                        item.path("lon").decimalValueOpt().orElse(null));
                if (validator.validate(location).isEmpty()) locations.putIfAbsent(location.placeId(), location);
                if (locations.size() == 5) break;
            }
            return List.copyOf(locations.values());
        } catch (ResponseStatusException status) { throw status;
        } catch (HttpTimeoutException timeout) { throw failure(HttpStatus.GATEWAY_TIMEOUT, "Place search timed out. Please try again");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw failure(HttpStatus.SERVICE_UNAVAILABLE, "Place search was interrupted. Please try again");
        } catch (Exception unavailable) {
            // Provider exceptions can contain the API key in their URI. Never return or log their details.
            throw failure(HttpStatus.BAD_GATEWAY, "Could not search places. Please try again");
        }
    }

    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    private static ResponseStatusException failure(HttpStatus status, String message) { return new ResponseStatusException(status, message); }
    @PreDestroy void close() { client.close(); }
}
