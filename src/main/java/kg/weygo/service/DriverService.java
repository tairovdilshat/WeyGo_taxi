package kg.weygo.service;

import java.util.List;
import java.util.Set;
import kg.weygo.entity.*;
import kg.weygo.repository.*;
import kg.weygo.service.RouteService.Point;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static kg.weygo.entity.RideRequest.Status.*;

@Service
@RequiredArgsConstructor
public class DriverService {
    private final UserRepository users;
    private final RideRequestRepository rides;
    private final PricingService pricing;
    private final DriverAvailabilityRepository availability;
    private final DriverProfileRepository profiles;
    private final com.fasterxml.jackson.databind.ObjectMapper mapper;

    public record Account(String name, String car, String plate, long shiftIncome, long totalIncome,
                          long count, List<Ride> history) {}

    @Transactional(readOnly=true)
    public Account account(String login) {
        var user = users.findByLogin(login).orElseThrow();
        var profile = profiles.findByUserId(user.getId()).orElse(null);
        var shift = availability.findById(user.getId()).map(DriverAvailability::getShiftStartedAt).orElse(null);
        var history = rides.findByDriverIdAndStatusOrderByCompletedAtDescIdDesc(user.getId(),COMPLETED)
                .stream().filter(DriverService::completeData).map(Ride::of).toList();
        var current = history.stream().filter(r -> shift!=null && r.completedAt()!=null && !r.completedAt().isBefore(shift)).toList();
        return new Account(user.getFullName(),profile==null ? null :
                String.join(" ",profile.getColor(),profile.getBrand(),profile.getModel()),
                profile==null ? null : profile.getPlate(),current.stream().mapToLong(Ride::net).sum(),
                history.stream().mapToLong(Ride::net).sum(),current.size(),history);
    }

    @Transactional(readOnly=true)
    public List<Point> approach(String login, long id) {
        var r = rides.findById(id).orElseThrow(this::conflict);
        if (r.getDriver()==null || !(login.equals(r.getDriver().getLogin()) ||
                r.getPassenger()!=null && login.equals(r.getPassenger().getLogin()))) throw conflict();
        if (r.getApproachPath()==null) return List.of();
        try { return List.of(mapper.readValue(r.getApproachPath(),Point[].class)); }
        catch (com.fasterxml.jackson.core.JsonProcessingException e) { return List.of(); }
    }

    public record Ride(Long id, RideRequest.Status status, String pickup, String destination,
                       Point from, Point to, String tariff, int meters, int seconds, long price, boolean arrived,
                       java.time.Instant completedAt, Integer rating, Integer approachMeters,
                       Long pickupSeconds, long elapsedSeconds, long approachSeconds, long net, User.Payment payment, java.time.Instant createdAt) {
        static Ride of(RideRequest r) {
            return new Ride(r.getId(), r.getStatus(), r.getPickupAddress(), r.getDestinationAddress(),
                    new Point(r.getPickupLat(), r.getPickupLon()), new Point(r.getDestinationLat(), r.getDestinationLon()),
                    r.getTariff(), r.getDistanceMeters(), r.getDurationSeconds(), r.getPriceSom(), r.getArrivedAt()!=null,
                    r.getCompletedAt(),r.getRating(),r.getApproachMeters(),
                    r.getPickupDueAt()==null ? null : Math.max(0, r.getPickupDueAt().getEpochSecond()-java.time.Instant.now().getEpochSecond()),
                    r.getStartedAt()==null ? 0 : Math.max(0,(r.getCompletedAt()==null ? java.time.Instant.now() : r.getCompletedAt()).getEpochSecond()-r.getStartedAt().getEpochSecond()),
                    r.getAcceptedAt()==null || r.getPickupDueAt()==null ? 0 : r.getPickupDueAt().getEpochSecond()-r.getAcceptedAt().getEpochSecond(),
                    r.getPriceSom() - (r.getCommissionSom()==null ? 0 : r.getCommissionSom()), r.getPayment(), r.getCreatedAt());
        }
    }
    public record Board(boolean available, Ride active, List<Ride> offers, String review) {}

