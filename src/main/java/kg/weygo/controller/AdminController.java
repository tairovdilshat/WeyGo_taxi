package kg.weygo.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import kg.weygo.entity.AdminEvent;
import kg.weygo.service.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AdminController {
    private final AdminOperations operations;
    private final AdminReports reports;
    private final FleetMap fleet;
    private final RouteService routing;
    private final kg.weygo.repository.RideRequestRepository rides;

    @GetMapping("/admin/orders/{id}/path")
    public List<RouteService.Point> path(@PathVariable long id) {
        var r=rides.findById(id).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(HttpStatus.NOT_FOUND));
        if (r.getPickupLat()==null || r.getPickupLon()==null || r.getDestinationLat()==null || r.getDestinationLon()==null) return List.of();
        var result=routing.estimate(new RouteService.Request(new RouteService.Point(r.getPickupLat(),r.getPickupLon()),
                new RouteService.Point(r.getDestinationLat(),r.getDestinationLon()),RouteService.Tariff.ECONOMY,true));
        return result.source().equals("DEMO") || result.source().equals("FALLBACK") ? List.of() : result.route().points();
    }
    private final PhotoStorage photos;

    @GetMapping("/admin/config")
    public AdminOperations.Config config() { return operations.config(); }

    @PutMapping("/admin/rates")
    public AdminOperations.Config rates(@Valid @RequestBody PricingService.Rates body, Principal actor) {
        return operations.setRates(actor.getName(),body);
    }

    public record Commission(@NotNull @Min(0) @Max(100) Integer percent) {}
    @PutMapping("/admin/commission")
    public AdminOperations.Config commission(@Valid @RequestBody Commission body, Principal actor) {
        return operations.commission(actor.getName(),body.percent());
    }

    @GetMapping("/admin/events")
    public List<AdminEvent> events() { return operations.events(); }

    @GetMapping("/admin/reports")
    public AdminReports.Report report(@RequestParam LocalDate from,@RequestParam LocalDate to) {
        return reports.report(from,to);
    }

    @GetMapping("/admin/people/{id}")
    public AdminOperations.Details person(@PathVariable long id) { return operations.details(id); }

    @GetMapping("/admin/people/{id}/photos/{type}")
    public ResponseEntity<byte[]> image(@PathVariable long id, @PathVariable String type, Principal actor) {
        String name = operations.photo(id,type);
        try {
            var data = photos.readPhoto(name);
            if (type.equals("document")) operations.log(actor.getName(),"Просмотр документа водителя №"+id);
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .contentType(name.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG).body(data);
        } catch (java.io.IOException e) { return ResponseEntity.notFound().build(); }
    }

    @PostMapping("/admin/people/{id}/{action:approve|reject|block|unblock}")
    public boolean decide(@PathVariable long id,@PathVariable String action,Principal actor) {
        operations.decide(actor.getName(),id,action);
        return true;
    }

    @PostMapping("/admin/orders/{id}/cancel")
    public boolean cancel(@PathVariable long id,Principal actor) {
        operations.cancel(actor.getName(),id);
        return true;
    }

    @GetMapping("/admin/fleet")
    public FleetMap.Snapshot map() { return fleet.snapshot(); }

    public record Position(@Valid RouteService.Point point,boolean manual) {}
    @PutMapping("/driver/position")
    public boolean position(@RequestBody Position body, Principal driver) {
        fleet.update(driver.getName(), body.point(),body.manual());
        return true;
    }
}
