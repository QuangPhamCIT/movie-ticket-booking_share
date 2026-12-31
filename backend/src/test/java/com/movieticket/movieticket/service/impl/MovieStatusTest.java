package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.dto.MovieDto;
import com.movieticket.movieticket.entity.Movie;
import com.movieticket.movieticket.entity.Showtime;
import com.movieticket.movieticket.repository.MovieRepository;
import com.movieticket.movieticket.repository.ShowtimeRepository;
import com.movieticket.movieticket.repository.SystemSettingsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MovieStatusTest {
    private final MovieRepository movies = mock(MovieRepository.class);
    private final ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
    private final SystemSettingsRepository settings = mock(SystemSettingsRepository.class);
    private final MovieServiceImpl service = new MovieServiceImpl(movies, showtimes, settings);
    private Movie movie;

    @BeforeEach
    void setUp() {
        movie = new Movie();
        movie.setId(1L);
        movie.setTitle("Phim");
        movie.setDuration(90);
        movie.setStatus(Movie.MovieStatus.COMING_SOON);
        when(movies.lockById(1L)).thenReturn(Optional.of(movie));
    }

    private Showtime show(LocalDateTime start, boolean cancelled) {
        Showtime showtime = new Showtime();
        showtime.setMovie(movie);
        showtime.setShowDate(start.toLocalDate());
        showtime.setShowTime(start.toLocalTime());
        if (cancelled) showtime.setStatus(Showtime.ShowtimeStatus.CANCELLED);
        return showtime;
    }

    @Test
    void ignoresCancelledShowsAndShowsNoSchedule() {
        Showtime cancelled = show(LocalDateTime.now().minusDays(1), true);
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(cancelled));
        movie.setStatus(Movie.MovieStatus.NOW_SHOWING);
        movie.setReleaseDate(cancelled.getShowDate());
        when(movies.findById(1L)).thenReturn(Optional.of(movie));

        service.updateMovieStatus(1L);

        assertEquals(Movie.MovieStatus.COMING_SOON, movie.getStatus());
        assertNull(movie.getReleaseDate());
        assertFalse(service.getMovieById(1L).getHasShowtimes());
    }

    @Test
    void futureShowIsComingSoonAndStartedShowIsNowShowing() {
        Showtime future = show(LocalDateTime.now().plusDays(1), false);
        Showtime started = show(LocalDateTime.now().minusMinutes(1), false);
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(future), List.of(started, future));

        service.updateMovieStatus(1L);
        assertEquals(Movie.MovieStatus.COMING_SOON, movie.getStatus());
        assertEquals(future.getShowDate(), movie.getReleaseDate());
        service.updateMovieStatus(1L);
        assertEquals(Movie.MovieStatus.NOW_SHOWING, movie.getStatus());
        assertEquals(started.getShowDate(), movie.getReleaseDate());
    }

    @Test
    void waitsSevenDaysAfterLastShowAndNeverEndsWithFutureShow() {
        LocalDateTime now = LocalDateTime.now();
        Showtime beforeDeadline = show(now.minusDays(7).minusMinutes(89), false);
        Showtime afterDeadline = show(now.minusDays(7).minusMinutes(91), false);
        Showtime future = show(now.plusDays(2), false);
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(beforeDeadline),
                List.of(afterDeadline, future), List.of(afterDeadline));

        service.updateMovieStatus(1L);
        assertEquals(Movie.MovieStatus.NOW_SHOWING, movie.getStatus());
        service.updateMovieStatus(1L);
        assertEquals(Movie.MovieStatus.NOW_SHOWING, movie.getStatus());
        service.updateMovieStatus(1L);
        assertEquals(Movie.MovieStatus.ENDED, movie.getStatus());
    }

    @Test
    void switchesAtExactShowtimeAndSevenDayBoundary() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 30, 12, 0);
        Showtime first = show(now, false);
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(first));
        service.updateMovieStatusAt(1L, now.minusNanos(1));
        assertEquals(Movie.MovieStatus.COMING_SOON, movie.getStatus());
        service.updateMovieStatusAt(1L, now);
        assertEquals(Movie.MovieStatus.NOW_SHOWING, movie.getStatus());

        Showtime last = show(now.minusDays(7).minusMinutes(90), false);
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(last));
        service.updateMovieStatusAt(1L, now.minusNanos(1));
        assertEquals(Movie.MovieStatus.NOW_SHOWING, movie.getStatus());
        service.updateMovieStatusAt(1L, now);
        assertEquals(Movie.MovieStatus.ENDED, movie.getStatus());
    }

    @Test
    void endedMovieRemainsEndedUntilAdminReopensAndOldShowsStayHistorical() {
        movie.setStatus(Movie.MovieStatus.ENDED);
        Showtime old = show(LocalDateTime.now().minusMonths(2), false);
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(old));
        when(movies.findById(1L)).thenReturn(Optional.of(movie));

        service.updateMovieStatus(1L);
        verify(showtimes, never()).findByMovieId(1L);
        MovieDto reopened = service.reopenMovie(1L);
        assertEquals(Movie.MovieStatus.COMING_SOON, movie.getStatus());
        assertNotNull(movie.getScreeningReopenedAt());
        assertFalse(reopened.getHasShowtimes());
        assertEquals(old.getShowDate(), reopened.getReleaseDate());

        Showtime future = show(LocalDateTime.now().plusDays(1), false);
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(old, future));
        service.updateMovieStatus(1L);
        assertEquals(Movie.MovieStatus.COMING_SOON, movie.getStatus());
        assertTrue(service.getMovieById(1L).getHasShowtimes());
    }

    @Test
    void cancelledFutureShowDoesNotPreventManualEnd() {
        movie.setStatus(Movie.MovieStatus.NOW_SHOWING);
        Showtime cancelled = show(LocalDateTime.now().plusDays(1), true);
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(cancelled));
        when(movies.save(movie)).thenReturn(movie);
        MovieDto request = MovieDto.builder().title("Phim").duration(90).status("ENDED").build();
        assertEquals("ENDED", service.updateMovie(1L, request).getStatus());
    }
}
