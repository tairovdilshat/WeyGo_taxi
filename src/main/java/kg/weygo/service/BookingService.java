package kg.weygo.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import kg.weygo.entity.RideRequest;
import kg.weygo.entity.Role;
import kg.weygo.entity.User.Payment;
import kg.weygo.repository.RideRequestRepository;
import kg.weygo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import static kg.weygo.service.RouteService.*;

@Service
@RequiredArgsConstructor
public class BookingService {
    private final UserRepository users;
    private final RideRequestRepository rides;
    private final RideQuotes quotes;
    private final PricingService pricing;
    private final kg.weygo.repository.DriverProfileRepository profiles;
    private static final java.util.List<RideRequest.Status> OPEN = java.util.List.of(
            RideRequest.Status.WAITING, RideRequest.Status.ASSIGNED, RideRequest.Status.IN_PROGRESS);

    public record Car(String name, String brand, String model, String color, String plate) {}
    public record State(DriverService.Ride ride, Car driver) {}

    private State view(RideRequest r) {

        var d = r.getDriver();
        Car car = d == null ? null : profiles.findByUserId(d.getId())
                .map(p -> new Car(d.getFullName(),p.getBrand(),p.getModel(),p.getColor(),p.getPlate()))
                .orElseGet(() -> new Car(d.getFullName(),null,null,null,null));
        return new State(DriverService.Ride.of(r), car);
    }

    @Transactional
    public State rate(String login, long id, int stars) {
        var r = owned(login,rides.findLockedById(id));
        if (stars<1 || stars>5) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (r.getStatus()!=RideRequest.Status.COMPLETED) throw new ResponseStatusException(HttpStatus.CONFLICT);
        r.setRating(stars);
        return view(r);
    }

    public record Place(double lat, double lon, String label) {}

    @Transactional(readOnly=true)
    public java.util.List<Place> recent(String login) {
        var list = new java.util.LinkedHashMap<String,Place>();
        for (var ride : rides.findTop10ByPassengerIdAndStatusOrderByIdDesc(
                users.findByLogin(login).orElseThrow().getId(),RideRequest.Status.COMPLETED)) {
            if (ride.getDestinationAddress()!=null && ride.getDestinationLat()!=null && ride.getDestinationLon()!=null)
                list.putIfAbsent(ride.getDestinationAddress(),new Place(ride.getDestinationLat(),ride.getDestinationLon(),ride.getDestinationAddress()));
            if (ride.getPickupAddress()!=null && ride.getPickupLat()!=null && ride.getPickupLon()!=null)
                list.putIfAbsent(ride.getPickupAddress(),new Place(ride.getPickupLat(),ride.getPickupLon(),ride.getPickupAddress()));
        }
        return list.values().stream().limit(5).toList();
    }

    @Transactional(readOnly=true)
    public java.util.Optional<State> current(String login) {
        return rides.findFirstByPassengerIdAndStatusInOrderByIdDesc(users.findByLogin(login).orElseThrow().getId(),OPEN)
                .map(this::view);
    }

    @Transactional(readOnly=true)
    public State status(String login, long id) {
        return view(owned(login,rides.findById(id)));
    }

    private RideRequest owned(String login, java.util.Optional<RideRequest> ride) {
        return ride.filter(r -> r.getPassenger()!=null && login.equals(r.getPassenger().getLogin()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @Transactional
    public State cancel(String login, long id) {
        var ride = owned(login,rides.findLockedById(id));
        if (ride.getStatus()!=RideRequest.Status.WAITING && ride.getStatus()!=RideRequest.Status.ASSIGNED)
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        ride.clearApproach();
        ride.setStatus(RideRequest.Status.CANCELLED);
        return view(ride);
    }


    public record Order(@NotBlank @Size(max=36) String quoteId,
                        @NotNull @Valid Point from, @NotNull @Valid Point to,
                        @NotBlank @Size(max=300) String pickupAddress,
                        @NotBlank @Size(max=300) String destinationAddress,
                        @Positive int distanceMeters, @Positive int durationSeconds,
                        @Positive long priceSom, @NotNull Tariff tariff, Payment payment) {}
    public record Receipt(Long id, RideRequest.Status status, long priceSom, String tariff) {}

    @Transactional
    public Receipt book(String login, Order order) {
        // Serialise simultaneous submissions by this passenger, including retries after a lost response.
        var passenger = users.findLockedByLogin(login).filter(u -> u.getRole() == Role.CLIENT && !Boolean.TRUE.equals(u.getBlocked()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        var existing = rides.findByPassengerIdAndQuoteId(passenger.getId(), order.quoteId());
        if (existing.isPresent()) return receipt(existing.get());

        if (rides.findFirstByPassengerIdAndStatusInOrderByIdDesc(passenger.getId(),OPEN).isPresent())
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        var quote = quotes.get(order.quoteId());
        if (quote == null || !quote.login().equals(login) || !quote.expires().isAfter(Instant.now())
                || !quote.pricingRevision().equals(pricing.revision())
                || !quote.from().equals(order.from()) || !quote.to().equals(order.to())
                || quote.meters() != order.distanceMeters() || quote.seconds() != order.durationSeconds()
                || quote.fares().get(order.tariff()) != order.priceSom()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        RideRequest ride = new RideRequest();
        ride.setPassenger(passenger);
        var payment = order.payment() == null ? passenger.getPreferredPayment() : order.payment();
        ride.setPayment(payment == null ? Payment.CASH : payment);
        ride.setQuoteId(order.quoteId());
        ride.setPickupLat(quote.from().lat());
        ride.setPickupLon(quote.from().lon());
        ride.setDestinationLat(quote.to().lat());
        ride.setDestinationLon(quote.to().lon());
        ride.setPickupAddress(order.pickupAddress().strip());
        ride.setDestinationAddress(order.destinationAddress().strip());
        ride.setDistanceMeters(quote.meters());
        ride.setDurationSeconds(quote.seconds());
        ride.setPriceSom(quote.fares().get(order.tariff()));
        ride.setCommissionSom(pricing.fee(ride.getPriceSom()));
        ride.setTariff(order.tariff().name());
        ride.setCreatedAt(Instant.now());
        return receipt(rides.saveAndFlush(ride));
    }

    private Receipt receipt(RideRequest ride) {
        return new Receipt(ride.getId(), ride.getStatus(), ride.getPriceSom(), ride.getTariff());
    }
}
