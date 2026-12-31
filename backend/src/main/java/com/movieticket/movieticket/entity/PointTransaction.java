package com.movieticket.movieticket.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Check;

import java.time.LocalDateTime;

@Entity
@Table(name = "point_transactions")
@Check(constraints = "((booking_id is null or type = 'REFUND') and operation_key is null) or "
        + "(booking_id is not null and type in ('EARN','REDEEM') and operation_key is not null "
        + "and operation_key = concat(booking_id, ':', type))")
@Getter
@Setter
public class PointTransaction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booking_id")
    private Booking booking;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Type type;

    @Column(nullable = false)
    private int points;

    @Column(length = 255)
    private String description;

    @Column(name = "operation_key", unique = true, length = 50)
    private String operationKey;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public enum Type { EARN, REDEEM, REFUND }
}
