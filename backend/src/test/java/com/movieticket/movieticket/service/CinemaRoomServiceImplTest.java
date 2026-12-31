package com.movieticket.movieticket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movieticket.movieticket.dto.CinemaRoomDto;
import com.movieticket.movieticket.entity.CinemaRoom;
import com.movieticket.movieticket.entity.Seat;
import com.movieticket.movieticket.entity.Showtime;
import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.repository.BookingRepository;
import com.movieticket.movieticket.repository.CinemaRoomRepository;
import com.movieticket.movieticket.repository.SeatRepository;
import com.movieticket.movieticket.repository.ShowtimeRepository;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.service.impl.CinemaRoomServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import com.movieticket.movieticket.entity.Booking;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CinemaRoomServiceImplTest {
    private CinemaRoomRepository rooms;
    private TheaterRepository theaters;
    private ShowtimeRepository showtimes;
    private BookingRepository bookings;
    private SeatRepository seats;
    private CinemaRoomServiceImpl service;

    @BeforeEach
    void setUp() {
        rooms = mock(CinemaRoomRepository.class);
        theaters = mock(TheaterRepository.class);
        showtimes = mock(ShowtimeRepository.class);
        bookings = mock(BookingRepository.class);
        seats = mock(SeatRepository.class);
        service = new CinemaRoomServiceImpl(rooms, theaters, showtimes, bookings, seats, new ObjectMapper());
    }

    @Test
    void rejectsRowsOutsideRange() {
        CinemaRoomDto dto = CinemaRoomDto.builder().theaterId(1L).name("Phòng 1").totalRows(27).totalCols(8).build();
        Theater theater = new Theater();
        theater.setId(1L);
        when(theaters.findById(1L)).thenReturn(Optional.of(theater));
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.createRoom(dto));
        assertTrue(error.getMessage().contains("1-26"));
    }

    @Test
    void rejectsFrameChangeWhenRoomHasAnyShowtime() {
        Theater theater = new Theater();
        theater.setId(1L);
        CinemaRoom room = new CinemaRoom();
        room.setId(2L);
        room.setTheater(theater);
        room.setName("Phòng 1");
        room.setTotalRows(10);
        room.setTotalCols(8);
        when(rooms.findById(2L)).thenReturn(Optional.of(room));
        when(rooms.findByTheaterId(1L)).thenReturn(List.of(room));
        when(showtimes.findByRoomId(2L)).thenReturn(List.of(new Showtime()));
        CinemaRoomDto dto = CinemaRoomDto.builder()
                .name("Phòng 1").totalRows(8).totalCols(8).build();
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.updateRoom(2L, dto));
        assertTrue(error.getMessage().contains("409"));
        assertTrue(error.getMessage().contains("suất chiếu"));
        verify(rooms, never()).save(any(CinemaRoom.class));
    }

    @Test
    void rejectsLayoutChangeWhenShowtimeHasPurchasedTicket() {
        Theater theater = new Theater();
        theater.setId(1L);
        CinemaRoom room = new CinemaRoom();
        room.setId(2L);
        room.setTheater(theater);
        room.setName("Phòng 1");
        room.setTotalRows(10);
        room.setTotalCols(8);
        room.setLayout("{\"cells\":[{\"row\":1,\"col\":1,\"aisle\":false,\"hidden\":false,\"blocked\":false,\"seatType\":\"NORMAL\",\"coupleId\":null}]}");
        Showtime showtime = new Showtime();
        showtime.setId(10L);
        when(rooms.findById(2L)).thenReturn(Optional.of(room));
        when(rooms.findByTheaterId(1L)).thenReturn(List.of(room));
        when(showtimes.findByRoomId(2L)).thenReturn(List.of(showtime));
        when(bookings.existsByShowtimeIdAndStatusIn(10L,
                List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED))).thenReturn(true);

        CinemaRoomDto dto = CinemaRoomDto.builder()
                .name("Phòng 1").totalRows(10).totalCols(8)
                .layout("{\"cells\":[{\"row\":1,\"col\":1,\"aisle\":true,\"hidden\":false,\"blocked\":false,\"seatType\":\"NORMAL\",\"coupleId\":null}]}")
                .build();
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.updateRoom(2L, dto));
        assertTrue(error.getMessage().contains("409"));
        assertTrue(error.getMessage().contains("đã có vé"));
        verify(rooms, never()).save(any(CinemaRoom.class));
    }

    @Test
    void rejectsLayoutChangeWhenShowtimeHasUsedTicket() {
        Theater theater = new Theater();
        theater.setId(1L);
        CinemaRoom room = new CinemaRoom();
        room.setId(2L);
        room.setTheater(theater);
        room.setName("Phòng 1");
        room.setTotalRows(5);
        room.setTotalCols(8);
        room.setLayout("{\"cells\":[{\"row\":1,\"col\":1,\"aisle\":false,\"hidden\":false,\"blocked\":false,\"seatType\":\"NORMAL\",\"coupleId\":null}]}");
        Showtime showtime = new Showtime();
        showtime.setId(11L);
        when(rooms.findById(2L)).thenReturn(Optional.of(room));
        when(rooms.findByTheaterId(1L)).thenReturn(List.of(room));
        when(showtimes.findByRoomId(2L)).thenReturn(List.of(showtime));
        when(bookings.existsByShowtimeIdAndStatusIn(11L,
                List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED))).thenReturn(true);

        CinemaRoomDto dto = CinemaRoomDto.builder()
                .name("Phòng 1").totalRows(5).totalCols(8)
                .layout("{\"cells\":[{\"row\":1,\"col\":1,\"aisle\":false,\"hidden\":false,\"blocked\":false,\"seatType\":\"VIP\",\"coupleId\":null}]}")
                .build();
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.updateRoom(2L, dto));
        assertTrue(error.getMessage().contains("đã có vé"));
        verify(rooms, never()).save(any(CinemaRoom.class));
    }

    @Test
    void resetsLayoutToNormalSeatsWhenNoShowtimeAndFrameChanges() {
        Theater theater = new Theater();
        theater.setId(1L);
        CinemaRoom room = new CinemaRoom();
        room.setId(2L);
        room.setTheater(theater);
        room.setName("Phòng 1");
        room.setTotalRows(10);
        room.setTotalCols(8);
        room.setLayout("{\"cells\":[{\"row\":1,\"col\":1,\"aisle\":true,\"hidden\":false,\"blocked\":false,\"seatType\":\"NORMAL\",\"coupleId\":null}]}");
        when(rooms.findById(2L)).thenReturn(Optional.of(room));
        when(rooms.findByTheaterId(1L)).thenReturn(List.of(room));
        when(showtimes.findByRoomId(2L)).thenReturn(List.of());
        when(rooms.save(any(CinemaRoom.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CinemaRoomDto dto = CinemaRoomDto.builder()
                .name("Phòng 1").totalRows(8).totalCols(8)
                .layout("{\"cells\":[{\"row\":1,\"col\":1,\"seatType\":\"VIP\"}]}")
                .build();
        CinemaRoomDto result = service.updateRoom(2L, dto);
        assertEquals(64, result.getTotalSeats());
        assertTrue(result.getLayout().contains("\"cells\""));
        assertFalse(result.getLayout().contains("VIP"));
    }

    @Test
    void createsEmptyLayoutAsValidCellsArray() {
        Theater theater = new Theater();
        theater.setId(1L);
        CinemaRoom saved = new CinemaRoom();
        saved.setId(2L);
        saved.setTheater(theater);
        saved.setName("Phòng 1");
        saved.setTotalRows(8);
        saved.setTotalCols(9);
        when(theaters.findById(1L)).thenReturn(Optional.of(theater));
        when(rooms.save(any(CinemaRoom.class))).thenAnswer(invocation -> {
            CinemaRoom room = invocation.getArgument(0);
            room.setId(2L);
            return room;
        });
        CinemaRoomDto dto = CinemaRoomDto.builder()
                .theaterId(1L).name("Phòng 1").totalRows(8).totalCols(9).layout(null).build();
        CinemaRoomDto result = service.createRoom(dto);
        assertNotNull(result.getLayout());
        assertTrue(result.getLayout().contains("\"cells\""));
    }

    @Test
    void rejectsDuplicateNormalizedRoomName() {
        Theater theater = new Theater();
        theater.setId(1L);
        CinemaRoom existing = new CinemaRoom();
        existing.setId(3L);
        existing.setName("Phòng  VIP");
        existing.setTheater(theater);
        when(theaters.findById(1L)).thenReturn(Optional.of(theater));
        when(rooms.findByTheaterId(1L)).thenReturn(List.of(existing));
        CinemaRoomDto dto = CinemaRoomDto.builder().theaterId(1L).name("  Phòng   VIP ").totalRows(5).totalCols(8).build();
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.createRoom(dto));
        assertTrue(error.getMessage().contains("409"));
    }

    @Test
    void deleteRoomReportsLinkedShowtimeCount() {
        when(rooms.existsById(2L)).thenReturn(true);
        when(showtimes.findByRoomId(2L)).thenReturn(List.of(new Showtime(), new Showtime()));
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.deleteRoom(2L));
        assertTrue(error.getMessage().contains("2 suất"));
        verify(rooms, never()).deleteById(2L);
    }

    @Test
    void rejectsBlockingOccupiedSeat() {
        CinemaRoom room = new CinemaRoom();
        room.setId(2L);
        room.setName("Phòng 1");
        room.setTotalRows(5);
        room.setTotalCols(8);
        room.setLayout("{\"cells\":[{\"row\":1,\"col\":1,\"aisle\":false,\"seatType\":\"NORMAL\",\"blocked\":false,\"coupleId\":null}]}");
        Showtime showtime = new Showtime();
        showtime.setId(10L);
        Seat seat = new Seat();
        seat.setSeatNumber("A1");
        seat.setStatus(Seat.SeatStatus.OCCUPIED);
        when(rooms.findById(2L)).thenReturn(Optional.of(room));
        when(showtimes.findByRoomId(2L)).thenReturn(List.of(showtime));
        when(seats.findByShowtimeId(10L)).thenReturn(List.of(seat));
        RuntimeException error = assertThrows(RuntimeException.class,
                () -> service.setSeatBlocked(2L, "A1", true));
        assertTrue(error.getMessage().contains("409"));
    }

    @Test
    void countsOnlyRealSeatsAndCountsCoupleAsOne() {
        Theater theater = new Theater();
        theater.setId(1L);
        CinemaRoom room = new CinemaRoom();
        room.setId(2L);
        room.setTheater(theater);
        room.setName("Phòng 1");
        room.setTotalRows(2);
        room.setTotalCols(4);
        room.setLayout("{\"cells\":[{\"row\":1,\"col\":1,\"aisle\":true,\"seatType\":\"NORMAL\",\"blocked\":false,\"coupleId\":null},{\"row\":1,\"col\":3,\"aisle\":false,\"seatType\":\"COUPLE\",\"blocked\":false,\"coupleId\":\"c1\"},{\"row\":1,\"col\":4,\"aisle\":false,\"seatType\":\"COUPLE\",\"blocked\":false,\"coupleId\":\"c1\"}]}");
        when(rooms.findById(2L)).thenReturn(Optional.of(room));
        CinemaRoomDto dto = service.getRoomById(2L);
        assertEquals(6, dto.getTotalSeats());
    }

    @Test
    void rejectsCoupleCellsAcrossRows() {
        CinemaRoomDto dto = CinemaRoomDto.builder()
                .theaterId(1L).name("Phòng A").totalRows(2).totalCols(4)
                .layout("{\"cells\":[{\"row\":1,\"col\":1,\"aisle\":false,\"seatType\":\"COUPLE\",\"blocked\":false,\"coupleId\":\"c1\"},{\"row\":2,\"col\":2,\"aisle\":false,\"seatType\":\"COUPLE\",\"blocked\":false,\"coupleId\":\"c1\"}]}")
                .build();
        Theater theater = new Theater();
        theater.setId(1L);
        when(theaters.findById(1L)).thenReturn(Optional.of(theater));
        RuntimeException error = assertThrows(RuntimeException.class, () -> service.createRoom(dto));
        assertTrue(error.getMessage().contains("liền kề"));
    }

    @Test
    void hiddenCellsAreExcludedFromActualSeatCount() {
        Theater theater = new Theater();
        theater.setId(1L);
        CinemaRoom room = new CinemaRoom();
        room.setId(2L);
        room.setTheater(theater);
        room.setName("Phòng 1");
        room.setTotalRows(1);
        room.setTotalCols(3);
        room.setLayout("{\"cells\":[{\"row\":1,\"col\":1,\"hidden\":true,\"aisle\":false,\"blocked\":false,\"seatType\":\"NORMAL\",\"coupleId\":null}]}");
        when(rooms.findById(2L)).thenReturn(Optional.of(room));
        assertEquals(2, service.getRoomById(2L).getTotalSeats());
    }
}
