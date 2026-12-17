package kg.weygo.service;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import kg.weygo.entity.RideRequest;
import kg.weygo.entity.Role;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AdminOverview {
    private static final int PAGE_SIZE = 8;
    private final EntityManager db;
    private final PricingService pricing;
    private final TomTomRouting tomTom;
    private volatile Calculation lastCalculation;

    public enum View { ACTIVE, RECENT, DRIVERS, CLIENTS, FREE }
    public record Calculation(Instant at, String source, BigDecimal timeFactor, BigDecimal surge,
                              int trafficLevel, int seconds, java.util.Map<RouteService.Tariff,Long> fares,
                              String pricingRevision) {}
    public record Trip(Long id, RideRequest.Status status, Instant createdAt, Instant arrivedAt,
                       String pickup, String destination, String tariff, Long price, String driver, String passenger, Long driverId, Long passengerId,
                       Integer meters, Integer seconds, Integer rating, Instant completedAt, Long fee) {}
    public record Person(Long id, String name, String brand, String model, String plate, Boolean online, String color, Boolean blocked, String review) {}
    public record Snapshot(PricingService.State settings, long clients, long drivers, String automaticSource,
                           Calculation lastCalculation, boolean lastOutdated, View view, int page, List<?> rows, boolean more) {}

    // Only the source and coefficients of the last passenger quote on this instance.
    public void recordCalculation(RouteService.Estimate quote) {
        lastCalculation = new Calculation(Instant.now(), quote.source(), quote.timeFactor(), quote.surge(),
                quote.trafficLevel(),quote.route().travelTimeInSeconds(),quote.fares(),quote.pricingRevision());
    }

    @Transactional(readOnly = true)
    public Snapshot load(View view, int page, String term, String filterBy, Long person) {
        var state = pricing.current();
        var routing = tomTom.configured() ? "TOMTOM" : "OSRM";
        List<?> rows = switch (view) {
            case ACTIVE, RECENT -> trips(view, page, term, filterBy, person);
            case CLIENTS, DRIVERS, FREE -> people(view, page, term, filterBy, person);
        };
        boolean more = rows.size() > PAGE_SIZE;
        var last=lastCalculation;
        boolean outdated=last!=null && !last.pricingRevision().equals(PricingService.revision(state,pricing.rates()));
        return new Snapshot(state, count(Role.CLIENT), count(Role.DRIVER), routing, last, outdated,
                view, page, more ? rows.subList(0, PAGE_SIZE) : rows, more);
    }

    private long count(Role role) {
        return db.createQuery("select count(u) from User u where u.role = :role", Long.class)
                .setParameter("role", role).getSingleResult();
    }

    private List<Trip> trips(View view, int page, String term, String filterBy, Long person) {
        String filter = view == View.ACTIVE ? "where r.status in :active " : "where 1=1 ";
        if (person!=null) filter += "and (d.id=:person or c.id=:person) ";
        if (!filterBy.isBlank()) filter += "and r.status=:status ";
        if (!term.isBlank()) filter += """
                and (str(r.id) like :term or lower(r.pickupAddress) like :term or lower(r.destinationAddress) like :term
                     or lower(d.fullName) like :term or lower(c.fullName) like :term)
                """;
        var query = db.createQuery("""
                select r.id, r.status, r.createdAt, r.arrivedAt, r.pickupAddress, r.destinationAddress,
                       r.tariff, r.priceSom, d.fullName, c.fullName, d.id, c.id, r.distanceMeters, r.durationSeconds,
                       r.rating, r.completedAt, r.commissionSom
                from RideRequest r left join r.driver d left join r.passenger c
                """ + filter + "order by r.id desc", Trip.class);
        if (person!=null) query.setParameter("person",person);
        if (!filterBy.isBlank()) query.setParameter("status",RideRequest.Status.valueOf(filterBy));
        if (!term.isBlank()) query.setParameter("term","%"+term.toLowerCase()+"%");
        if (view == View.ACTIVE) query.setParameter("active", PricingService.ACTIVE);
        return query.setFirstResult(page * PAGE_SIZE).setMaxResults(PAGE_SIZE + 1).getResultList();
    }

    private List<Person> people(View view, int page, String term, String filterBy, Long person) {
        String filter = view == View.FREE ? """
                and a.available = true and not exists (
                    select r.id from RideRequest r where r.driver = u and r.status in :active
                )
                """ : "";
        if (!term.isBlank()) filter += """
                and (str(u.id) like :term or lower(u.fullName) like :term or lower(p.plate) like :term
                     or lower(p.model) like :term or lower(p.brand) like :term)
                """;
        filter += switch (filterBy) {
            case "PENDING" -> " and u.reviewStatus='PENDING' ";
            case "BLOCKED" -> " and u.blocked=true ";
            case "ONLINE" -> " and a.available=true ";
            case "VEHICLES" -> " and p.id is not null ";
            default -> "";
        };
        var query = db.createQuery("""
                select u.id, u.fullName, p.brand, p.model, p.plate, a.available, p.color, u.blocked, u.reviewStatus
                from User u left join DriverProfile p on p.user = u
                left join DriverAvailability a on a.driver = u
                where u.role = :role
                """ + filter + " order by u.id desc", Person.class)
                .setParameter("role", view == View.CLIENTS ? Role.CLIENT : Role.DRIVER);
        if (!term.isBlank()) query.setParameter("term","%"+term.toLowerCase()+"%");
        if (view == View.FREE) query.setParameter("active", PricingService.ACTIVE);
        return query.setFirstResult(page * PAGE_SIZE).setMaxResults(PAGE_SIZE + 1).getResultList();
    }
}
