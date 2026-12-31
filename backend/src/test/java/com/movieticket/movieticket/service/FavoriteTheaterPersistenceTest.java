package com.movieticket.movieticket.service;

import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.entity.User;
import com.movieticket.movieticket.repository.FavoriteTheaterRepository;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:favorite_theaters;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(FavoriteTheaterService.class)
class FavoriteTheaterPersistenceTest {
    @Autowired FavoriteTheaterService service;
    @Autowired FavoriteTheaterRepository favorites;
    @Autowired UserRepository users;
    @Autowired TheaterRepository theaters;
    @Autowired EntityManager entityManager;

    @Test
    void favoritesAreIsolatedIdempotentAndRemovedWithTheater() {
        User first = user("first", "12345678901", "0000000001");
        User second = user("second", "12345678902", "0000000002");
        Theater theater = new Theater();
        theater.setName("Rạp A");
        theater = theaters.saveAndFlush(theater);
        Long theaterId = theater.getId();

        service.add(first.getUsername(), theaterId);
        service.add(first.getUsername(), theaterId);
        service.add(second.getUsername(), theaterId);
        assertEquals(List.of(theaterId), service.list(first.getUsername()));
        assertEquals(2, favorites.count());
        service.remove(second.getUsername(), theaterId);
        assertTrue(service.list(second.getUsername()).isEmpty());
        assertEquals(List.of(theaterId), service.list(first.getUsername()));
        service.remove(second.getUsername(), theaterId);
        entityManager.flush();
        entityManager.clear();

        theaters.deleteById(theaterId);
        theaters.flush();
        entityManager.clear();
        assertTrue(service.list(first.getUsername()).isEmpty());
    }

    @Test
    void rejectsUnknownTheater() {
        User user = user("first", "12345678901", "0000000001");
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.add(user.getUsername(), 99999L));
        assertEquals(HttpStatus.NOT_FOUND, error.getStatusCode());
        assertTrue(service.list(user.getUsername()).isEmpty());
    }

    private User user(String username, String cmnd, String phone) {
        User user = new User();
        user.setUsername(username);
        user.setPassword("test");
        user.setName(username);
        user.setBirthDate(LocalDate.of(1990, 1, 1));
        user.setCmnd(cmnd);
        user.setPhone(phone);
        return users.saveAndFlush(user);
    }
}
