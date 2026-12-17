package kg.weygo.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.Principal;
import kg.weygo.service.RideChannel;
import kg.weygo.service.RouteService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class RideChannelController {
    private final RideChannel channel;
    public record Text(@NotBlank @Size(max=500) String body) {}
    public record Location(@Valid RouteService.Point point, @PositiveOrZero long ageMillis) {}

    @GetMapping({"/api/client/trips/{id}", "/api/driver/trips/{id}"})
    public RideChannel.Snapshot read(Principal principal,@PathVariable long id) {
        return channel.read(principal.getName(),id);
    }

    @PostMapping({"/api/client/trips/{id}/messages", "/api/driver/trips/{id}/messages"})
    public RideChannel.Message send(Principal principal,@PathVariable long id,@Valid @RequestBody Text text) {
        return channel.send(principal.getName(),id,text.body());
    }

    @PutMapping("/api/driver/trips/{id}")
    public RideChannel.Snapshot publish(Principal principal,@PathVariable long id,@Valid @RequestBody Location location) {
        return channel.publish(principal.getName(),id,location.point(),location.ageMillis());
    }
}
