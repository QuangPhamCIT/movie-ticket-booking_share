package com.movieticket.movieticket.repository;

import com.movieticket.movieticket.entity.Booking;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface BookingRepository extends JpaRepository<Booking, Long> {

    List<Booking> findByUserId(Long userId);

    List<Booking> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<Booking> findByTicketCode(String ticketCode);

    List<Booking> findByShowtimeId(Long showtimeId);

    boolean existsByShowtimeIdAndStatusIn(Long showtimeId, List<Booking.BookingStatus> statuses);

    List<Booking> findByUserIdAndStatus(Long userId, Booking.BookingStatus status);

    boolean existsByTicketCode(String ticketCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> lockById(@Param("id") Long id);

    @Query("select count(b) > 0 from Booking b where b.showtime.id = :showtimeId and b.status = com.movieticket.movieticket.entity.Booking.BookingStatus.PURCHASED")
    boolean existsPurchasedByShowtimeId(@Param("showtimeId") Long showtimeId);

}
