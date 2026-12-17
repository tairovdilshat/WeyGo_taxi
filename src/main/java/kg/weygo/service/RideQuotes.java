package kg.weygo.service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.web.context.annotation.SessionScope;
import static kg.weygo.service.RouteService.*;

@Component
@SessionScope
public class RideQuotes {
    // Keep only the figures and endpoints, not the route geometry, for up to eight tabs.
    public record Quote(String login, Point from, Point to, int meters, int seconds,
                        Map<Tariff, Long> fares, Instant expires, String pricingRevision) {}
    private final LinkedHashMap<String, Quote> entries = new LinkedHashMap<>();

    public synchronized String remember(String login, Request request, Estimate estimate) {
        String id = UUID.randomUUID().toString();
        if (entries.size() >= 8) entries.remove(entries.keySet().iterator().next());
        entries.put(id, new Quote(login, request.from(), request.to(), estimate.route().distanceMeters(),
                estimate.route().travelTimeInSeconds(), Map.copyOf(estimate.fares()), Instant.now().plusSeconds(600), estimate.pricingRevision()));
        return id;
    }

    public synchronized Quote get(String id) {
        return entries.get(id);
    }
}
