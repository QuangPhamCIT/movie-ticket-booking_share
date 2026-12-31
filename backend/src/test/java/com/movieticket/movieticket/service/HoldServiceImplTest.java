package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.*;
import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.repository.*;
import com.movieticket.movieticket.service.impl.HoldServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HoldServiceImplTest {
    @Mock HoldRepository holds;
    @Mock SeatRepository seats;
    @Mock ShowtimeRepository showtimes;
    @Mock UserRepository users;
    @Mock SystemSettingService settings;
    @Mock PricingService pricing;
    HoldServiceImpl service;
    User user;
    Showtime showtime;
    Seat seat;
    HoldRequest request;

    @BeforeEach
    void setUp() {
        service = new HoldServiceImpl(holds, seats, showtimes, users, settings, pricing);
        user = new User();
        user.setId(1L);
        MembershipTier tier = new MembershipTier();
        tier.setPointMultiplierX10(10);
        user.setTier(tier);
        showtime = new Showtime();
        showtime.setId(2L);
        showtime.setShowDate(LocalDate.now().plusDays(1));
        showtime.setShowTime(LocalTime.NOON);
        seat = new Seat();
        seat.setSeatNumber("A1");
        seat.setShowtime(showtime);
        request = new HoldRequest();
        request.setSeatNumbers(List.of("A1"));
    }

    @Test
    void doesNotExtendExistingOwnHold() {
        createSetup();
        seat.setStatus(Seat.SeatStatus.HELD);
        seat.setHeldByUserId(user.getId());
        seat.setHoldId("my-hold");
        seat.setHoldExpiresAt(LocalDateTime.now().plusMinutes(1));
        BookingFlowException error = assertThrows(BookingFlowException.class,
                () -> service.create(2L, request, "user"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals(List.of("A1"), error.getConflictingSeats());
        assertEquals("my-hold", seat.getHoldId());
        verify(holds, never()).save(any(Hold.class));
    }

    @Test
    void rejectsBlockedSeat() {
        createSetup();
        seat.setStatus(Seat.SeatStatus.BLOCKED);
        BookingFlowException error = assertThrows(BookingFlowException.class,
                () -> service.create(2L, request, "user"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals(List.of("A1"), error.getConflictingSeats());
        verify(holds, never()).save(any(Hold.class));
    }

    void setting(String key, String value) {
        SystemSetting setting = new SystemSetting();
        setting.setSettingValue(value);
        when(settings.getSettingByKey(key)).thenReturn(setting);
    }

    @Test
    void releaseIsIdempotentForAlreadyReleasedHold() {
        Hold hold = new Hold();
        hold.setShowtime(showtime);
        hold.setStatus(Hold.HoldStatus.RELEASED);
        hold.setSeatNumbers(List.of("A1"));
        hold.setUser(user);
        when(holds.findById("hold")).thenReturn(Optional.of(hold));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(holds.lockById("hold")).thenReturn(Optional.of(hold));
        when(users.findByUsername("user")).thenReturn(Optional.of(user));
        assertDoesNotThrow(() -> service.release("hold", "user"));
        verifyNoInteractions(seats);
    }

    @Test
    void releasingExpiredActiveHoldMarksItExpiredAndIsSuccessful() {
        Hold hold = new Hold();
        hold.setId("hold");
        hold.setShowtime(showtime);
        hold.setStatus(Hold.HoldStatus.ACTIVE);
        hold.setSeatNumbers(List.of("A1"));
        hold.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        hold.setUser(user);
        seat.setStatus(Seat.SeatStatus.HELD);
        seat.setHoldId("hold");
        when(holds.findById("hold")).thenReturn(Optional.of(hold));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(holds.lockById("hold")).thenReturn(Optional.of(hold));
        when(users.findByUsername("user")).thenReturn(Optional.of(user));
        when(seats.lockSeats(2L, List.of("A1"))).thenReturn(List.of(seat));
        assertDoesNotThrow(() -> service.release("hold", "user"));
        assertEquals(Hold.HoldStatus.EXPIRED, hold.getStatus());
        assertEquals(Seat.SeatStatus.AVAILABLE, seat.getStatus());
    }

    void createSetup() {
        setting("MAX_TICKETS_PER_BOOKING", "2");
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(seats.lockSeats(2L, List.of("A1"))).thenReturn(List.of(seat));
    }

    @Test
    void rejectsQuoteAfterSalesClose() {
        LocalDateTime start = LocalDateTime.now().plusMinutes(10);
        showtime.setShowDate(start.toLocalDate());
        showtime.setShowTime(start.toLocalTime());
        showtime.setEndTime(start.plusMinutes(90).toLocalTime());
        QuoteItem item = new QuoteItem();
        item.setSeatNumber("A1");
        QuoteRequest quote = new QuoteRequest();
        quote.setItems(List.of(item));
        when(showtimes.findById(2L)).thenReturn(Optional.of(showtime));
        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> service.quote(2L, quote, "user")).getStatus());
        verifyNoInteractions(pricing);
    }

    @Test
    void holdsAvailableSeat() {
        createSetup();
        setting("HOLD_TTL_MINUTES", "10");
        HoldResponse result = service.create(2L, request, "user");
        assertNotNull(result.holdId());
        assertEquals(Seat.SeatStatus.HELD, seat.getStatus());
        assertEquals(result.holdId(), seat.getHoldId());
        assertEquals(user.getId(), seat.getHeldByUserId());
        verify(holds).save(any(Hold.class));
    }

    @Test
    void closesHoldAtSalesCutoff() {
        LocalDateTime start = LocalDateTime.now().plusMinutes(20).withNano(0);
        showtime.setShowDate(start.toLocalDate());
        showtime.setShowTime(start.toLocalTime());
        createSetup();
        setting("HOLD_TTL_MINUTES", "10");
        service.create(2L, request, "user");
        verify(holds).save(argThat(hold -> hold.getExpiresAt().equals(start.minusMinutes(15))));
    }

    @Test
    void rejectsHoldAfterSalesCutoff() {
        LocalDateTime start = LocalDateTime.now().plusMinutes(10);
        showtime.setShowDate(start.toLocalDate());
        showtime.setShowTime(start.toLocalTime());
        Movie movie = new Movie();
        movie.setDuration(120);
        showtime.setMovie(movie);
        setting("MAX_TICKETS_PER_BOOKING", "2");
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> service.create(2L, request, "user")).getStatus());
        verifyNoInteractions(seats);
    }

    @Test
    void releasesActiveHoldsWhenShowtimeIsCancelled() {
        Hold hold = new Hold();
        hold.setId("hold");
        hold.setShowtime(showtime);
        hold.setSeatNumbers(List.of("A1"));
        seat.setStatus(Seat.SeatStatus.HELD);
        seat.setHoldId("hold");
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(holds.findByShowtimeId(2L)).thenReturn(List.of(hold));
        when(holds.lockById("hold")).thenReturn(Optional.of(hold));
        when(seats.lockSeats(2L, List.of("A1"))).thenReturn(List.of(seat));
        service.releaseAllForShowtime(2L);
        assertEquals(Hold.HoldStatus.RELEASED, hold.getStatus());
        assertEquals(Seat.SeatStatus.AVAILABLE, seat.getStatus());
        assertNull(seat.getHoldId());
    }

    @Test
    void rejectsSeatAlreadyHeld() {
        createSetup();
        seat.setStatus(Seat.SeatStatus.HELD);
        seat.setHoldExpiresAt(LocalDateTime.now().plusMinutes(1));
        BookingFlowException error = assertThrows(BookingFlowException.class, () -> service.create(2L, request, "user"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals(List.of("A1"), error.getConflictingSeats());
    }

    @Test
    void rejectsTooManySeats() {
        setting("MAX_TICKETS_PER_BOOKING", "10");
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        request.setSeatNumbers(java.util.stream.IntStream.rangeClosed(1, 11)
                .mapToObj(i -> "A" + i).toList());
        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(BookingFlowException.class, () -> service.create(2L, request, "user")).getStatus());
        verifyNoInteractions(seats);
    }

    @Test
    void adminCanHoldMoreThanTenAvailableSeats() {
        user.setRole(User.Role.ADMIN);
        user.setTier(null);
        List<String> numbers = java.util.stream.IntStream.rangeClosed(1, 11)
                .mapToObj(i -> "A" + i).toList();
        List<Seat> selected = numbers.stream().map(number -> {
            Seat available = new Seat();
            available.setSeatNumber(number);
            available.setShowtime(showtime);
            return available;
        }).toList();
        request.setSeatNumbers(numbers);
        when(users.lockByUsername("admin")).thenReturn(Optional.of(user));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(seats.lockSeats(2L, numbers)).thenReturn(selected);
        setting("HOLD_TTL_MINUTES", "10");

        HoldResponse result = service.create(2L, request, "admin");

        assertEquals(numbers, result.seatNumbers());
        assertTrue(selected.stream().allMatch(s -> s.getStatus() == Seat.SeatStatus.HELD
                && result.holdId().equals(s.getHoldId())));
        verify(holds).save(argThat(h -> h.getMembershipDiscountPercent().signum() == 0
                && h.getPointMultiplierX10() == 0));
        verify(pricing).snapshot(eq(showtime), eq(selected), eq(java.math.BigDecimal.ZERO));
        verify(settings, never()).getSettingByKey("MAX_TICKETS_PER_BOOKING");
    }

    @Test
    void rejectsAdminQuoteForOldDiscountedHold() {
        user.setRole(User.Role.ADMIN);
        Hold hold = new Hold();
        hold.setUser(user);
        hold.setShowtime(showtime);
        hold.setSeatNumbers(List.of("A1"));
        hold.setExpiresAt(LocalDateTime.now().plusMinutes(5));
        hold.setMembershipDiscountPercent(java.math.BigDecimal.TEN);
        QuoteItem item = new QuoteItem();
        item.setSeatNumber("A1");
        QuoteRequest quote = new QuoteRequest();
        quote.setHoldId("old");
        quote.setItems(List.of(item));
        when(showtimes.findById(2L)).thenReturn(Optional.of(showtime));
        when(seats.findByShowtimeId(2L)).thenReturn(List.of(seat));
        when(users.findByUsername("admin")).thenReturn(Optional.of(user));
        when(holds.findById("old")).thenReturn(Optional.of(hold));

        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> service.quote(2L, quote, "admin")).getStatus());
        verifyNoInteractions(pricing);
    }

    @Test
    void userCanHoldExactlyTheConfiguredLimit() {
        List<String> numbers = java.util.stream.IntStream.rangeClosed(1, 10)
                .mapToObj(i -> "A" + i).toList();
        List<Seat> selected = numbers.stream().map(number -> {
            Seat available = new Seat();
            available.setSeatNumber(number);
            return available;
        }).toList();
        request.setSeatNumbers(numbers);
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(seats.lockSeats(2L, numbers)).thenReturn(selected);
        setting("MAX_TICKETS_PER_BOOKING", "10");
        setting("HOLD_TTL_MINUTES", "10");

        assertEquals(numbers, service.create(2L, request, "user").seatNumbers());
    }

    @Test
    void canHoldExpiredSeatAgain() {
        createSetup();
        setting("HOLD_TTL_MINUTES", "10");
        seat.setStatus(Seat.SeatStatus.HELD);
        seat.setHoldId("old");
        seat.setHoldExpiresAt(LocalDateTime.now().minusMinutes(1));
        HoldResponse result = service.create(2L, request, "user");
        assertEquals(result.holdId(), seat.getHoldId());
        assertNotEquals("old", seat.getHoldId());
    }

    @Test
    void rejectsReleaseByAnotherUser() {
        Hold hold = new Hold();
        hold.setShowtime(showtime);
        User owner = new User();
        owner.setId(99L);
        hold.setUser(owner);
        when(holds.findById("hold")).thenReturn(Optional.of(hold));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(holds.lockById("hold")).thenReturn(Optional.of(hold));
        when(users.findByUsername("user")).thenReturn(Optional.of(user));
        assertEquals(HttpStatus.FORBIDDEN,
                assertThrows(BookingFlowException.class, () -> service.release("hold", "user")).getStatus());
        verifyNoInteractions(seats);
    }

    @Test
    void expiringOldHoldDoesNotReleaseReassignedSeat() {
        Hold hold = new Hold();
        hold.setId("old");
        hold.setShowtime(showtime);
        hold.setSeatNumbers(List.of("A1"));
        hold.setExpiresAt(LocalDateTime.now().minusMinutes(1));
        seat.setStatus(Seat.SeatStatus.HELD);
        seat.setHoldId("new");
        when(holds.findById("old")).thenReturn(Optional.of(hold));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(holds.lockById("old")).thenReturn(Optional.of(hold));
        when(seats.lockSeats(2L, List.of("A1"))).thenReturn(List.of(seat));
        service.expire("old");
        assertEquals(Hold.HoldStatus.EXPIRED, hold.getStatus());
        assertEquals(Seat.SeatStatus.HELD, seat.getStatus());
        assertEquals("new", seat.getHoldId());
    }
}
