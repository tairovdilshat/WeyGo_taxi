package kg.weygo.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.*;

@Entity
@Table(name="weygo_admin_events")
@Getter @NoArgsConstructor
public class AdminEvent {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
    private String actor;
    private String description;
    private Instant recordedAt;
    public AdminEvent(String actor, String description) {
        this.actor = actor;
        this.description = description;
        this.recordedAt = Instant.now();
    }
}
