package kg.weygo.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    @lombok.Setter private String fullName;
    public enum Payment { CASH, CARD }
    @Enumerated(EnumType.STRING)
    @lombok.Setter private Payment preferredPayment;
    @Column(length=300) @lombok.Setter private String homeAddress;
    @lombok.Setter private Double homeLat;
    @lombok.Setter private Double homeLon;
    @Column(length=300) @lombok.Setter private String workAddress;
    @lombok.Setter private Double workLat;
    @lombok.Setter private Double workLon;

    @Column(nullable = false, unique = true, length = 20)
    private String login;

    @Column(nullable = false)
    @lombok.Setter private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Role role;

    @lombok.Setter private Boolean blocked;
    @lombok.Setter private String reviewStatus;

    public boolean canDrive() {
        return role == Role.DRIVER && !Boolean.TRUE.equals(blocked)
                && (reviewStatus == null || reviewStatus.equals("APPROVED"));
    }

    public User(String fullName, String login, String passwordHash, Role role) {
        this.fullName = fullName;
        this.login = login;
        this.passwordHash = passwordHash;
        this.role = role;
    }
}
