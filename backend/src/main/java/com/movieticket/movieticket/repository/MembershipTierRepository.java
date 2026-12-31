package com.movieticket.movieticket.repository;

import com.movieticket.movieticket.entity.MembershipTier;
import org.springframework.data.jpa.repository.JpaRepository;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.List;

public interface MembershipTierRepository extends JpaRepository<MembershipTier, Long> {
    List<MembershipTier> findAllByOrderByMinSpendingAsc();
    Optional<MembershipTier> findByName(String name);
    Optional<MembershipTier> findFirstByMinSpendingLessThanEqualOrderByMinSpendingDesc(BigDecimal spending);
}
