package kg.weygo.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Optional;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import static kg.weygo.service.RouteService.*;

/** Public OSRM demo server for occasional coursework requests, without live traffic. */
@Component
public class OsrmRouting {
    private final RestClient client;
    private long lastStart;

    public OsrmRouting() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        client = RestClient.builder().baseUrl("https://router.project-osrm.org")
                .defaultHeader("User-Agent", "WeyGo/0.3 (student routing demo)")
                .requestFactory(factory).build();
    }

    OsrmRouting(RestClient client) { this.client = client; }

    private synchronized boolean acquireSlot() {
        long now = System.nanoTime();
        if (lastStart != 0 && now - lastStart < 1_000_000_000L) return false;
        lastStart = now;
        return true;
    }

    public Optional<Path> route(Request request) {
        if (!acquireSlot()) return Optional.empty();
        try {
            var json = client.get().uri("/route/v1/driving/{x1},{y1};{x2},{y2}"
                    + "?overview=full&geometries=geojson&steps=false&generate_hints=false",
                    request.from().lon(), request.from().lat(), request.to().lon(), request.to().lat())
                    .retrieve().body(JsonNode.class);
            if (json == null || !"Ok".equals(json.path("code").asText())) return Optional.empty();
            var route = json.path("routes").path(0);
            var geometry = route.path("geometry");
            long meters = Math.round(route.path("distance").asDouble());
            long seconds = Math.round(route.path("duration").asDouble());
            if (meters < 1 || seconds < 1 || meters > Integer.MAX_VALUE || seconds > Integer.MAX_VALUE
                    || !"LineString".equals(geometry.path("type").asText())) return Optional.empty();
            var points = new ArrayList<Point>();
            for (var pair : geometry.path("coordinates")) {
                double lon = pair.path(0).asDouble(Double.NaN);
                double lat = pair.path(1).asDouble(Double.NaN);
                if (!(Math.abs(lon) <= 180 && Math.abs(lat) <= 90)) return Optional.empty();
                points.add(new Point(lat, lon));
            }
            return points.size() < 2 ? Optional.empty() : Optional.of(new Path(points, (int) meters, (int) seconds));
        } catch (RestClientException | IllegalArgumentException ex) {
            return Optional.empty();
        }
    }
}
