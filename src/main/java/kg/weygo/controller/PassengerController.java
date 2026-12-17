package kg.weygo.controller;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.Valid;
import java.security.Principal;
import kg.weygo.service.BookingService;
import kg.weygo.service.PassengerAccount;
import kg.weygo.service.AddressFallback;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/client")
public class PassengerController {
    private final BookingService booking;
    private final PassengerAccount account;

    @GetMapping("/account")
    public PassengerAccount.Profile profile(Principal p) { return account.profile(p.getName()); }

    @PutMapping("/account")
    public PassengerAccount.Profile edit(Principal p, @Valid @RequestBody PassengerAccount.Edit edit) {
        return account.update(p.getName(),edit);
    }

    @PutMapping("/account/password")
    public boolean password(Principal p, @Valid @RequestBody PassengerAccount.Password password) {
        return account.password(p.getName(),password);
    }

    @GetMapping("/history")
    public PassengerAccount.History history(Principal p, @RequestParam(defaultValue="0") int page) {
        return account.history(p.getName(),page);
    }

    private final AddressFallback fallback;

    private final kg.weygo.service.DriverService drivers;

    @GetMapping("/rides/{id}/approach")
    public java.util.List<kg.weygo.service.RouteService.Point> approach(@PathVariable long id, Principal principal) {
        return drivers.approach(principal.getName(),id);
    }

    @GetMapping("/recent")
    public java.util.List<BookingService.Place> recent(Principal principal) {
        return booking.recent(principal.getName());
    }

    public record Rating(int stars) {}
    @PostMapping("/rides/{id}/rating")
    public BookingService.State rate(@PathVariable long id, @RequestBody Rating input, Principal principal) {
        return booking.rate(principal.getName(),id,input.stars());
    }

    @GetMapping("/rides/current")
    public java.util.Optional<BookingService.State> current(Principal principal) {
        return booking.current(principal.getName());
    }

    @GetMapping("/rides/{id}")
    public BookingService.State status(@PathVariable long id, Principal principal) {
        return booking.status(principal.getName(),id);
    }

    @PostMapping("/rides/{id}/cancel")
    public BookingService.State cancel(@PathVariable long id, Principal principal) {
        return booking.cancel(principal.getName(),id);
    }

    @PostMapping("/rides")
    public BookingService.Receipt order(@Valid @RequestBody BookingService.Order order, Principal principal) {
        return booking.book(principal.getName(), order);
    }

    @PostMapping("/address")
    public JsonNode address(@Valid @RequestBody AddressFallback.Lookup request) {
        return fallback.find(request);
    }
}
