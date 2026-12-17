package kg.weygo.entity;

import jakarta.persistence.*;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name="weygo_ride_messages", indexes=@Index(name="idx_ride_message",columnList="ride_id,id"))
@NoArgsConstructor
@Getter
public class RideMessage {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(name="ride_id")
    private RideRequest ride;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=12)
    private Role sender;
    @Column(nullable=false,length=500)
    private String body;
    private Instant sentAt;

    public RideMessage(RideRequest ride, Role sender, String body) {
        this.ride=ride;
        this.sender=sender;
        this.body=body;
        sentAt=Instant.now();
    }
}
