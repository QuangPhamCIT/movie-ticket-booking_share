package com.movieticket.movieticket.repository;

import com.movieticket.movieticket.entity.Seat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SeatRepository extends JpaRepository<Seat, Long> {

    List<Seat> findByShowtimeId(Long showtimeId);

    long countByShowtimeId(Long showtimeId);

    Optional<Seat> findByShowtimeIdAndSeatNumber(Long showtimeId, String seatNumber);

    List<Seat> findByShowtimeIdAndStatus(Long showtimeId, Seat.SeatStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Seat s where s.showtime.id = :showtimeId and s.seatNumber in :numbers order by s.seatNumber")
    List<Seat> lockSeats(@Param("showtimeId") Long showtimeId, @Param("numbers") List<String> numbers);
}
