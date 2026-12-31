package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.MovieDto;
import com.movieticket.movieticket.entity.Movie;
import com.movieticket.movieticket.entity.Showtime;
import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.entity.CinemaRoom;
import com.movieticket.movieticket.repository.MovieRepository;
import com.movieticket.movieticket.repository.ShowtimeRepository;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.repository.CinemaRoomRepository;
import com.movieticket.movieticket.service.impl.MovieServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.util.List;
import java.util.Map;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:movie_visibility;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(MovieServiceImpl.class)
class MovieVisibilityTest {
    @Autowired MovieService service;
    @Autowired MovieRepository movies;
    @Autowired ShowtimeRepository showtimes;
    @Autowired TheaterRepository theaters;
    @Autowired CinemaRoomRepository rooms;

    @Test
    void excludesEndedBeforePaginationWithoutChangingAdminResults() {
        save("Phim A", Movie.MovieStatus.NOW_SHOWING);
        save("Phim B", Movie.MovieStatus.ENDED);
        save("Phim C", Movie.MovieStatus.COMING_SOON);

        Map<String, Object> first = service.getFilteredMovies(null, null, null, "title", 0, 1, true);
        Map<String, Object> second = service.getFilteredMovies(null, null, null, "title", 1, 1, true);
        assertEquals(2L, first.get("totalElements"));
        assertEquals(2, first.get("totalPages"));
        assertEquals("Phim A", ((List<MovieDto>) first.get("movies")).get(0).getTitle());
        assertEquals("Phim C", ((List<MovieDto>) second.get("movies")).get(0).getTitle());

        Map<String, Object> admin = service.getFilteredMovies(null, null, null, "title", 0, 10, false);
        assertEquals(3L, admin.get("totalElements"));
        assertTrue(((List<MovieDto>) admin.get("movies")).stream().anyMatch(movie -> movie.getStatus().equals("ENDED")));
        assertEquals(0L, service.getFilteredMovies(null, null, "ENDED", "title", 0, 10, true).get("totalElements"));
    }

    private void save(String title, Movie.MovieStatus status) {
        Movie movie = new Movie();
        movie.setTitle(title);
        movie.setDuration(100);
        movie.setAgeRating("P");
        movie.setStatus(status);
        movies.saveAndFlush(movie);
    }

    @Test
    void persistedCancellationUpdatesStatusAndReleaseDate() {
        Movie movie = new Movie();
        movie.setTitle("Phim phân loại");
        movie.setDuration(90);
        movie.setAgeRating("P");
        movie.setStatus(Movie.MovieStatus.COMING_SOON);
        movie = movies.saveAndFlush(movie);
        Theater theater = new Theater();
        theater.setName("Rạp A");
        theater = theaters.saveAndFlush(theater);
        CinemaRoom room = new CinemaRoom();
        room.setName("Phòng A");
        room.setTheater(theater);
        room.setTotalRows(1);
        room.setTotalCols(1);
        room = rooms.saveAndFlush(room);
        Showtime started = new Showtime();
        started.setMovie(movie);
        started.setTheater(theater);
        started.setRoom(room);
        started.setShowDate(LocalDate.now().minusDays(1));
        started.setShowTime(LocalTime.NOON);
        showtimes.saveAndFlush(started);
        Showtime future = new Showtime();
        future.setMovie(movie);
        future.setTheater(theater);
        future.setRoom(room);
        future.setShowDate(LocalDate.now().plusDays(2));
        future.setShowTime(LocalTime.NOON);
        showtimes.saveAndFlush(future);

        service.updateMovieStatus(movie.getId());
        assertEquals("NOW_SHOWING", service.getMovieById(movie.getId()).getStatus());
        assertEquals(started.getShowDate(), service.getMovieById(movie.getId()).getReleaseDate());
        started.setStatus(Showtime.ShowtimeStatus.CANCELLED);
        showtimes.saveAndFlush(started);
        service.updateMovieStatus(movie.getId());
        MovieDto result = service.getMovieById(movie.getId());
        assertEquals("COMING_SOON", result.getStatus());
        assertEquals(future.getShowDate(), result.getReleaseDate());
        assertTrue(result.getHasShowtimes());
    }
}
