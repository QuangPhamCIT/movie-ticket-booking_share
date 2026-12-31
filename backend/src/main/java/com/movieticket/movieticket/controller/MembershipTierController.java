package com.movieticket.movieticket.controller;

import com.movieticket.movieticket.dto.ApiResponse;
import com.movieticket.movieticket.repository.MembershipTierRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/membership-tiers")
@RequiredArgsConstructor
public class MembershipTierController {
    private final MembershipTierRepository tiers;

    @GetMapping
    public ApiResponse<List<TierInfo>> list() {
        return ApiResponse.success(tiers.findAllByOrderByMinSpendingAsc().stream()
                .map(tier -> new TierInfo(tier.getName(), tier.getMinSpending(),
                        tier.getDiscountPercent(), tier.getPointMultiplierX10()))
                .toList());
    }

    public record TierInfo(String name, BigDecimal minSpending, int discountPercent, int pointMultiplierX10) {}
}
