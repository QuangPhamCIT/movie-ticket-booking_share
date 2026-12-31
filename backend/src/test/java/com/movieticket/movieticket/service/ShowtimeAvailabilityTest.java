package com.movieticket.movieticket.service;

import com.movieticket.movieticket.entity.Movie;
import com.movieticket.movieticket.entity.Showtime;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class ShowtimeAvailabilityTest {
    @Test
    void transitionsAtExactCutoffAndEnd() {
        Showtime showtime = showtime(LocalDate.of(2030, 1, 1), LocalTime.of(20, 0), 120);
        assertEquals(ShowtimeAvailability.Status.OPEN,
                ShowtimeAvailability.statusAt(showtime, LocalDateTime.of(2030, 1, 1, 19, 44, 59)));
        assertEquals(ShowtimeAvailability.Status.CLOSED_BOOKING,
                ShowtimeAvailability.statusAt(showtime, LocalDateTime.of(2030, 1, 1, 19, 45)));
        assertEquals(ShowtimeAvailability.Status.CLOSED_BOOKING,
                ShowtimeAvailability.statusAt(showtime, LocalDateTime.of(2030, 1, 1, 21, 59, 59)));
        assertEquals(ShowtimeAvailability.Status.COMPLETED,
                ShowtimeAvailability.statusAt(showtime, LocalDateTime.of(2030, 1, 1, 22, 0)));
    }

    @Test
    void handlesOvernightLegacyAndCancelledShowtimes() {
        Showtime showtime = showtime(LocalDate.of(2030, 1, 1), LocalTime.of(23, 30), 120);
        assertEquals(LocalDateTime.of(2030, 1, 2, 1, 30), ShowtimeAvailability.endAt(showtime));
        showtime.setEndTime(LocalTime.of(1, 30));
        assertEquals(ShowtimeAvailability.Status.CLOSED_BOOKING,
                ShowtimeAvailability.statusAt(showtime, LocalDateTime.of(2030, 1, 2, 1, 29)));
        assertEquals(ShowtimeAvailability.Status.COMPLETED,
                ShowtimeAvailability.statusAt(showtime, LocalDateTime.of(2030, 1, 2, 1, 30)));
        showtime.setStatus(Showtime.ShowtimeStatus.CANCELLED);
        assertEquals(ShowtimeAvailability.Status.CANCELLED,
                ShowtimeAvailability.statusAt(showtime, LocalDateTime.of(2029, 1, 1, 0, 0)));
    }

    private Showtime showtime(LocalDate date, LocalTime time, int duration) {
        Movie movie = new Movie();
        movie.setDuration(duration);
        Showtime showtime = new Showtime();
        showtime.setMovie(movie);
        showtime.setShowDate(date);
        showtime.setShowTime(time);
        return showtime;
    }
}
