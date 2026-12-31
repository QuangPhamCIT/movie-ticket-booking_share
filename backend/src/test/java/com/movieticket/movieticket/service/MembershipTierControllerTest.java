package com.movieticket.movieticket.service;

import com.movieticket.movieticket.controller.MembershipTierController;
import com.movieticket.movieticket.entity.MembershipTier;
import com.movieticket.movieticket.repository.MembershipTierRepository;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class MembershipTierControllerTest {
    @Test
    void returnsConfiguredBenefits() throws Exception {
        MembershipTierRepository repository = mock(MembershipTierRepository.class);
        MembershipTier tier = new MembershipTier();
        tier.setName("GOLD");
        tier.setMinSpending(new BigDecimal("4000000"));
        tier.setDiscountPercent(7);
        tier.setPointMultiplierX10(15);
        when(repository.findAllByOrderByMinSpendingAsc()).thenReturn(List.of(tier));
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new MembershipTierController(repository)).build();
        mvc.perform(get("/api/membership-tiers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].name").value("GOLD"))
                .andExpect(jsonPath("$.data[0].discountPercent").value(7))
                .andExpect(jsonPath("$.data[0].pointMultiplierX10").value(15));
    }
}
