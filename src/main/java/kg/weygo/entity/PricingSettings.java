package kg.weygo.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "weygo_pricing_settings")
@Getter
@Setter
public class PricingSettings {
    @Id
    private Integer id = 1;
    @Column(nullable = false)
    private boolean manual = false;
    @Column(nullable = false)
    private int trafficLevel = 1;
    @Column(nullable = false, precision = 4, scale = 2)
    private BigDecimal timeFactor = BigDecimal.ONE;
    @Column(nullable = false, precision = 4, scale = 2)
    private BigDecimal priceMultiplier = BigDecimal.ONE;

    @Column(precision=9, scale=2) private BigDecimal baseSom;
    @Column(precision=9, scale=2) private BigDecimal perKm;
    @Column(precision=9, scale=2) private BigDecimal perMinute;
    @Column(precision=5, scale=2) private BigDecimal economyFactor;
    @Column(precision=5, scale=2) private BigDecimal comfortFactor;
    @Column(precision=5, scale=2) private BigDecimal businessFactor;
    private Integer commissionPercent;
}
