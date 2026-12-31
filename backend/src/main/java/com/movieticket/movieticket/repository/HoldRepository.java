package com.movieticket.movieticket.repository;

import com.movieticket.movieticket.entity.Hold;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface HoldRepository extends JpaRepository<Hold, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select h from Hold h where h.id = :id")
    Optional<Hold> lockById(@Param("id") String id);

    @Query("select h.id from Hold h where h.status = :status and h.expiresAt < :now")
    List<String> findExpiredIds(@Param("status") Hold.HoldStatus status, @Param("now") LocalDateTime now);

    List<Hold> findByShowtimeId(Long showtimeId);
}
