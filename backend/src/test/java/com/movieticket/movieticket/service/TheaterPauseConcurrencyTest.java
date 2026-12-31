package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.dto.ShowtimeDto;
import com.movieticket.movieticket.dto.TheaterDto;
import com.movieticket.movieticket.entity.CinemaRoom;
import com.movieticket.movieticket.entity.Movie;
import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.repository.CinemaRoomRepository;
import com.movieticket.movieticket.repository.MovieRepository;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.service.impl.ShowtimeServiceImpl;
import com.movieticket.movieticket.service.impl.TheaterServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:theaterpause;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import({TheaterServiceImpl.class, ShowtimeServiceImpl.class})
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class TheaterPauseConcurrencyTest {
    @Autowired TheaterService theaters;
    @Autowired ShowtimeService showtimes;
    @Autowired TheaterRepository theaterRepository;
    @Autowired MovieRepository movieRepository;
    @Autowired CinemaRoomRepository roomRepository;
    @MockitoBean MovieService movieService;
    @MockitoBean HoldService holdService;

    @Test
    void pauseWaitsForConcurrentShowtimeCreationAndThenRejects() throws Exception {
        Theater theater = new Theater();
        theater.setName("Rạp A");
        theater = theaterRepository.saveAndFlush(theater);
        CinemaRoom room = new CinemaRoom();
        room.setName("Phòng A");
        room.setTheater(theater);
        room.setTotalRows(1);
        room.setTotalCols(1);
        room = roomRepository.saveAndFlush(room);
        Movie movie = new Movie();
        movie.setTitle("Phim");
        movie.setDuration(90);
        movie.setAgeRating("P");
        movie = movieRepository.saveAndFlush(movie);

        ShowtimeDto showtime = ShowtimeDto.builder().movieId(movie.getId()).roomId(room.getId())
                .showDate(LocalDate.now().plusDays(2)).showTime(LocalTime.NOON)
                .price(BigDecimal.valueOf(80000)).build();
        TheaterDto pause = TheaterDto.builder().name("Rạp A").city("Hội An").addressDetail("Đường A")
                .phone("0123456789").status("PAUSED").totalRooms(1).defaultRows(10).defaultCols(8).build();
        Long theaterId = theater.getId();
        CountDownLatch creationInProgress = new CountDownLatch(1);
        CountDownLatch finishCreation = new CountDownLatch(1);
        CountDownLatch pauseStarted = new CountDownLatch(1);
        doAnswer(invocation -> {
            creationInProgress.countDown();
            if (!finishCreation.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out");
            return null;
        }).when(movieService).updateMovieStatus(anyLong());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> creation = executor.submit(() -> showtimes.createShowtime(showtime));
            assertTrue(creationInProgress.await(15, TimeUnit.SECONDS));
            Future<?> pausing = executor.submit(() -> {
                pauseStarted.countDown();
                theaters.updateTheater(theaterId, pause);
            });
            assertTrue(pauseStarted.await(5, TimeUnit.SECONDS));
            assertThrows(TimeoutException.class, () -> pausing.get(300, TimeUnit.MILLISECONDS));
            finishCreation.countDown();
            creation.get(15, TimeUnit.SECONDS);
            assertInstanceOf(BookingFlowException.class,
                    assertThrows(ExecutionException.class, () -> pausing.get(15, TimeUnit.SECONDS)).getCause());
            assertEquals(Theater.TheaterStatus.ACTIVE, theaterRepository.findById(theaterId).orElseThrow().getStatus());
        } finally {
            finishCreation.countDown();
            executor.shutdownNow();
        }
    }
}
