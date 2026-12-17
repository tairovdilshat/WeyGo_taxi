package kg.weygo.controller;

import java.security.Principal;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import kg.weygo.service.DriverService;
import kg.weygo.service.RouteService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.annotation.SessionScope;
import org.springframework.web.server.ResponseStatusException;

@RestController
@SessionScope
@RequiredArgsConstructor
@RequestMapping("/api/driver/rides")
public class DriverController {
    private final DriverService service;
    private final RouteService routes;
    private final Set<Long> skipped = ConcurrentHashMap.newKeySet();

    @GetMapping("/account")
    public DriverService.Account account(Principal principal) {
        return service.account(principal.getName());
    }

    @GetMapping("/{id}/approach")
    public java.util.List<RouteService.Point> approach(@PathVariable long id, Principal principal) {
        return service.approach(principal.getName(),id);
    }

    @GetMapping
    public DriverService.Board board(Principal principal) {
        return service.board(principal.getName(), skipped);
    }

    @PostMapping("/{id}/skip")
    public DriverService.Board skip(@PathVariable long id, Principal principal) {
        if (board(principal).offers().stream().anyMatch(r -> r.id()==id)) skipped.add(id);
        return board(principal);
    }

    @PostMapping("/{id}/{step:accept|arrive|start|complete|cancel}")
    public DriverService.Ride change(@PathVariable long id, @PathVariable String step, @RequestParam(defaultValue="5") int minutes,
            @jakarta.validation.Valid @RequestBody(required=false) RouteService.Point origin, Principal principal) {
        RouteService.Path path = null;
        if ("accept".equals(step) && origin!=null) {
            var ride = board(principal).offers().stream().filter(r -> r.id()==id).findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT));
            try {
                path = routes.estimate(new RouteService.Request(origin,ride.from(),RouteService.Tariff.ECONOMY,true)).route();
            } catch (IllegalArgumentException nearPickup) {
                path = new RouteService.Path(java.util.List.of(origin,ride.from()),0,1);
            }
        }
        return service.advance(principal.getName(), id, step, minutes, path);
    }

    @PostMapping("/{id}/route")
    public RouteService.Estimate route(@PathVariable long id, Principal principal) {
        var ride = board(principal).active();
        if (ride == null || ride.id()!=id) throw new ResponseStatusException(HttpStatus.CONFLICT);
        return routes.estimate(new RouteService.Request(ride.from(), ride.to(),
                RouteService.Tariff.valueOf(ride.tariff()), true));
    }
}
