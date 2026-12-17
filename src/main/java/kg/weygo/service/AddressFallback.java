package kg.weygo.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class AddressFallback {
    public record Lookup(@Size(min=2, max=160) String query, @Valid RouteService.Point point) {}
    private record Cached(JsonNode data, Instant expires) {}
    private final LinkedHashMap<Lookup, Cached> cache = new LinkedHashMap<>();
    private final RestClient client;
    private long lastStart;

    public AddressFallback(@Value("${weygo.nominatim.url:https://nominatim.openstreetmap.org}") String baseUrl) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(1500));
        factory.setReadTimeout(Duration.ofSeconds(3));
        client = baseUrl.isBlank() ? null : RestClient.builder().baseUrl(baseUrl)
                .defaultHeader("User-Agent", "WeyGo/0.3 (Bishkek student taxi project)")
                .requestFactory(factory).build();
    }

    // Only explicit searches and individual reverse lookups. Never used for autocomplete.
    public synchronized JsonNode find(Lookup input) {
        var empty = JsonNodeFactory.instance.arrayNode();
        if (client == null || (input.query() == null) == (input.point() == null)
                || input.query() != null && input.query().isBlank()) return empty;
        Cached hit = cache.get(input);
        if (hit != null && hit.expires().isAfter(Instant.now())) return hit.data();
        if (lastStart != 0 && System.nanoTime() - lastStart < 1_100_000_000L) return empty;
        lastStart = System.nanoTime();
        try {
            JsonNode result = client.get().uri(builder -> {
                var uri = builder.path(input.point() == null ? "/search" : "/reverse")
                        .queryParam("format","jsonv2").queryParam("addressdetails",1)
                        .queryParam("accept-language","ru,ky");
                if (input.point() != null) {
                    return uri.queryParam("lat", input.point().lat()).queryParam("lon", input.point().lon())
                            .queryParam("zoom",18).build();
                }
                return uri.queryParam("q","{query}").queryParam("countrycodes","kg")
                        .queryParam("viewbox","74.30,43.05,74.85,42.65").queryParam("limit",5)
                        .build(input.query().strip());
            }).retrieve().body(JsonNode.class);
            if (result == null || result.has("error")) return empty;
            if (cache.size() >= 128) cache.remove(cache.keySet().iterator().next());
            cache.put(input, new Cached(result, Instant.now().plusSeconds(1800)));
            return result;
        } catch (RestClientException | IllegalArgumentException ex) {
            return empty;
        }
    }
}
