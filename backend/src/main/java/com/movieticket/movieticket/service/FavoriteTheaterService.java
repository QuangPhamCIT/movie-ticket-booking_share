package com.movieticket.movieticket.service;

import com.movieticket.movieticket.entity.FavoriteTheater;
import com.movieticket.movieticket.entity.User;
import com.movieticket.movieticket.repository.FavoriteTheaterRepository;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class FavoriteTheaterService {
    private final FavoriteTheaterRepository favorites;
    private final UserRepository users;
    private final TheaterRepository theaters;

    @Transactional(readOnly = true)
    public List<Long> list(String username) {
        return favorites.findTheaterIdsByUsername(username);
    }

    @Transactional
    public void add(String username, Long theaterId) {
        User user = lockUser(username);
        var theater = theaters.findById(theaterId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy rạp"));
        if (favorites.findByUserIdAndTheaterId(user.getId(), theaterId).isEmpty()) {
            favorites.save(new FavoriteTheater(user, theater));
        }
    }

    @Transactional
    public void remove(String username, Long theaterId) {
        User user = lockUser(username);
        favorites.findByUserIdAndTheaterId(user.getId(), theaterId).ifPresent(favorites::delete);
    }

    private User lockUser(String username) {
        return users.lockByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy tài khoản"));
    }
}
