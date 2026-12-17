package kg.weygo.entity;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum Role {
    CLIENT("Пассажир", "/login/client", "/client/home"),
    DRIVER("Водитель", "/login/driver", "/driver/home"),
    ADMIN("Администратор", "/admin", "/admin/dashboard");

    private final String title;
    private final String login;
    private final String home;
}
