package com.movieticket.movieticket.service;

import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.service.impl.PricingServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class PricingServiceImplTest {
    private PricingServiceImpl pricing;
    private Showtime showtime;
    private final Map<String, String> values = Map.of(
            "SEAT_MULTIPLIER_NORMAL", "1.0", "SEAT_MULTIPLIER_VIP", "1.3", "SEAT_MULTIPLIER_COUPLE", "1.8",
            "TICKET_DISCOUNT_ADULT", "0", "TICKET_DISCOUNT_CHILD", "40",
            "TICKET_DISCOUNT_STUDENT", "20", "TICKET_DISCOUNT_SENIOR", "30",
            "MAX_TOTAL_DISCOUNT_PERCENT", "50");

    @BeforeEach
    void setUp() {
        SystemSettingService settings = mock(SystemSettingService.class);
        when(settings.getSettingByKey(anyString())).thenAnswer(invocation -> {
            SystemSetting setting = new SystemSetting();
            setting.setSettingValue(values.get(invocation.getArgument(0)));
            return setting;
        });
        pricing = new PricingServiceImpl(settings, new com.fasterxml.jackson.databind.ObjectMapper());
        showtime = new Showtime();
        showtime.setPrice(new BigDecimal("85000"));
    }

    static Stream<Arguments> matrix() {
        return Stream.of(SeatType.values()).flatMap(seat ->
                Stream.of(TicketType.values()).flatMap(ticket ->
                        Stream.of(User.MembershipLevel.values())
                                .filter(level -> seat != SeatType.COUPLE || ticket == TicketType.ADULT)
                                .map(level -> Arguments.of(seat, ticket, level))));
    }

    @ParameterizedTest
    @MethodSource("matrix")
    void calculatesAllCombinations(SeatType seat, TicketType ticket, User.MembershipLevel level) {
        User user = new User();
        user.setMembershipLevel(level);
        MembershipTier tier = new MembershipTier();
        int memberPercent = switch (level) { case NORMAL -> 0; case SILVER -> 3; case GOLD -> 5; case PLATINUM -> 10; };
        tier.setDiscountPercent(memberPercent);
        user.setTier(tier);
        int multiplier = switch (seat) { case NORMAL -> 10; case VIP -> 13; case COUPLE -> 18; };
        int ticketPercent = switch (ticket) { case ADULT -> 0; case CHILD -> 40; case STUDENT -> 20; case SENIOR -> 30; };
        BigDecimal expected = BigDecimal.valueOf(85000L * multiplier * (seat == SeatType.COUPLE ? 2 : 1))
                .multiply(BigDecimal.valueOf(100 - ticketPercent)).multiply(BigDecimal.valueOf(100 - memberPercent))
                .divide(BigDecimal.valueOf(100000), 0, java.math.RoundingMode.HALF_UP);
        assertEquals(0, expected.compareTo(pricing.calculate(showtime, seat, ticket, user)));
    }

    @Test
    void rejectsNegativePrice() {
        showtime.setPrice(new BigDecimal("-500"));
        User user = new User();
        user.setMembershipLevel(User.MembershipLevel.NORMAL);
        MembershipTier tier = new MembershipTier();
        user.setTier(tier);
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> pricing.calculate(showtime, SeatType.NORMAL, TicketType.CHILD, user));
    }

    @Test
    void adminDoesNotReceiveTierDiscountButKeepsTicketTypeDiscount() {
        User admin = new User();
        admin.setRole(User.Role.ADMIN);
        MembershipTier tier = new MembershipTier();
        tier.setDiscountPercent(10);
        admin.setTier(tier);
        assertEquals(0, new BigDecimal("51000").compareTo(
                pricing.calculate(showtime, SeatType.NORMAL, TicketType.CHILD, admin)));
        admin.setTier(null);
        assertEquals(0, new BigDecimal("85000").compareTo(
                pricing.calculate(showtime, SeatType.NORMAL, TicketType.ADULT, admin)));
    }

    @Test
    void rejectsDiscountedTicketForCouple() {
        User user = new User();
        user.setTier(new MembershipTier());
        var error = assertThrows(com.movieticket.movieticket.dto.BookingFlowException.class,
                () -> pricing.calculate(showtime, SeatType.COUPLE, TicketType.STUDENT, user));
        assertEquals(org.springframework.http.HttpStatus.BAD_REQUEST, error.getStatus());
    }

    @Test
    void roundsEachCoupleSeatBeforeAddingThePair() {
        User user = new User();
        MembershipTier tier = new MembershipTier();
        tier.setDiscountPercent(50);
        user.setTier(tier);
        showtime.setPrice(new BigDecimal("5"));
        assertEquals(0, new BigDecimal("10").compareTo(
                pricing.calculate(showtime, SeatType.COUPLE, TicketType.ADULT, user)));
    }

    @Test
    void roundsFractionalBaseAfterApplyingLimits() {
        User user = new User();
        user.setTier(new MembershipTier());
        showtime.setPrice(new BigDecimal("10003"));
        assertEquals(0, new BigDecimal("13004").compareTo(
                pricing.calculate(showtime, SeatType.VIP, TicketType.ADULT, user)));
    }

    @Test
    void holdSnapshotPreservesPriceWhenShowtimeChanges() {
        Seat seat = new Seat();
        seat.setSeatNumber("A1");
        seat.setSeatType(SeatType.NORMAL);
        String snapshot = pricing.snapshot(showtime, java.util.List.of(seat), BigDecimal.TEN);
        showtime.setPrice(new BigDecimal("100000"));
        com.movieticket.movieticket.dto.QuoteItem item = new com.movieticket.movieticket.dto.QuoteItem();
        item.setSeatNumber("A1");
        item.setTicketType(TicketType.ADULT);
        assertEquals(0, new BigDecimal("76500").compareTo(
                pricing.quoteSnapshot(snapshot, java.util.List.of(item)).total()));
    }
}
