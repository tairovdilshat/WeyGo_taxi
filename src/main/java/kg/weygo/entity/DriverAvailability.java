package kg.weygo.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "weygo_driver_availability")
@Getter
@NoArgsConstructor
public class DriverAvailability {
    @Id
    private Long driverId;

    @MapsId
    @OneToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "driver_id")
    private User driver;

    @Column(nullable = false)
    private boolean available;
    private java.time.Instant shiftStartedAt;

    public DriverAvailability(User driver) {
        this.driver = driver;
    }

    public void setAvailable(boolean available) {
        if (available && (!this.available || shiftStartedAt == null)) shiftStartedAt = java.time.Instant.now();
        this.available = available;
    }
}
