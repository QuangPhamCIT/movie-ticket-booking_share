package com.movieticket.movieticket.repository;

import com.movieticket.movieticket.entity.Showtime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface ShowtimeRepository extends JpaRepository<Showtime, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Showtime s where s.id = :id")
    Optional<Showtime> lockById(@Param("id") Long id);

    List<Showtime> findByMovieId(Long movieId);

    boolean existsByMovieIdAndStatusNot(Long movieId, Showtime.ShowtimeStatus status);

    List<Showtime> findByTheaterId(Long theaterId);

    List<Showtime> findByRoomId(Long roomId);

    @Query("SELECT s FROM Showtime s WHERE s.movie.id = :movieId AND s.theater.id = :theaterId")
    List<Showtime> findByMovieIdAndTheaterId(@Param("movieId") Long movieId, @Param("theaterId") Long theaterId);

    @Query("SELECT s FROM Showtime s WHERE s.movie.id = :movieId AND s.showDate = :showDate")
    List<Showtime> findByMovieIdAndShowDate(@Param("movieId") Long movieId, @Param("showDate") LocalDate showDate);

    @Query("SELECT MIN(s.showDate) FROM Showtime s WHERE s.movie.id = :movieId AND s.status <> 'CANCELLED'")
    LocalDate findEarliestShowDateByMovieId(@Param("movieId") Long movieId);

    @Query("SELECT s FROM Showtime s WHERE s.movie.id = :movieId AND s.theater.id = :theaterId AND s.showDate = :showDate")
    List<Showtime> findByMovieIdAndTheaterIdAndShowDate(
            @Param("movieId") Long movieId,
            @Param("theaterId") Long theaterId,
            @Param("showDate") LocalDate showDate);

    @Query("SELECT s FROM Showtime s WHERE s.room.id = :roomId AND s.showDate = :showDate")
    List<Showtime> findByRoomIdAndShowDate(@Param("roomId") Long roomId, @Param("showDate") LocalDate showDate);

    boolean existsByRoomId(Long roomId);
}
