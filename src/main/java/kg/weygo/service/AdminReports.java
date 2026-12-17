package kg.weygo.service;

import jakarta.persistence.EntityManager;
import java.time.*;
import java.util.*;
import kg.weygo.entity.RideRequest.Status;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
@RequiredArgsConstructor
public class AdminReports {
    private final EntityManager db;
    private static final ZoneId CITY = ZoneId.of("Asia/Bishkek");
    public record Entry(Instant created, Instant completed, Status status, Long amount, Long fee,
                        String pickup, String destination, Long driverId, String driver) {}
    public record Day(LocalDate date, long orders, long trips, long revenue, long fee) {}
    public record Route(String name, long count) {}
    public record Income(long id, String name, long trips, long amount, long fee) {}
    public record Report(List<Day> days, long[] hours, List<Route> routes, List<Income> drivers, long cancelled) {}

    @Transactional(readOnly=true)
    public Report report(LocalDate from, LocalDate to) {
        if (to.isBefore(from) || to.isAfter(from.plusDays(365))) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var start = from.atStartOfDay(CITY).toInstant();
        var end = to.plusDays(1).atStartOfDay(CITY).toInstant();
        var days = new TreeMap<LocalDate,Day>();
        from.datesUntil(to.plusDays(1)).forEach(d -> days.put(d,new Day(d,0,0,0,0)));
        long[] hours = new long[24];
        var routes = new HashMap<String,Long>();
        var drivers = new HashMap<Long,Income>();
        long cancelled = 0;
        var records = db.createQuery("""
                select r.createdAt, r.completedAt, r.status, r.priceSom, r.commissionSom,
                       r.pickupAddress, r.destinationAddress, d.id, d.fullName
                from RideRequest r left join r.driver d
                where (r.createdAt>=:start and r.createdAt<:end) or (r.completedAt>=:start and r.completedAt<:end)
                """,Entry.class).setParameter("start",start).setParameter("end",end).getResultList();
        for (Entry r : records) {
            if (r.created()!=null) {
                var time = r.created().atZone(CITY);
                if (days.containsKey(time.toLocalDate())) {
                    hours[time.getHour()]++;
                    days.computeIfPresent(time.toLocalDate(),(d,v)->new Day(d,v.orders()+1,v.trips(),v.revenue(),v.fee()));
                    if (r.status()==Status.CANCELLED) cancelled++;
                }
            }
            if (r.status()!=Status.COMPLETED || r.completed()==null) continue;
            var date = r.completed().atZone(CITY).toLocalDate();
            if (!days.containsKey(date)) continue;
            long sum = r.amount()==null ? 0 : r.amount(), fee = r.fee()==null ? 0 : r.fee();
            days.computeIfPresent(date,(d,v)->new Day(d,v.orders(),v.trips()+1,v.revenue()+sum,v.fee()+fee));
            if (r.pickup()!=null && r.destination()!=null) routes.merge(r.pickup()+" → "+r.destination(),1L,Long::sum);
            if (r.driverId()!=null) drivers.merge(r.driverId(),new Income(r.driverId(),r.driver(),1,sum,fee),
                    (a,b)->new Income(a.id(),a.name(),a.trips()+1,a.amount()+sum,a.fee()+fee));
        }
        return new Report(List.copyOf(days.values()),hours,routes.entrySet().stream()
                .sorted(Map.Entry.<String,Long>comparingByValue().reversed()).limit(5)
                .map(e->new Route(e.getKey(),e.getValue())).toList(),
                drivers.values().stream().sorted(Comparator.comparingLong(Income::amount).reversed()).toList(),cancelled);
    }
}
