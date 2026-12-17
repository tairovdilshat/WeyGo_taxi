package kg.weygo.service;

import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import kg.weygo.entity.RideRequest.Status;
import kg.weygo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class FleetMap {
    private final EntityManager db;
    private final UserRepository users;
    private final DriverAvailabilityRepository availability;
    private final Map<Long,Fix> latest = new ConcurrentHashMap<>();
    public record Fix(RouteService.Point point, Instant at, boolean manual) {}
    public record Driver(Long id, String name, String plate, Instant shift) {}
    public record Order(Long id, Status status, Long driverId, String pickup, String destination,
                        Double lat, Double lon, Double endLat, Double endLon) {}
    public record Snapshot(List<Driver> drivers, Map<Long,Fix> positions, List<Order> rides) {}

    @Transactional(readOnly=true)
    public void update(String login, RouteService.Point point, boolean manual) {
        var driver=users.findByLogin(login).orElseThrow();
        if (point==null) { latest.remove(driver.getId()); return; }
        if (!driver.canDrive() || !availability.findById(driver.getId()).map(a->a.isAvailable()).orElse(false))
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        latest.put(driver.getId(),new Fix(point,Instant.now(),manual));
    }

    @Transactional(readOnly=true)
    public Snapshot snapshot() {
        var drivers = db.createQuery("""
                select u.id, u.fullName, p.plate, a.shiftStartedAt
                from DriverAvailability a join a.driver u left join DriverProfile p on p.user=u
                where a.available=true and u.role=kg.weygo.entity.Role.DRIVER
                """,Driver.class).getResultList();
        var orders = db.createQuery("""
                select r.id,r.status,r.driver.id,r.pickupAddress,r.destinationAddress,
                       r.pickupLat,r.pickupLon,r.destinationLat,r.destinationLon
                from RideRequest r where r.status in :states order by r.id desc
                """,Order.class).setParameter("states",PricingService.ACTIVE).getResultList();
        var cutoff = Instant.now().minusSeconds(45);
        latest.values().removeIf(f->f.at().isBefore(cutoff));
        var points = new HashMap<Long,Fix>();
        for (var d:drivers) {
            var fix=latest.get(d.id());
            if (fix!=null && (d.shift()==null || !fix.at().isBefore(d.shift()))) points.put(d.id(),fix);
        }
        return new Snapshot(drivers,points,orders);
    }
}
