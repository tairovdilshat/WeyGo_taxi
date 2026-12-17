package kg.weygo.controller;

import jakarta.validation.Valid;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import kg.weygo.service.RideQuotes;
import kg.weygo.service.AdminOverview;
import org.springframework.security.core.Authentication;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import java.security.Principal;
import java.util.Map;
import kg.weygo.service.PricingService;
import kg.weygo.service.RouteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class RouteController {
    private final RouteService routes;
    private final PricingService pricing;
    private final RideQuotes quotes;
    private final AdminOverview overview;
    private final kg.weygo.service.AdminOperations operations;

    public record Quoted(String quoteId, @JsonUnwrapped RouteService.Estimate estimate) {}

    @PostMapping("/routes/estimate")
    public Quoted estimate(@Valid @RequestBody RouteService.Request request, Authentication principal) {
        var estimate = routes.estimate(request);
        if (principal.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_CLIENT"))) {
            overview.recordCalculation(estimate);
        }
        return new Quoted(quotes.remember(principal.getName(), request, estimate), estimate);
    }

    @GetMapping("/client/pricing/revision")
    public Map<String,String> revision() {
        return Map.of("pricingRevision",pricing.revision());
    }

    @GetMapping("/admin/overview")
    public AdminOverview.Snapshot overview(
            @RequestParam(defaultValue = "ACTIVE") AdminOverview.View view,
            @RequestParam(defaultValue = "0") @Min(0) @Max(1000000) int page,
            @RequestParam(defaultValue="") @jakarta.validation.constraints.Size(max=100) String term,
            @RequestParam(defaultValue="") String filter, @RequestParam(required=false) Long person) {
        return overview.load(view, page, term.strip(), filter, person);
    }

    @GetMapping("/admin/settings")
    public PricingService.State settings() {
        return pricing.current();
    }

    @PutMapping("/admin/settings")
    @org.springframework.transaction.annotation.Transactional
    public PricingService.State update(@Valid @RequestBody PricingService.Update update, Principal principal) {
        var saved = pricing.update(update);
        operations.log(principal.getName(), "Пробки " + saved.trafficLevel() + ", K_time " + saved.timeFactor()
                + (saved.manual() ? ", ручной режим ×" + saved.priceMultiplier() : ", автоматический режим"));
        return saved;
    }

    public record Availability(@NotNull Boolean available) {}

    @GetMapping("/driver/availability")
    public Availability available(Principal principal) {
        return new Availability(pricing.available(principal.getName()));
    }

    @PutMapping("/driver/availability")
    public Availability toggle(Principal principal, @Valid @RequestBody Availability input) {
        return new Availability(pricing.changeAvailability(principal.getName(), input.available()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> badRequest() {
        return Map.of("message", "Выберите разные точки маршрута");
    }
}
