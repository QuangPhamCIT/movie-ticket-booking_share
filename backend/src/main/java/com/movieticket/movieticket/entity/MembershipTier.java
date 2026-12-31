package com.movieticket.movieticket.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "membership_tiers")
@Getter
@Setter
public class MembershipTier {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 50)
    private String name;

    @Column(name = "min_spending", nullable = false, precision = 12, scale = 2)
    private BigDecimal minSpending;

    @Column(name = "discount_percent", nullable = false)
    private int discountPercent;

    @Column(name = "point_multiplier_x10", nullable = false)
    private int pointMultiplierX10;
}
