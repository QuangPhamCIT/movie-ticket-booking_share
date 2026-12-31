package com.movieticket.movieticket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.dto.ShowtimeDto;
import com.movieticket.movieticket.entity.Booking;
import com.movieticket.movieticket.entity.CinemaRoom;
import com.movieticket.movieticket.entity.Movie;
import com.movieticket.movieticket.entity.Showtime;
import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.repository.*;
import com.movieticket.movieticket.service.impl.ShowtimeServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.Optional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ShowtimeCancellationTest {
    private final ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
    private final MovieRepository movies = mock(MovieRepository.class);
    private final CinemaRoomRepository rooms = mock(CinemaRoomRepository.class);
    private final BookingRepository bookings = mock(BookingRepository.class);
    private final TheaterRepository theaters = mock(TheaterRepository.class);
    private final HoldService holds = mock(HoldService.class);
    private final MovieService movieService = mock(MovieService.class);
    private ShowtimeServiceImpl service;
    private Showtime showtime;

    @BeforeEach
    void setUp() {
        service = new ShowtimeServiceImpl(showtimes, movies, theaters,
                rooms, mock(SeatRepository.class), bookings,
                mock(SystemSettingsRepository.class), movieService, mock(UserRepository.class),
                new ObjectMapper(), mock(HoldRepository.class), holds);
        showtime = new Showtime();
        showtime.setId(1L);
        showtime.setShowDate(LocalDate.now().plusDays(2));
        showtime.setShowTime(LocalTime.NOON);
        Movie movie = new Movie();
        movie.setId(2L);
        movie.setDuration(90);
        showtime.setMovie(movie);
        when(movies.lockById(2L)).thenAnswer(invocation -> Optional.of(showtime.getMovie()));
        when(showtimes.lockById(1L)).thenReturn(Optional.of(showtime));
    }

    @Test
    void showtimeDtoIncludesMovieStatus() {
        Movie movie = new Movie();
        movie.setTitle("Phim cũ");
        movie.setStatus(Movie.MovieStatus.ENDED);
        movie.setDuration(90);
        showtime.setMovie(movie);
        showtime.setTheater(new Theater());
        showtime.setRoom(new CinemaRoom());
        when(showtimes.findAll()).thenReturn(List.of(showtime));
        assertEquals("ENDED", service.getAllShowtimes().get(0).getMovieStatus());
    }

    @Test
    void cancelsAndReleasesHoldsWhenNoSuccessfulBookings() {
        service.cancelShowtime(1L);
        assertEquals(Showtime.ShowtimeStatus.CANCELLED, showtime.getStatus());
        verify(holds).releaseAllForShowtime(1L);
        verify(showtimes).save(showtime);
        verify(movieService).updateMovieStatus(2L);
        verify(movieService).updateMovieReleaseDate(2L);
    }

    @Test
    void cannotCreateShowtimeForEndedMovie() {
        Movie movie = new Movie();
        movie.setId(2L);
        movie.setStatus(Movie.MovieStatus.ENDED);
        when(movies.lockById(2L)).thenReturn(Optional.of(movie));
        Theater theater = new Theater();
        theater.setId(4L);
        CinemaRoom room = new CinemaRoom();
        room.setTheater(theater);
        when(rooms.findById(3L)).thenReturn(Optional.of(room));
        when(theaters.lockById(4L)).thenReturn(Optional.of(theater));
        ShowtimeDto request = ShowtimeDto.builder().movieId(2L).roomId(3L).build();
        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> service.createShowtime(request)).getStatus());
        verify(showtimes, never()).save(any());
    }

    @Test
    void rejectsCancellationIfSuccessfulBookingExists() {
        when(bookings.existsByShowtimeIdAndStatusIn(1L,
                List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED))).thenReturn(true);
        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> service.cancelShowtime(1L)).getStatus());
        assertEquals(Showtime.ShowtimeStatus.ACTIVE, showtime.getStatus());
        verifyNoInteractions(holds);
        verify(showtimes, never()).save(any());
    }

    @Test
    void cancellingAgainDoesNotReleaseOrSaveAgain() {
        showtime.setStatus(Showtime.ShowtimeStatus.CANCELLED);
        service.cancelShowtime(1L);
        verifyNoInteractions(bookings, holds);
        verify(showtimes, never()).save(any());
    }

    @Test
    void completedShowtimeCannotBeCancelled() {
        LocalDateTime start = LocalDateTime.now().minusHours(3);
        showtime.setShowDate(start.toLocalDate());
        showtime.setShowTime(start.toLocalTime());
        showtime.setEndTime(start.plusHours(2).toLocalTime());
        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> service.cancelShowtime(1L)).getStatus());
        verifyNoInteractions(bookings, holds);
        verify(showtimes, never()).save(any());
    }

    @Test
    void cancelledShowtimeDoesNotBlockReschedulingInItsRoom() {
        LocalDate date = LocalDate.now().plusDays(2);
        Movie movie = new Movie();
        movie.setId(2L);
        movie.setDuration(90);
        when(movies.lockById(2L)).thenReturn(Optional.of(movie));
        CinemaRoom room = new CinemaRoom();
        room.setId(3L);
        Theater theater = new Theater();
        theater.setId(4L);
        when(theaters.lockById(4L)).thenReturn(Optional.of(theater));
        showtime.setMovie(movie);
        showtime.setRoom(room);
        showtime.setTheater(theater);
        showtime.setShowDate(date);
        showtime.setShowTime(LocalTime.of(10, 0));
        Showtime cancelled = new Showtime();
        cancelled.setStatus(Showtime.ShowtimeStatus.CANCELLED);
        cancelled.setShowTime(LocalTime.NOON);
        cancelled.setMovie(movie);
        when(showtimes.findByRoomIdAndShowDate(3L, date)).thenReturn(List.of(cancelled));
        when(showtimes.save(showtime)).thenReturn(showtime);

        ShowtimeDto request = new ShowtimeDto();
        request.setShowTime(LocalTime.NOON);
        assertEquals(LocalTime.NOON, service.updateShowtime(1L, request).getShowTime());
    }

    @Test
    void rejectsScheduleChangeWhenSuccessfulBookingExists() {
        Movie movie = new Movie();
        movie.setId(2L);
        movie.setDuration(90);
        Theater theater = new Theater();
        theater.setId(4L);
        CinemaRoom room = new CinemaRoom();
        room.setId(3L);
        room.setTheater(theater);
        showtime.setMovie(movie);
        showtime.setTheater(theater);
        showtime.setRoom(room);
        when(theaters.lockById(4L)).thenReturn(Optional.of(theater));
        when(bookings.existsByShowtimeIdAndStatusIn(1L,
                List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED))).thenReturn(true);

        ShowtimeDto request = new ShowtimeDto();
        request.setShowTime(LocalTime.of(14, 0));

        BookingFlowException error = assertThrows(BookingFlowException.class,
                () -> service.updateShowtime(1L, request));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verify(showtimes, never()).save(any());
    }

    @Test
    void allowsPriceChangeWhenSuccessfulBookingExists() {
        Movie movie = new Movie();
        movie.setId(2L);
        movie.setDuration(90);
        Theater theater = new Theater();
        theater.setId(4L);
        CinemaRoom room = new CinemaRoom();
        room.setId(3L);
        room.setTheater(theater);
        showtime.setMovie(movie);
        showtime.setTheater(theater);
        showtime.setRoom(room);
        when(theaters.lockById(4L)).thenReturn(Optional.of(theater));
        when(bookings.existsByShowtimeIdAndStatusIn(1L,
                List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED))).thenReturn(true);
        when(showtimes.save(showtime)).thenReturn(showtime);

        ShowtimeDto request = new ShowtimeDto();
        request.setPrice(new BigDecimal("95000"));

        ShowtimeDto result = service.updateShowtime(1L, request);
        assertEquals(new BigDecimal("95000"), result.getPrice());
        verify(showtimes).save(showtime);
    }

    @Test
    void changingMovieRefreshesBothMovies() {
        Movie oldMovie = showtime.getMovie();
        Movie newMovie = new Movie();
        newMovie.setId(5L);
        newMovie.setDuration(90);
        Theater theater = new Theater();
        theater.setId(4L);
        CinemaRoom room = new CinemaRoom();
        room.setId(3L);
        showtime.setTheater(theater);
        showtime.setRoom(room);
        when(theaters.lockById(4L)).thenReturn(Optional.of(theater));
        when(movies.lockById(5L)).thenReturn(Optional.of(newMovie));
        when(showtimes.save(showtime)).thenReturn(showtime);

        ShowtimeDto request = new ShowtimeDto();
        request.setMovieId(5L);
        service.updateShowtime(1L, request);

        assertSame(newMovie, showtime.getMovie());
        verify(movieService).updateMovieStatus(oldMovie.getId());
        verify(movieService).updateMovieReleaseDate(oldMovie.getId());
        verify(movieService, times(2)).updateMovieStatus(newMovie.getId());
        verify(movieService).updateMovieReleaseDate(newMovie.getId());
    }

    @Test
    void creationRejectsLateAndNextDayEndTimes() {
        Movie movie = new Movie();
        movie.setDuration(90);
        CinemaRoom room = new CinemaRoom();
        Theater theater = new Theater();
        theater.setId(4L);
        room.setTheater(theater);
        when(movies.lockById(2L)).thenReturn(Optional.of(movie));
        when(rooms.findById(3L)).thenReturn(Optional.of(room));
        when(theaters.lockById(4L)).thenReturn(Optional.of(theater));
        ShowtimeDto request = new ShowtimeDto();
        request.setMovieId(2L);
        request.setRoomId(3L);
        request.setShowDate(LocalDate.now().plusDays(2));
        for (LocalTime time : List.of(LocalTime.of(22, 1), LocalTime.of(23, 0))) {
            request.setShowTime(time);
            assertTrue(assertThrows(RuntimeException.class, () -> service.createShowtime(request))
                    .getMessage().contains("23:30"));
        }
        verify(showtimes, never()).save(any());
    }

    @Test
    void creationAllowsEndExactlyAtClosingTime() {
        Movie movie = new Movie();
        movie.setId(2L);
        movie.setDuration(90);
        Theater theater = new Theater();
        theater.setId(4L);
        CinemaRoom room = new CinemaRoom();
        room.setId(3L);
        room.setTheater(theater);
        room.setTotalRows(1);
        room.setTotalCols(1);
        when(movies.lockById(2L)).thenReturn(Optional.of(movie));
        when(rooms.findById(3L)).thenReturn(Optional.of(room));
        when(theaters.lockById(4L)).thenReturn(Optional.of(theater));
        when(showtimes.save(any(Showtime.class))).thenAnswer(invocation -> {
            Showtime saved = invocation.getArgument(0);
            saved.setId(1L);
            showtime = saved;
            return saved;
        });
        when(showtimes.lockById(1L)).thenAnswer(invocation -> Optional.of(showtime));

        ShowtimeDto request = ShowtimeDto.builder().movieId(2L).roomId(3L)
                .showDate(LocalDate.now().plusDays(1)).showTime(LocalTime.of(22, 0)).build();
        assertEquals(LocalTime.of(23, 30), service.createShowtime(request).getEndDateTime().toLocalTime());
    }

    @Test
    void updateAllowsExactlyClosingTimeAndRejectsOneMinuteLater() {
        Movie movie = new Movie();
        movie.setId(2L);
        movie.setDuration(90);
        Theater theater = new Theater();
        theater.setId(4L);
        CinemaRoom room = new CinemaRoom();
        room.setId(3L);
        showtime.setMovie(movie);
        showtime.setTheater(theater);
        showtime.setRoom(room);
        when(movies.lockById(2L)).thenReturn(Optional.of(movie));
        when(theaters.lockById(4L)).thenReturn(Optional.of(theater));
        when(showtimes.save(showtime)).thenReturn(showtime);

        ShowtimeDto request = new ShowtimeDto();
        request.setShowTime(LocalTime.of(22, 0));
        assertEquals(LocalTime.of(23, 30), service.updateShowtime(1L, request).getEndDateTime().toLocalTime());
        request.setShowTime(LocalTime.of(22, 1));
        assertTrue(assertThrows(RuntimeException.class, () -> service.updateShowtime(1L, request))
                .getMessage().contains("23:30"));
        verify(showtimes, times(1)).save(showtime);
    }
}
