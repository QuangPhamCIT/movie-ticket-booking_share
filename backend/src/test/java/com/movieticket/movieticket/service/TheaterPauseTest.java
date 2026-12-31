package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.dto.TheaterDto;
import com.movieticket.movieticket.entity.Showtime;
import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.repository.CinemaRoomRepository;
import com.movieticket.movieticket.repository.ShowtimeRepository;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.service.impl.TheaterServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TheaterPauseTest {
    private final TheaterRepository theaters = mock(TheaterRepository.class);
    private final ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
    private final CinemaRoomRepository rooms = mock(CinemaRoomRepository.class);
    private final TheaterServiceImpl service = new TheaterServiceImpl(theaters, showtimes, rooms);
    private Theater theater;
    private TheaterDto request;

    @BeforeEach
    void setUp() {
        theater = new Theater();
        theater.setId(1L);
        theater.setName("Rạp A");
        request = TheaterDto.builder().name("Rạp A").city("Hội An").addressDetail("Đường A")
                .phone("0123456789").status("PAUSED").totalRooms(1).defaultRows(10).defaultCols(8).build();
        when(theaters.lockById(1L)).thenReturn(Optional.of(theater));
    }

    @Test
    void blocksOpenAndClosedBookingShowtimes() {
        for (LocalDateTime start : List.of(LocalDateTime.now().plusHours(2), LocalDateTime.now().minusMinutes(5))) {
            when(showtimes.findByTheaterId(1L)).thenReturn(List.of(showtime(start, 90)));
            BookingFlowException error = assertThrows(BookingFlowException.class, () -> service.updateTheater(1L, request));
            assertEquals(HttpStatus.CONFLICT, error.getStatus());
            assertEquals(Theater.TheaterStatus.ACTIVE, theater.getStatus());
        }
        verify(theaters, never()).save(any());
    }

    @Test
    void allowsCompletedAndCancelledShowtimes() {
        Showtime cancelled = showtime(LocalDateTime.now().plusHours(2), 90);
        cancelled.setStatus(Showtime.ShowtimeStatus.CANCELLED);
        when(showtimes.findByTheaterId(1L)).thenReturn(List.of(showtime(LocalDateTime.now().minusHours(3), 90), cancelled));
        when(theaters.save(theater)).thenReturn(theater);
        assertEquals("PAUSED", service.updateTheater(1L, request).getStatus());
    }

    @Test
    void reactivationDoesNotRequireShowtimeCheck() {
        theater.setStatus(Theater.TheaterStatus.PAUSED);
        request.setStatus("ACTIVE");
        when(theaters.save(theater)).thenReturn(theater);
        assertEquals("ACTIVE", service.updateTheater(1L, request).getStatus());
        verifyNoInteractions(showtimes);
    }

    private Showtime showtime(LocalDateTime start, int duration) {
        Showtime result = new Showtime();
        result.setShowDate(start.toLocalDate());
        result.setShowTime(start.toLocalTime());
        result.setEndTime(start.plusMinutes(duration).toLocalTime());
        return result;
    }
}