    static boolean completeData(RideRequest r) {
        return r.getPickupLat()!=null && r.getPickupLon()!=null && r.getDestinationLat()!=null
                && r.getDestinationLon()!=null && r.getDistanceMeters()!=null && r.getDurationSeconds()!=null
                && r.getPriceSom()!=null && r.getTariff()!=null && r.getPickupAddress()!=null && r.getDestinationAddress()!=null;
    }

    private RideRequest current(User user) {
        return rides.findFirstByDriverIdAndStatusInOrderByIdDesc(user.getId(), List.of(ASSIGNED, IN_PROGRESS)).orElse(null);
    }

    @Transactional(readOnly=true)
    public Board board(String login, Set<Long> skipped) {
        var driver = users.findByLogin(login).orElseThrow();
        boolean online = pricing.available(login);
        var active = current(driver);
        if (active != null && !completeData(active)) throw conflict();
        List<Ride> offers = !online || active != null ? List.of() :
                rides.findByStatusAndDriverIsNullAndPassengerIsNotNullOrderByIdAsc(WAITING).stream()
                    .filter(DriverService::completeData).filter(r -> !skipped.contains(r.getId()))
                    .map(Ride::of).toList();
        return new Board(online, active == null ? null : Ride.of(active), offers, driver.getReviewStatus());
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT);
    }

    @Transactional
    public Ride advance(String login, long id, String step, int minutes, RouteService.Path approach) {
        // Always lock the driver first, then the order. A concurrent accept must re-check both.
        var driver = users.findLockedByLogin(login).filter(u -> u.getRole()==Role.DRIVER).orElseThrow(this::conflict);
        if (step.equals("accept") && (!driver.canDrive() || !pricing.available(login) || current(driver)!=null)) throw conflict();
        var ride = rides.findLockedById(id).orElseThrow(this::conflict);
        if (!completeData(ride)) throw conflict();
        if (step.equals("accept")) {
            if (ride.getStatus()!=WAITING || ride.getDriver()!=null || ride.getPassenger()==null) throw conflict();
            if (minutes < 1 || minutes > 60) throw conflict();
            ride.setAcceptedAt(java.time.Instant.now());
            long seconds = minutes*60L;
            if (approach!=null) {
                seconds = Math.max(1,approach.travelTimeInSeconds());
                ride.setApproachMeters(approach.distanceMeters());
                try {
                    var json = mapper.writeValueAsString(approach.points());
                    if (json.length()<=1000000) ride.setApproachPath(json);
                } catch (com.fasterxml.jackson.core.JsonProcessingException e) { throw conflict(); }
            }
            ride.setPickupDueAt(ride.getAcceptedAt().plusSeconds(seconds));
            ride.setDriver(driver);
            ride.setStatus(ASSIGNED);
        } else {
            if (ride.getDriver()==null || !driver.getId().equals(ride.getDriver().getId())) throw conflict();
            if (step.equals("arrive") && ride.getStatus()==ASSIGNED && ride.getArrivedAt()==null) {
                ride.setArrivedAt(java.time.Instant.now());
                ride.clearApproach();
            } else if (step.equals("start") && ride.getStatus()==ASSIGNED && ride.getArrivedAt()!=null) {
                ride.setStartedAt(java.time.Instant.now());
                ride.setStatus(IN_PROGRESS);
            }
            else if (step.equals("complete") && ride.getStatus()==IN_PROGRESS) {
                ride.setCompletedAt(java.time.Instant.now());
                ride.setStatus(COMPLETED);
            } else if (step.equals("cancel") && ride.getStatus()==ASSIGNED) {
                ride.clearApproach();
                ride.setStatus(CANCELLED);
            }
            else throw conflict();
        }
        return Ride.of(ride);
    }
}
