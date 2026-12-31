package com.movieticket.movieticket.repository;

import com.movieticket.movieticket.entity.PointTransaction;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PointTransactionRepository extends JpaRepository<PointTransaction, Long> {
    Optional<PointTransaction> findByBookingIdAndType(Long bookingId, PointTransaction.Type type);
}
