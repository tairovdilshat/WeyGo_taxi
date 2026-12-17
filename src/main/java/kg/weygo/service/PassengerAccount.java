package kg.weygo.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import kg.weygo.entity.*;
import kg.weygo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class PassengerAccount {
    private final UserRepository users;
    private final RideRequestRepository rides;
    private final PasswordEncoder encoder;

    public record Place(@NotBlank @Size(max=300) String label,
                        @NotNull @DecimalMin("-90") @DecimalMax("90") Double lat,
                        @NotNull @DecimalMin("-180") @DecimalMax("180") Double lon) {}
    public record Profile(String name, String phone, User.Payment payment, Place home, Place work) {}
    public record Edit(@NotBlank @Size(min=2,max=120) String name, @NotNull User.Payment payment,
                       @Valid Place home, @Valid Place work) {}
    public record Password(@NotBlank @Size(max=120) String current, @NotBlank @Size(min=8,max=72) String next) {}
    public record History(List<DriverService.Ride> items, boolean more) {}

    private User client(String login, boolean lock) {
        return (lock ? users.findLockedByLogin(login) : users.findByLogin(login))
                .filter(u -> u.getRole()==Role.CLIENT && !Boolean.TRUE.equals(u.getBlocked()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
    }

    private Profile view(User u) {
        return new Profile(u.getFullName(), u.getLogin(),
                u.getPreferredPayment()==null ? User.Payment.CASH : u.getPreferredPayment(),
                u.getHomeAddress()==null ? null : new Place(u.getHomeAddress(),u.getHomeLat(),u.getHomeLon()),
                u.getWorkAddress()==null ? null : new Place(u.getWorkAddress(),u.getWorkLat(),u.getWorkLon()));
    }

    @Transactional(readOnly=true)
    public Profile profile(String login) { return view(client(login,false)); }

    @Transactional
    public Profile update(String login, Edit edit) {
        var u=client(login,true);
        if(edit.name().strip().length()<2) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        u.setFullName(edit.name().strip());
        u.setPreferredPayment(edit.payment());
        var home=edit.home();
        var work=edit.work();
        u.setHomeAddress(home==null ? null : home.label().strip());
        u.setHomeLat(home==null ? null : home.lat());
        u.setHomeLon(home==null ? null : home.lon());
        u.setWorkAddress(work==null ? null : work.label().strip());
        u.setWorkLat(work==null ? null : work.lat());
        u.setWorkLon(work==null ? null : work.lon());
        return view(u);
    }

    @Transactional
    public boolean password(String login, Password password) {
        var u=client(login,true);
        if(password.next().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72
                || password.next().equals(password.current()) || !encoder.matches(password.current(),u.getPasswordHash()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        u.setPasswordHash(encoder.encode(password.next()));
        return true;
    }

    @Transactional(readOnly=true)
    public History history(String login, int page) {
        if(page<0 || page>1000000) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var slice=rides.findByPassengerIdAndStatusInOrderByIdDesc(client(login,false).getId(),
                List.of(RideRequest.Status.COMPLETED,RideRequest.Status.CANCELLED),PageRequest.of(page,10));
        return new History(slice.stream().filter(DriverService::completeData).map(DriverService.Ride::of).toList(),slice.hasNext());
    }
}
