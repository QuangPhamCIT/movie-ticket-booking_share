package com.movieticket.movieticket.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "holds", indexes = @Index(name = "idx_hold_expiry", columnList = "status, expires_at"))
@Getter
@Setter
public class Hold {
    @Id
    @Column(length = 36)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "showtime_id", nullable = false)
    private Showtime showtime;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ElementCollection
    @CollectionTable(name = "hold_seats", joinColumns = @JoinColumn(name = "hold_id"))
    @Column(name = "seat_number", nullable = false, length = 10)
    private List<String> seatNumbers = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HoldStatus status = HoldStatus.ACTIVE;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    @Column(name = "membership_discount_percent", precision = 5, scale = 2)
    private BigDecimal membershipDiscountPercent;

    @Column(name = "point_multiplier_x10")
    private Integer pointMultiplierX10;

    @Column(name = "price_snapshot", columnDefinition = "LONGTEXT")
    private String priceSnapshot;

    public enum HoldStatus {
        ACTIVE, CONFIRMED, EXPIRED, RELEASED
    }
}
