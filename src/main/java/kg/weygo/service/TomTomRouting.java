package kg.weygo.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import static kg.weygo.service.RouteService.*;

@Component
public class TomTomRouting {
    private final RestClient client;
    private final String key;

    @Autowired
    public TomTomRouting(@Value("${tomtom.routing.key:${weygo.tomtom.key:}}") String key) {
        this(clientWithTimeouts(), key);
    }

    TomTomRouting(RestClient client, String key) {
        this.client = client;
        this.key = key.strip();
    }

    boolean configured() { return !key.isEmpty(); }

    private static RestClient clientWithTimeouts() {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        return RestClient.builder().baseUrl("https://api.tomtom.com").requestFactory(factory).build();
    }

    public Optional<Path> route(Request request) {
        if (!configured()) return Optional.empty();
        try {
            var json = client.get().uri(builder -> builder
                    .path("/routing/1/calculateRoute/{a},{b}:{c},{d}/json")
                    .queryParam("traffic", true).queryParam("travelMode", "car")
                    .queryParam("routeRepresentation", "polyline").queryParam("key", "{key}")
                    .build(request.from().lat(), request.from().lon(), request.to().lat(), request.to().lon(), key))
                    .retrieve().body(JsonNode.class);
            if (json == null) return Optional.empty();
            var route = json.path("routes").path(0);
            int meters = route.path("summary").path("lengthInMeters").asInt();
            int seconds = route.path("summary").path("travelTimeInSeconds").asInt();
            if (meters <= 0 || seconds <= 0) return Optional.empty();
            var points = new ArrayList<Point>();
            for (var leg : route.path("legs")) {
                for (var point : leg.path("points")) {
                    double lat = point.path("latitude").asDouble(Double.NaN);
                    double lon = point.path("longitude").asDouble(Double.NaN);
                    if (!(Math.abs(lat) <= 90 && Math.abs(lon) <= 180)) return Optional.empty();
                    points.add(new Point(lat, lon));
                }
            }
            int delay = route.path("summary").path("trafficDelayInSeconds").asInt(-1);
            return points.size() < 2 ? Optional.empty() :
                    Optional.of(new Path(points, meters, seconds, delay < 0 ? null : delay));
        } catch (RestClientException | IllegalArgumentException ex) {
            // Ошибки клиента могут содержать URL с ключом. Не отправляем их в браузер и журнал.
            return Optional.empty();
        }
    }
}
