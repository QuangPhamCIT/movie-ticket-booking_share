package com.movieticket.movieticket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.repository.*;
import com.movieticket.movieticket.service.impl.BookingServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MembershipCancellationTest {
    private final BookingRepository bookings = mock(BookingRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
    private final SeatRepository seats = mock(SeatRepository.class);
    private final PointTransactionRepository points = mock(PointTransactionRepository.class);
    private final SystemSettingService settings = mock(SystemSettingService.class);
    private final WalletService wallet = mock(WalletService.class);
    private final BookingServiceImpl service = new BookingServiceImpl(bookings, users, showtimes, seats,
            mock(PaymentHistoryRepository.class), wallet, settings, new ObjectMapper(),
            mock(HoldRepository.class), mock(PricingService.class), mock(MembershipTierRepository.class), points);
    private User user;
    private Booking booking;
    private Showtime showtime;
    private Seat seat;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setRewardPoints(12);
        user.setAccountBalance(BigDecimal.ZERO);
        showtime = new Showtime();
        showtime.setId(4L);
        showtime.setAvailableSeats(5);
        Movie movie = new Movie();
        movie.setTitle("Film");
        booking = new Booking();
        booking.setId(7L);
        booking.setUser(user);
        booking.setMovie(movie);
        booking.setShowtime(showtime);
        booking.setShowDate(LocalDate.now().plusDays(4));
        booking.setShowTime(LocalTime.NOON);
        booking.setSeats("[\"A1\"]");
        booking.setTotalAmount(new BigDecimal("61500"));
        booking.setTicketCode("TEST");
        seat = new Seat();
        seat.setSeatNumber("A1");
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        when(bookings.lockById(7L)).thenReturn(Optional.of(booking));
        SystemSetting hours = new SystemSetting();
        hours.setSettingValue("48");
        when(settings.getSettingByKey("MIN_HOURS_BEFORE_CANCEL")).thenReturn(hours);
    }

    private PointTransaction transaction(PointTransaction.Type type, int value) {
        PointTransaction transaction = new PointTransaction();
        transaction.setType(type);
        transaction.setPoints(value);
        return transaction;
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void restoresRedeemedPointsRevokesEarnedPointsAndRefundsActualPayment(boolean admin) {
        if (admin) user.setRole(User.Role.ADMIN);
        when(points.findByBookingIdAndType(7L, PointTransaction.Type.REDEEM))
                .thenReturn(Optional.of(transaction(PointTransaction.Type.REDEEM, -30)));
        when(points.findByBookingIdAndType(7L, PointTransaction.Type.EARN))
                .thenReturn(Optional.of(transaction(PointTransaction.Type.EARN, 12)));
        SystemSetting refundPercent = new SystemSetting();
        refundPercent.setSettingValue("80");
        when(settings.getSettingByKey("REFUND_PERCENTAGE")).thenReturn(refundPercent);
        when(showtimes.lockById(4L)).thenReturn(Optional.of(showtime));
        when(seats.lockSeats(4L, List.of("A1"))).thenReturn(List.of(seat));

        service.cancelBooking(7L, "user");

        assertEquals(30, user.getRewardPoints());
        assertEquals(0, new BigDecimal("49200").compareTo(user.getAccountBalance()));
        assertEquals(Booking.BookingStatus.CANCELLED, booking.getStatus());
        assertEquals(6, showtime.getAvailableSeats());
        assertEquals(Seat.SeatStatus.AVAILABLE, seat.getStatus());
        verify(points, times(2)).save(argThat(t -> t.getType() == PointTransaction.Type.REFUND));
        verify(wallet).createRefundTransaction(eq(1L), eq(7L), eq(new BigDecimal("49200")), anyString());
    }

    @Test
    void adminCancellationWithoutPointsPreservesExistingBalances() {
        user.setRole(User.Role.ADMIN);
        user.setPoints(42);
        SystemSetting refundPercent = new SystemSetting();
        refundPercent.setSettingValue("80");
        when(settings.getSettingByKey("REFUND_PERCENTAGE")).thenReturn(refundPercent);
        when(showtimes.lockById(4L)).thenReturn(Optional.of(showtime));
        when(seats.lockSeats(4L, List.of("A1"))).thenReturn(List.of(seat));

        service.cancelBooking(7L, "user");

        assertEquals(12, user.getRewardPoints());
        assertEquals(42, user.getPoints());
        verify(points, never()).save(any());
    }

    @Test
    void blocksCancellationWithoutEnoughPointsBeforeWriting() {
        user.setRewardPoints(3);
        when(points.findByBookingIdAndType(7L, PointTransaction.Type.EARN))
                .thenReturn(Optional.of(transaction(PointTransaction.Type.EARN, 15)));

        BookingFlowException error = assertThrows(BookingFlowException.class,
                () -> service.cancelBooking(7L, "user"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals(Booking.BookingStatus.PURCHASED, booking.getStatus());
        verify(points, never()).save(any());
        verifyNoInteractions(wallet, seats);
    }

    @Test
    void rejectsSecondCancellationBeforeAnyRefund() {
        booking.setStatus(Booking.BookingStatus.CANCELLED);
        BookingFlowException error = assertThrows(BookingFlowException.class,
                () -> service.cancelBooking(7L, "user"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        verifyNoInteractions(points, wallet, seats);
    }
}
