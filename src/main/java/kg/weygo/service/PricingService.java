package kg.weygo.service;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import kg.weygo.entity.*;
import kg.weygo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static kg.weygo.entity.RideRequest.Status.*;

@Service
@RequiredArgsConstructor
public class PricingService implements ApplicationRunner {
    static final List<RideRequest.Status> ACTIVE = List.of(WAITING, ASSIGNED, IN_PROGRESS);
    private final PricingSettingsRepository settings;
    private final RideRequestRepository rides;
    private final DriverAvailabilityRepository availability;
    private final UserRepository users;

    public record Update(@NotNull Boolean manual, @NotNull @Min(1) @Max(10) Integer trafficLevel,
                         @NotNull @DecimalMin("1") @DecimalMax("3") @Digits(integer=1, fraction=2)
                         BigDecimal priceMultiplier,
                         @DecimalMin("1") @DecimalMax("1.90") @Digits(integer=1, fraction=2)
                         BigDecimal timeFactor) {}
    public record State(boolean manual, int trafficLevel, BigDecimal timeFactor, BigDecimal priceMultiplier,
                        long activeOrders, long freeDrivers, BigDecimal demandFactor, BigDecimal surge) {}

    public record Rates(@NotNull @DecimalMin("0") @DecimalMax("10000") @Digits(integer=5,fraction=2) BigDecimal base,
                        @NotNull @DecimalMin("0.01") @DecimalMax("1000") @Digits(integer=4,fraction=2) BigDecimal km,
                        @NotNull @DecimalMin("0") @DecimalMax("1000") @Digits(integer=4,fraction=2) BigDecimal minute,
                        @NotNull @DecimalMin("0.1") @DecimalMax("10") @Digits(integer=2,fraction=2) BigDecimal economy,
                        @NotNull @DecimalMin("0.1") @DecimalMax("10") @Digits(integer=2,fraction=2) BigDecimal comfort,
                        @NotNull @DecimalMin("0.1") @DecimalMax("10") @Digits(integer=2,fraction=2) BigDecimal business) {
        public static Rates defaults() {
            return new Rates(new BigDecimal("60"),new BigDecimal("14"),new BigDecimal("2"),
                    BigDecimal.ONE,new BigDecimal("1.30"),new BigDecimal("1.70"));
        }
        BigDecimal factor(RouteService.Tariff tariff) {
            return switch (tariff) {
                case ECONOMY -> economy;
                case COMFORT -> comfort;
                case BUSINESS -> business;
            };
        }
    }

    public Rates rates() {
        var row = settings.findById(1).orElseThrow();
        return row.getBaseSom()==null ? Rates.defaults() : new Rates(row.getBaseSom(),row.getPerKm(),
                row.getPerMinute(),row.getEconomyFactor(),row.getComfortFactor(),row.getBusinessFactor());
    }

    // Identical settings have the same revision across sessions and restarts.
    static String revision(State state, Rates rates) {
        String value=state.manual()+"|"+state.trafficLevel()+"|"+state.timeFactor()+"|"+state.surge()+"|"+rates;
        return java.util.UUID.nameUUIDFromBytes(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
    }

    @Transactional(readOnly=true)
    public String revision() {
        return revision(current(),rates());
    }

    public int commission() {
        var value = settings.findById(1).orElseThrow().getCommissionPercent();
        return value == null ? 0 : value;
    }

    public long fee(long amount) {
        return BigDecimal.valueOf(amount).multiply(BigDecimal.valueOf(commission(),2))
                .setScale(0,RoundingMode.HALF_UP).longValueExact();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!settings.existsById(1)) settings.save(new PricingSettings());
    }

    @Transactional
    public State update(Update update) {
        PricingSettings row = settings.findLockedById(1).orElseGet(PricingSettings::new);
        row.setManual(update.manual());
        row.setTrafficLevel(update.trafficLevel());
        row.setTimeFactor(update.timeFactor() != null ? update.timeFactor()
                : BigDecimal.ONE.add(BigDecimal.valueOf(update.trafficLevel() - 1L, 1)));
        row.setPriceMultiplier(update.priceMultiplier());
        settings.save(row);
        return snapshot(row);
    }

    @Transactional(readOnly = true)
    public State current() {
        return snapshot(settings.findById(1).orElseGet(PricingSettings::new));
    }

    private State snapshot(PricingSettings row) {
        long active = rides.countByStatusIn(ACTIVE);
        long free = availability.countFree(ACTIVE);
        BigDecimal demand = demandFactor(active, free);
        BigDecimal manual = row.isManual() ? row.getPriceMultiplier() : BigDecimal.ONE;
        BigDecimal surge = demand.multiply(manual).min(BigDecimal.valueOf(3)).setScale(2, RoundingMode.HALF_UP);
        return new State(row.isManual(), row.getTrafficLevel(), row.getTimeFactor(), row.getPriceMultiplier(),
                active, free, demand, surge);
    }

    static BigDecimal demandFactor(long active, long free) {
        double ratio = (double) active / Math.max(1L, free);
        double factor = free == 0 && active > 0 ? 2.5 : 1 + 0.25 * Math.max(0, ratio - 1);
        return BigDecimal.valueOf(Math.min(2.5, factor)).setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public boolean available(String login) {
        var user = users.findByLogin(login).orElseThrow();
        return availability.findById(user.getId()).map(DriverAvailability::isAvailable).orElse(false);
    }

    @Transactional
    public boolean changeAvailability(String login, boolean value) {
        var user = users.findLockedByLogin(login).orElseThrow();
        if (value && !user.canDrive()) throw new org.springframework.web.server.ResponseStatusException(
                org.springframework.http.HttpStatus.CONFLICT);
        var row = availability.findById(user.getId()).orElseGet(() -> new DriverAvailability(user));
        row.setAvailable(value);
        availability.save(row);
        return value;
    }
}
