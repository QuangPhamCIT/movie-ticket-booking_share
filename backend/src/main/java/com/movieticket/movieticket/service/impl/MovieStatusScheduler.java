package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.repository.MovieRepository;
import com.movieticket.movieticket.service.MovieService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class MovieStatusScheduler {
    private final MovieRepository movies;
    private final MovieService service;

    @EventListener(ApplicationReadyEvent.class)
    public void updateOnStartup() {
        updateStatuses();
    }

    @Scheduled(initialDelay = 60000, fixedRate = 60000)
    public void updateStatuses() {
        for (Long id : movies.findAllIds()) {
            try {
                service.updateMovieStatus(id);
            } catch (RuntimeException e) {
                log.error("Không thể cập nhật trạng thái phim {}", id, e);
            }
        }
    }
}
