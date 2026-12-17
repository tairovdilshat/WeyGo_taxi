package kg.weygo.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.EnumMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RouteService {
    public record Point(@NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
                        @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon) {}
    public enum Tariff { ECONOMY, COMFORT, BUSINESS }
    public record Request(@Valid @NotNull Point from, @Valid @NotNull Point to, Tariff tariff, boolean allowOsrm) {
        public Request(Point from, Point to) { this(from, to, Tariff.ECONOMY, false); }
        public Request { if (tariff == null) tariff = Tariff.ECONOMY; }
    }
    public record Path(List<Point> points, int distanceMeters, int travelTimeInSeconds, Integer trafficDelayInSeconds) {
        public Path(List<Point> points, int meters, int seconds) { this(points, meters, seconds, null); }
    }
    public record Estimate(Path route, String source, long priceSom, BigDecimal timeFactor,
                           BigDecimal surge, int trafficLevel, Tariff tariff, Map<Tariff, Long> fares, String pricingRevision) {}

    private final PricingService pricing;
    private final TomTomRouting tomTom;
    private final OsrmRouting osrm;

    public Estimate estimate(Request request) {
        double direct = distance(request.from(), request.to());
        if (!Double.isFinite(direct) || direct < 5) {
            throw new IllegalArgumentException("Выберите разные точки маршрута");
        }
        var state = pricing.current();
        var live = state.manual() ? null : tomTom.route(request).orElse(null);
        Path path = live;
        if (path == null && !state.manual() && request.allowOsrm()) {
            path = osrm.route(request).orElse(null);
        }
        String source = state.manual() ? "DEMO" : live != null ? "TOMTOM" : path != null ? "OSRM" : "FALLBACK";
        // OSRM supplies driving time without live congestion. TomTom already includes traffic.
        var timeFactor = live == null ? state.timeFactor() : BigDecimal.ONE;
        if (path != null && live == null) {
            int adjusted = timeFactor.multiply(BigDecimal.valueOf(path.travelTimeInSeconds()))
                    .setScale(0, RoundingMode.CEILING).intValueExact();
            path = new Path(path.points(), path.distanceMeters(), adjusted);
        }
        if (path == null) {
            int meters = (int) Math.round(direct * 1.25);
            int seconds = (int) Math.ceil(meters * 3.6 / 30 * timeFactor.doubleValue());
            path = new Path(List.of(request.from(), request.to()), meters, seconds);
        }
        // Учебный тариф в сомах. Округляем только итоговую стоимость.
        var rates = pricing.rates();
        var base = rates.base()
                .add(BigDecimal.valueOf(path.distanceMeters(), 3).multiply(rates.km()))
                .add(BigDecimal.valueOf(path.travelTimeInSeconds()).multiply(rates.minute()).divide(BigDecimal.valueOf(60), 8, RoundingMode.HALF_UP));
        var fares = new EnumMap<Tariff, Long>(Tariff.class);
        for (var tariff : Tariff.values()) {
            long price = base.multiply(state.surge()).multiply(rates.factor(tariff))
                    .setScale(0, RoundingMode.HALF_UP).longValueExact();
            fares.put(tariff, price);
        }
        return new Estimate(path, source, fares.get(request.tariff()), timeFactor, state.surge(),
                state.trafficLevel(), request.tariff(), fares, PricingService.revision(state,rates));
    }

    static double distance(Point a, Point b) {
        double lat = Math.toRadians(b.lat() - a.lat());
        double lon = Math.toRadians(b.lon() - a.lon());
        double h = Math.pow(Math.sin(lat / 2), 2) + Math.cos(Math.toRadians(a.lat()))
                * Math.cos(Math.toRadians(b.lat())) * Math.pow(Math.sin(lon / 2), 2);
        return 12_742_000 * Math.asin(Math.sqrt(Math.min(1, h)));
    }
}
