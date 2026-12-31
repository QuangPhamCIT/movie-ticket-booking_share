package com.movieticket.movieticket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movieticket.movieticket.dto.*;
import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.repository.*;
import com.movieticket.movieticket.service.impl.BookingServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BookingHoldTest {
    @Test
    void rejectsBookingAfterSalesCutoff() {
        BookingRepository bookings = mock(BookingRepository.class);
        UserRepository users = mock(UserRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        SeatRepository seats = mock(SeatRepository.class);
        SystemSettingService settings = mock(SystemSettingService.class);
        BookingServiceImpl service = new BookingServiceImpl(bookings, users, showtimes, seats,
                mock(PaymentHistoryRepository.class), mock(WalletService.class), settings,
                new ObjectMapper(), mock(HoldRepository.class), mock(PricingService.class),
                mock(MembershipTierRepository.class), mock(PointTransactionRepository.class));
        User user = new User();
        Showtime showtime = new Showtime();
        LocalDateTime start = LocalDateTime.now().plusMinutes(10);
        showtime.setShowDate(start.toLocalDate());
        showtime.setShowTime(start.toLocalTime());
        Movie movie = new Movie();
        movie.setDuration(120);
        showtime.setMovie(movie);
        BookingRequest request = new BookingRequest();
        request.setShowtimeId(2L);
        request.setSeats(List.of("A1"));
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(settings.getIntegerSetting("MAX_TICKETS_PER_BOOKING", 10)).thenReturn(10);
        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> service.createBooking(request, "user")).getStatus());
        verifyNoInteractions(seats);
    }

    @Test
    void expiredHoldReturnsConflict() {
        BookingRepository bookings = mock(BookingRepository.class);
        UserRepository users = mock(UserRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        SeatRepository seats = mock(SeatRepository.class);
        HoldRepository holds = mock(HoldRepository.class);
        SystemSettingService settings = mock(SystemSettingService.class);
        BookingServiceImpl service = new BookingServiceImpl(bookings, users, showtimes, seats,
                mock(PaymentHistoryRepository.class), mock(WalletService.class), settings,
                new ObjectMapper(), holds, mock(PricingService.class),
                mock(MembershipTierRepository.class), mock(PointTransactionRepository.class));
        User user = new User();
        user.setId(1L);
        Showtime showtime = new Showtime();
        showtime.setId(2L);
        Hold hold = new Hold();
        hold.setUser(user);
        hold.setShowtime(showtime);
        hold.setExpiresAt(LocalDateTime.now().minusSeconds(1));
        BookingRequest request = new BookingRequest();
        request.setShowtimeId(2L);
        request.setSeats(List.of("A1"));
        request.setHoldId("expired");
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(settings.getIntegerSetting("MAX_TICKETS_PER_BOOKING", 10)).thenReturn(10);
        when(holds.lockById("expired")).thenReturn(Optional.of(hold));
        BookingFlowException error = assertThrows(BookingFlowException.class, () -> service.createBooking(request, "user"));
        assertEquals(HttpStatus.CONFLICT, error.getStatus());
        assertEquals("Hết thời gian giữ chỗ, vui lòng chọn lại", error.getMessage());
        verifyNoInteractions(seats);
    }

    @ParameterizedTest
    @CsvSource({"1,wallet", "11,wallet", "1,qr", "11,qr"})
    void confirmsHeldSeatsAndUsesQuotedPrice(int seatCount, String paymentMethod) {
        BookingRepository bookings = mock(BookingRepository.class);
        UserRepository users = mock(UserRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        SeatRepository seats = mock(SeatRepository.class);
        HoldRepository holds = mock(HoldRepository.class);
        SystemSettingService settings = mock(SystemSettingService.class);
        PricingService pricing = mock(PricingService.class);
        MembershipTierRepository tiers = mock(MembershipTierRepository.class);
        PointTransactionRepository points = mock(PointTransactionRepository.class);
        PaymentHistoryRepository paymentHistory = mock(PaymentHistoryRepository.class);
        WalletService wallet = mock(WalletService.class);
        BookingServiceImpl service = new BookingServiceImpl(bookings, users, showtimes, seats,
                paymentHistory, wallet, settings,
                new ObjectMapper(), holds, pricing, tiers, points);
        User user = new User();
        user.setId(1L);
        user.setUsername("user");
        user.setRole(seatCount > 10 ? User.Role.ADMIN : User.Role.USER);
        user.setMembershipLevel(User.MembershipLevel.NORMAL);
        user.setPoints(27);
        user.setRewardPoints(27);
        user.setTotalSpending(new BigDecimal("20000"));
        MembershipTier tier = new MembershipTier();
        tier.setName("MEMBER");
        tier.setMinSpending(BigDecimal.ZERO);
        tier.setPointMultiplierX10(10);
        user.setTier(tier);
        user.setAccountBalance(new BigDecimal("1000000"));
        Movie movie = new Movie();
        movie.setId(3L);
        movie.setTitle("Phim");
        Theater theater = new Theater();
        theater.setId(4L);
        theater.setName("Rạp");
        Showtime showtime = new Showtime();
        showtime.setId(2L);
        showtime.setMovie(movie);
        showtime.setTheater(theater);
        showtime.setShowDate(LocalDate.now().plusDays(10));
        showtime.setShowTime(LocalTime.NOON);
        showtime.setAvailableSeats(20);
        List<String> numbers = java.util.stream.IntStream.rangeClosed(1, seatCount)
                .mapToObj(i -> "A" + i).toList();
        List<Seat> heldSeats = numbers.stream().map(number -> {
            Seat seat = new Seat();
            seat.setSeatNumber(number);
            seat.setStatus(Seat.SeatStatus.HELD);
            seat.setHoldId("hold");
            seat.setHeldByUserId(1L);
            seat.setHoldExpiresAt(LocalDateTime.now().plusMinutes(5));
            return seat;
        }).toList();
        Hold hold = new Hold();
        hold.setId("hold");
        hold.setUser(user);
        hold.setShowtime(showtime);
        hold.setSeatNumbers(numbers);
        hold.setExpiresAt(LocalDateTime.now().plusMinutes(5));
        hold.setMembershipDiscountPercent(BigDecimal.ZERO);
        hold.setPointMultiplierX10(10);
        hold.setPriceSnapshot("snapshot");
        List<QuoteItem> items = numbers.stream().map(number -> {
            QuoteItem item = new QuoteItem();
            item.setSeatNumber(number);
            item.setTicketType(TicketType.CHILD);
            return item;
        }).toList();
        List<QuoteResponse.Line> lines = numbers.stream().map(number -> new QuoteResponse.Line(number, SeatType.NORMAL,
                TicketType.CHILD, new BigDecimal("85000"), new BigDecimal("34000"), BigDecimal.ZERO,
                BigDecimal.ZERO, new BigDecimal("51000"))).toList();
        BigDecimal total = BigDecimal.valueOf(51000L * seatCount);
        QuoteResponse quote = new QuoteResponse(lines, total, BigDecimal.valueOf(34000L * seatCount));
        BookingRequest request = new BookingRequest();
        request.setShowtimeId(2L);
        request.setHoldId("hold");
        request.setItems(items);
        request.setPaymentMethod(paymentMethod);
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(holds.lockById("hold")).thenReturn(Optional.of(hold));
        when(seats.lockSeats(2L, numbers)).thenReturn(heldSeats);
        when(pricing.quoteSnapshot("snapshot", items)).thenReturn(quote);
        when(tiers.findFirstByMinSpendingLessThanEqualOrderByMinSpendingDesc(any())).thenReturn(Optional.of(tier));
        when(settings.getIntegerSetting(anyString(), anyInt())).thenAnswer(invocation -> invocation.getArgument(1));
        when(bookings.save(any(Booking.class))).thenAnswer(invocation -> {
            Booking booking = invocation.getArgument(0);
            booking.setId(9L);
            booking.setCreatedAt(LocalDateTime.now());
            return booking;
        });

        BookingDto result = service.createBooking(request, "user");

        assertEquals(0, total.compareTo(result.getTotalPrice()));
        BigDecimal expectedBalance = paymentMethod.equals("wallet")
                ? new BigDecimal("1000000").subtract(total) : new BigDecimal("1000000");
        assertEquals(0, expectedBalance.compareTo(user.getAccountBalance()));
        if (paymentMethod.equals("qr")) {
            verify(paymentHistory).save(argThat(payment -> payment.getPaymentMethod().equals("Chuyển khoản QR (giả lập)")));
            verify(wallet).createExternalPaymentTransaction(1L, 9L, total, "Chuyển khoản QR (giả lập)");
            verify(wallet, never()).createBookingPaymentTransaction(anyLong(), anyLong(), any(), anyString());
        }
        if (seatCount > 10) {
            assertEquals(0, result.getPointsEarned());
            assertEquals(27, user.getRewardPoints());
            assertEquals(27, user.getPoints());
            assertEquals(0, new BigDecimal("20000").compareTo(user.getTotalSpending()));
            assertSame(tier, user.getTier());
            verifyNoInteractions(points, tiers);
        } else {
            assertEquals(5, result.getPointsEarned());
            assertEquals(32, user.getRewardPoints());
            verify(points).save(any(PointTransaction.class));
        }
        assertEquals(Hold.HoldStatus.CONFIRMED, hold.getStatus());
        assertTrue(heldSeats.stream().allMatch(seat -> seat.getStatus() == Seat.SeatStatus.OCCUPIED
                && seat.getHoldId() == null && seat.getHoldExpiresAt() == null));
        verify(bookings).save(argThat(booking -> booking.getTicketTypes().contains("CHILD")));
    }

    @Test
    void adminCannotRedeemExistingPoints() {
        UserRepository users = mock(UserRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        BookingServiceImpl service = new BookingServiceImpl(mock(BookingRepository.class), users, showtimes,
                mock(SeatRepository.class), mock(PaymentHistoryRepository.class), mock(WalletService.class),
                mock(SystemSettingService.class), new ObjectMapper(), mock(HoldRepository.class),
                mock(PricingService.class), mock(MembershipTierRepository.class), mock(PointTransactionRepository.class));
        User admin = new User();
        admin.setRole(User.Role.ADMIN);
        admin.setRewardPoints(100);
        when(users.lockByUsername("admin")).thenReturn(Optional.of(admin));
        BookingRequest request = new BookingRequest();
        request.setPointsRedeemed(BigDecimal.TEN);

        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BookingFlowException.class,
                () -> service.createBooking(request, "admin")).getStatus());
        assertEquals(100, admin.getRewardPoints());
        verifyNoInteractions(showtimes);
    }

    @Test
    void rejectsAdminBookingFromOldDiscountedHold() {
        UserRepository users = mock(UserRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        HoldRepository holds = mock(HoldRepository.class);
        SeatRepository seats = mock(SeatRepository.class);
        BookingServiceImpl service = new BookingServiceImpl(mock(BookingRepository.class), users, showtimes, seats,
                mock(PaymentHistoryRepository.class), mock(WalletService.class), mock(SystemSettingService.class),
                new ObjectMapper(), holds, mock(PricingService.class), mock(MembershipTierRepository.class),
                mock(PointTransactionRepository.class));
        User admin = new User();
        admin.setId(1L);
        admin.setRole(User.Role.ADMIN);
        Showtime showtime = new Showtime();
        showtime.setId(2L);
        Hold hold = new Hold();
        hold.setUser(admin);
        hold.setShowtime(showtime);
        hold.setExpiresAt(LocalDateTime.now().plusMinutes(5));
        hold.setMembershipDiscountPercent(BigDecimal.TEN);
        BookingRequest request = new BookingRequest();
        request.setShowtimeId(2L);
        request.setHoldId("old");
        request.setSeats(List.of("A1"));
        when(users.lockByUsername("admin")).thenReturn(Optional.of(admin));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        when(holds.lockById("old")).thenReturn(Optional.of(hold));

        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> service.createBooking(request, "admin")).getStatus());
        verifyNoInteractions(seats);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void userCannotBookMoreThanConfiguredLimit(boolean withHold) {
        BookingRepository bookings = mock(BookingRepository.class);
        UserRepository users = mock(UserRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        SystemSettingService settings = mock(SystemSettingService.class);
        BookingServiceImpl service = new BookingServiceImpl(bookings, users, showtimes, mock(SeatRepository.class),
                mock(PaymentHistoryRepository.class), mock(WalletService.class), settings,
                new ObjectMapper(), mock(HoldRepository.class), mock(PricingService.class),
                mock(MembershipTierRepository.class), mock(PointTransactionRepository.class));
        User user = new User();
        when(users.lockByUsername("user")).thenReturn(Optional.of(user));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(new Showtime()));
        when(settings.getIntegerSetting("MAX_TICKETS_PER_BOOKING", 10)).thenReturn(10);
        BookingRequest request = new BookingRequest();
        request.setShowtimeId(2L);
        request.setSeats(java.util.stream.IntStream.rangeClosed(1, 11).mapToObj(i -> "A" + i).toList());
        if (withHold) request.setHoldId("hold");
        assertTrue(assertThrows(RuntimeException.class, () -> service.createBooking(request, "user"))
                .getMessage().contains("tối đa 10"));
        verifyNoInteractions(bookings);
    }

    @Test
    void legacyAdminBookingStillValidatesSeatsBeyondConfiguredLimit() {
        UserRepository users = mock(UserRepository.class);
        ShowtimeRepository showtimes = mock(ShowtimeRepository.class);
        SeatRepository seats = mock(SeatRepository.class);
        SystemSettingService settings = mock(SystemSettingService.class);
        BookingServiceImpl service = new BookingServiceImpl(mock(BookingRepository.class), users, showtimes, seats,
                mock(PaymentHistoryRepository.class), mock(WalletService.class), settings,
                new ObjectMapper(), mock(HoldRepository.class), mock(PricingService.class),
                mock(MembershipTierRepository.class), mock(PointTransactionRepository.class));
        User admin = new User();
        admin.setRole(User.Role.ADMIN);
        Showtime showtime = new Showtime();
        showtime.setId(2L);
        showtime.setShowDate(LocalDate.now().plusDays(1));
        showtime.setShowTime(LocalTime.NOON);
        when(users.lockByUsername("admin")).thenReturn(Optional.of(admin));
        when(showtimes.lockById(2L)).thenReturn(Optional.of(showtime));
        BookingRequest request = new BookingRequest();
        request.setShowtimeId(2L);
        List<String> numbers = java.util.stream.IntStream.rangeClosed(1, 11).mapToObj(i -> "A" + i).toList();
        request.setSeats(numbers);

        BookingFlowException error = assertThrows(BookingFlowException.class,
                () -> service.createBooking(request, "admin"));
        assertEquals(HttpStatus.BAD_REQUEST, error.getStatus());
        assertTrue(error.getMessage().contains("không thuộc suất chiếu"));
        verify(seats).lockSeats(2L, numbers);
        verify(settings, never()).getIntegerSetting("MAX_TICKETS_PER_BOOKING", 10);
    }
}
