package kg.weygo.service;

import jakarta.persistence.EntityManager;
import java.time.*;
import java.util.*;
import kg.weygo.entity.*;
import kg.weygo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import static kg.weygo.entity.RideRequest.Status.*;

@Service
@RequiredArgsConstructor
@Transactional
public class AdminOperations {
    private final EntityManager db;
    private final UserRepository users;
    private final DriverProfileRepository profiles;
    private final RideRequestRepository rides;
    private final DriverAvailabilityRepository availability;
    private final PricingSettingsRepository settings;
    private final PricingService pricing;

    public void log(String actor, String text) { db.persist(new AdminEvent(actor,text)); }
    public List<AdminEvent> events() {
        return db.createQuery("from AdminEvent order by id desc",AdminEvent.class).setMaxResults(50).getResultList();
    }

    public record Config(PricingService.Rates rates, int commission, long pending) {}
    public Config config() {
        return new Config(pricing.rates(), pricing.commission(), db.createQuery(
                "select count(u) from User u where u.reviewStatus='PENDING'", Long.class).getSingleResult());
    }

    public Config setRates(String actor, PricingService.Rates rates) {
        var row = settings.findLockedById(1).orElseThrow();
        row.setBaseSom(rates.base());
        row.setPerKm(rates.km());
        row.setPerMinute(rates.minute());
        row.setEconomyFactor(rates.economy());
        row.setComfortFactor(rates.comfort());
        row.setBusinessFactor(rates.business());
        log(actor,"Тарифы · " + rates.base()+" сом + "+rates.km()+" за км + "+rates.minute()+" за минуту");
        return config();
    }

    public Config commission(String actor, int percent) {
        settings.findLockedById(1).orElseThrow().setCommissionPercent(percent);
        log(actor,"Комиссия · "+percent+"%");
        return config();
    }

    public record Details(long completed, Double rating, String document, String issuedBy, LocalDate issuedOn) {}
    public Details details(long id) {
        var user = users.findById(id).orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        if (user.getRole()==Role.ADMIN) throw new ResponseStatusException(NOT_FOUND);
        var p = profiles.findByUserId(id).orElse(null);
        var count = db.createQuery("""
            select count(r) from RideRequest r where (r.passenger.id=:id or r.driver.id=:id) and r.status=:done
            """,Long.class).setParameter("id",id).setParameter("done",COMPLETED).getSingleResult();
        Double rating = db.createQuery("select avg(r.rating) from RideRequest r where r.driver.id=:id and r.status=:done",Double.class)
                .setParameter("id",id).setParameter("done",COMPLETED).getSingleResult();
        if (p==null) return new Details(count,rating,null,null,null);
        var doc = p.getPassportNumber();
        return new Details(count,rating,"••••"+doc.substring(Math.max(0,doc.length()-4)),p.getIssuedBy(),p.getIssuedOn());
    }

    public String photo(long id, String type) {
        var profile = profiles.findByUserId(id).orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        return switch(type) {
            case "car" -> profile.getCarPhoto();
            case "driver" -> profile.getDriverPhoto();
            case "document" -> profile.getDocumentPhoto();
            default -> throw new ResponseStatusException(NOT_FOUND);
        };
    }

    public void decide(String actor, long id, String action) {
        var u = users.findLockedById(id).orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        if (u.getRole()==Role.ADMIN) throw new ResponseStatusException(FORBIDDEN);
        if (action.equals("block") || action.equals("reject")) {
            if (rides.findFirstByDriverIdAndStatusInOrderByIdDesc(id,PricingService.ACTIVE).isPresent()
                || rides.findFirstByPassengerIdAndStatusInOrderByIdDesc(id,PricingService.ACTIVE).isPresent())
                throw new ResponseStatusException(CONFLICT);
            availability.findById(id).ifPresent(a -> a.setAvailable(false));
        }
        String event = switch(action) {
            case "block" -> { u.setBlocked(true); yield "Блокировка"; }
            case "unblock" -> { u.setBlocked(false); yield "Снята блокировка"; }
            case "approve","reject" -> {
                if (u.getRole()!=Role.DRIVER || profiles.findByUserId(id).isEmpty()) throw new ResponseStatusException(CONFLICT);
                u.setReviewStatus(action.equals("approve") ? "APPROVED" : "REJECTED");
                yield action.equals("approve") ? "Водитель одобрен" : "Заявка водителя отклонена";
            }
            default -> throw new ResponseStatusException(BAD_REQUEST);
        };
        log(actor,event+" · №"+id);
    }

    public void cancel(String actor, long id) {
        var ride = rides.findLockedById(id).orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        if (ride.getStatus()!=WAITING && ride.getStatus()!=ASSIGNED) throw new ResponseStatusException(CONFLICT);
        ride.setStatus(CANCELLED);
        ride.clearApproach();
        log(actor,"Отмена заказа №"+id);
    }
}
