package com.movieticket.movieticket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.movieticket.movieticket.dto.*;
import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.repository.*;
import com.movieticket.movieticket.service.impl.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:membershipbooking;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({BookingServiceImpl.class, WalletServiceImpl.class, HoldServiceImpl.class,
        PricingServiceImpl.class, SystemSettingServiceImpl.class, MembershipBookingConcurrencyTest.Config.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MembershipBookingConcurrencyTest {
    @TestConfiguration
    static class Config {
        @Bean ObjectMapper objectMapper() { return new ObjectMapper(); }
    }

    @Autowired BookingService bookingService;
    @Autowired HoldService holdService;
    @Autowired SystemSettingService settings;
    @Autowired UserRepository users;
    @Autowired MembershipTierRepository tiers;
    @Autowired PointTransactionRepository points;
    @Autowired MovieRepository movies;
    @Autowired TheaterRepository theaters;
    @Autowired CinemaRoomRepository rooms;
    @Autowired ShowtimeRepository showtimes;
    @Autowired SeatRepository seats;

    @Test
    void simultaneousBookingsCannotSpendTheSamePoints() throws Exception {
        settings.initializeDefaultSettings();
        MembershipTier tier = new MembershipTier();
        tier.setName("PLATINUM");
        tier.setMinSpending(new BigDecimal("8000000"));
        tier.setDiscountPercent(10);
        tier.setPointMultiplierX10(20);
        tier = tiers.saveAndFlush(tier);
        User user = new User();
        user.setUsername("pointsuser");
        user.setPassword("test");
        user.setName("Customer");
        user.setBirthDate(LocalDate.of(1990, 1, 1));
        user.setCmnd("123456789012");
        user.setPhone("0123456789");
        user.setTier(tier);
        user.setMembershipLevel(User.MembershipLevel.PLATINUM);
        user.setPoints(100);
        user.setRewardPoints(100);
        user.setTotalSpending(new BigDecimal("8000000"));
        user.setAccountBalance(new BigDecimal("1000000"));
        user = users.saveAndFlush(user);
        PointTransaction opening = new PointTransaction();
        opening.setUser(user);
        opening.setType(PointTransaction.Type.EARN);
        opening.setPoints(100);
        points.saveAndFlush(opening);

        Movie movie = new Movie();
        movie.setTitle("Film");
        movie.setAgeRating("P");
        movie.setDuration(90);
        movie = movies.saveAndFlush(movie);
        Theater theater = new Theater();
        theater.setName("Cinema");
        theater = theaters.saveAndFlush(theater);
        CinemaRoom room = new CinemaRoom();
        room.setName("Room");
        room.setTheater(theater);
        room.setTotalRows(1);
        room.setTotalCols(1);
        room = rooms.saveAndFlush(room);

        BookingRequest first = prepareBooking(movie, theater, room, LocalTime.of(12, 0));
        BookingRequest second = prepareBooking(movie, theater, room, LocalTime.of(15, 0));
        first.setPointsRedeemed(new BigDecimal("200"));
        assertEquals(HttpStatus.CONFLICT, assertThrows(BookingFlowException.class,
                () -> bookingService.createBooking(first, "pointsuser")).getStatus());
        first.setPointsRedeemed(new BigDecimal("91"));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BookingFlowException.class,
                () -> bookingService.createBooking(first, "pointsuser")).getStatus());
        first.setPointsRedeemed(new BigDecimal("-1"));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BookingFlowException.class,
                () -> bookingService.createBooking(first, "pointsuser")).getStatus());
        first.setPointsRedeemed(new BigDecimal("0.5"));
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(BookingFlowException.class,
                () -> bookingService.createBooking(first, "pointsuser")).getStatus());
        first.setPointsRedeemed(new BigDecimal("60"));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<HttpStatus> a = executor.submit(() -> tryBook(first, start));
            Future<HttpStatus> b = executor.submit(() -> tryBook(second, start));
            start.countDown();
            List<HttpStatus> results = List.of(a.get(60, TimeUnit.SECONDS), b.get(60, TimeUnit.SECONDS));
            assertEquals(1, results.stream().filter(HttpStatus.CREATED::equals).count());
            assertEquals(1, results.stream().filter(HttpStatus.CONFLICT::equals).count());
            User updated = users.findByUsername("pointsuser").orElseThrow();
            assertEquals(52, updated.getRewardPoints());
            assertEquals(0, new BigDecimal("940000").compareTo(updated.getAccountBalance()));
            assertEquals(updated.getRewardPoints(), points.findAll().stream().mapToInt(PointTransaction::getPoints).sum());
        } finally {
            executor.shutdownNow();
        }
    }

    private BookingRequest prepareBooking(Movie movie, Theater theater, CinemaRoom room, LocalTime time) {
        Showtime showtime = new Showtime();
        showtime.setMovie(movie);
        showtime.setTheater(theater);
        showtime.setRoom(room);
        showtime.setShowDate(LocalDate.now().plusDays(5));
        showtime.setShowTime(time);
        showtime.setPrice(new BigDecimal("100000"));
        showtime.setAvailableSeats(1);
        showtime = showtimes.saveAndFlush(showtime);
        Seat seat = new Seat();
        seat.setShowtime(showtime);
        seat.setSeatNumber("A1");
        seat.setRowLabel("A");
        seat.setColumnNumber(1);
        seats.saveAndFlush(seat);
        HoldRequest holdRequest = new HoldRequest();
        holdRequest.setSeatNumbers(List.of("A1"));
        HoldResponse hold = holdService.create(showtime.getId(), holdRequest, "pointsuser");
        QuoteItem item = new QuoteItem();
        item.setSeatNumber("A1");
        item.setTicketType(TicketType.ADULT);
        BookingRequest request = new BookingRequest();
        request.setShowtimeId(showtime.getId());
        request.setHoldId(hold.holdId());
        request.setItems(List.of(item));
        request.setPaymentMethod("wallet");
        request.setPointsRedeemed(new BigDecimal("60"));
        return request;
    }

    private HttpStatus tryBook(BookingRequest request, CountDownLatch start) throws InterruptedException {
        start.await();
        try {
            bookingService.createBooking(request, "pointsuser");
            return HttpStatus.CREATED;
        } catch (BookingFlowException error) {
            return error.getStatus();
        }
    }
}
