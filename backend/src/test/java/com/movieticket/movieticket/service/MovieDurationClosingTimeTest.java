package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.MovieDto;
import com.movieticket.movieticket.entity.Movie;
import com.movieticket.movieticket.entity.Showtime;
import com.movieticket.movieticket.repository.MovieRepository;
import com.movieticket.movieticket.repository.ShowtimeRepository;
import com.movieticket.movieticket.repository.SystemSettingsRepository;
import com.movieticket.movieticket.service.impl.MovieServiceImpl;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MovieDurationClosingTimeTest {
    @Test
    void changingDurationIsRejectedWhenMovieHasUpcomingShowtime() {
        MovieRepository movies = mock(MovieRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        MovieServiceImpl service = new MovieServiceImpl(movies, showtimes, mock(SystemSettingsRepository.class));
        Movie movie = new Movie();
        movie.setId(1L);
        movie.setTitle("Phim");
        movie.setDuration(60);
        Showtime showtime = new Showtime();
        showtime.setShowDate(LocalDate.now().plusDays(1));
        showtime.setShowTime(LocalTime.of(22, 0));
        when(movies.lockById(1L)).thenReturn(Optional.of(movie));
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(showtime));
        when(movies.save(movie)).thenReturn(movie);
        MovieDto request = MovieDto.builder().title("Phim").status("NOW_SHOWING").duration(90).build();

        assertTrue(assertThrows(RuntimeException.class, () -> service.updateMovie(1L, request))
                .getMessage().contains("suất chiếu chưa bắt đầu"));
        verify(movies, never()).save(movie);
    }

    @Test
    void cancelledAndPastShowtimesDoNotPreventDurationChange() {
        MovieRepository movies = mock(MovieRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        MovieServiceImpl service = new MovieServiceImpl(movies, showtimes, mock(SystemSettingsRepository.class));
        Movie movie = new Movie();
        movie.setTitle("Phim");
        movie.setDuration(60);
        Showtime cancelled = new Showtime();
        cancelled.setShowDate(LocalDate.now().plusDays(1));
        cancelled.setShowTime(LocalTime.of(23, 0));
        cancelled.setStatus(Showtime.ShowtimeStatus.CANCELLED);
        Showtime past = new Showtime();
        past.setShowDate(LocalDate.now().minusDays(1));
        past.setShowTime(LocalTime.of(23, 0));
        when(movies.lockById(1L)).thenReturn(Optional.of(movie));
        when(showtimes.findByMovieId(1L)).thenReturn(List.of(cancelled, past));
        when(movies.save(movie)).thenReturn(movie);

        MovieDto request = MovieDto.builder().title("Phim").status("NOW_SHOWING").duration(90).build();
        assertEquals(90, service.updateMovie(1L, request).getDuration());
    }
}
