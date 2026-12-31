package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.dto.HoldRequest;
import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.repository.*;
import com.movieticket.movieticket.service.impl.HoldServiceImpl;
import com.movieticket.movieticket.service.impl.PricingServiceImpl;
import com.movieticket.movieticket.service.impl.SystemSettingServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:holdtest;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.show-sql=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({HoldServiceImpl.class, PricingServiceImpl.class, SystemSettingServiceImpl.class})
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class HoldPersistenceTest {
    @Autowired HoldService service;
    @Autowired SystemSettingService settings;
    @Autowired UserRepository users;
    @Autowired MovieRepository movies;
    @Autowired TheaterRepository theaters;
    @Autowired CinemaRoomRepository rooms;
    @Autowired ShowtimeRepository showtimes;
    @Autowired SeatRepository seats;
    @Autowired MembershipTierRepository tiers;

    @Test
    void simultaneousHoldsCannotBothAcquireSameSeat() throws Exception {
        settings.initializeDefaultSettings();
        MembershipTier tier = new MembershipTier();
        tier.setName("MEMBER");
        tier.setMinSpending(java.math.BigDecimal.ZERO);
        tier.setPointMultiplierX10(10);
        tier = tiers.saveAndFlush(tier);
        for (int i = 1; i <= 2; i++) {
            User user = new User();
            user.setUsername("holduser" + i);
            user.setPassword("test");
            user.setName("Khách");
            user.setBirthDate(LocalDate.of(1990, 1, 1));
            user.setCmnd("1234567890" + i);
            user.setPhone("000000000" + i);
            user.setTier(tier);
            users.saveAndFlush(user);
        }
        Movie movie = new Movie();
        movie.setTitle("Phim");
        movie.setAgeRating("P");
        movie.setDuration(90);
        movie = movies.saveAndFlush(movie);
        Theater theater = new Theater();
        theater.setName("Rạp");
        theater = theaters.saveAndFlush(theater);
        CinemaRoom room = new CinemaRoom();
        room.setName("Phòng");
        room.setTheater(theater);
        room.setTotalRows(1);
        room.setTotalCols(1);
        room = rooms.saveAndFlush(room);
        Showtime showtime = new Showtime();
        showtime.setMovie(movie);
        showtime.setTheater(theater);
        showtime.setRoom(room);
        showtime.setShowDate(LocalDate.now().plusDays(2));
        showtime.setShowTime(LocalTime.NOON);
        showtime = showtimes.saveAndFlush(showtime);
        Seat seat = new Seat();
        seat.setShowtime(showtime);
        seat.setSeatNumber("A1");
        seat.setRowLabel("A");
        seat.setColumnNumber(1);
        seats.saveAndFlush(seat);
        Long showtimeId = showtime.getId();

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<HttpStatus> first = () -> tryHold(showtimeId, "holduser1", start);
            Callable<HttpStatus> second = () -> tryHold(showtimeId, "holduser2", start);
            Future<HttpStatus> a = executor.submit(first);
            Future<HttpStatus> b = executor.submit(second);
            start.countDown();
            List<HttpStatus> results = List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
            assertEquals(1, results.stream().filter(HttpStatus.CREATED::equals).count());
            assertEquals(1, results.stream().filter(HttpStatus.CONFLICT::equals).count());
            assertEquals(Seat.SeatStatus.HELD, seats.findByShowtimeIdAndSeatNumber(showtimeId, "A1").orElseThrow().getStatus());
        } finally {
            executor.shutdownNow();
        }
    }

    private HttpStatus tryHold(Long showtimeId, String username, CountDownLatch start) throws InterruptedException {
        HoldRequest request = new HoldRequest();
        request.setSeatNumbers(List.of("A1"));
        start.await();
        try {
            service.create(showtimeId, request, username);
            return HttpStatus.CREATED;
        } catch (BookingFlowException error) {
            return error.getStatus();
        }
    }
}
