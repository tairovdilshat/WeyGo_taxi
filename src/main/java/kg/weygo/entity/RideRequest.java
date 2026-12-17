package kg.weygo.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "weygo_ride_requests", indexes = @Index(name = "idx_weygo_status_driver", columnList = "status, driver_id"))
@Getter
@Setter
public class RideRequest {
    public enum Status { WAITING, ASSIGNED, IN_PROGRESS, COMPLETED, CANCELLED }

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.WAITING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "driver_id")
    private User driver;

    // Nullable for historical and demonstration rows. New bookings populate all fields.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "passenger_id")
    private User passenger;
    @Column(length = 36)
    private String quoteId;
    private Double pickupLat;
    private Double pickupLon;
    private Double destinationLat;
    private Double destinationLon;
    @Column(length = 300)
    private String pickupAddress;
    @Column(length = 300)
    private String destinationAddress;
    private Integer distanceMeters;
    private Integer durationSeconds;
    private Long priceSom;
    private Long commissionSom;
    @Enumerated(EnumType.STRING)
    private User.Payment payment;
    @Column(length = 20)
    private String tariff;
    private Instant createdAt;
    private Instant pickupDueAt;
    private Instant arrivedAt;
    private Instant startedAt;
    private Instant completedAt;
    private Integer rating;
    private Instant acceptedAt;
    private Integer approachMeters;
    @Column(length = 1000000)
    private String approachPath;

    public void clearApproach() {
        approachPath = null;
        approachMeters = null;
    }
}
