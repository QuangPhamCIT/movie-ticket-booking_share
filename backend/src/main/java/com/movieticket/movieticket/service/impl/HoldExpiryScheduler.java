package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.entity.Hold;
import com.movieticket.movieticket.repository.HoldRepository;
import com.movieticket.movieticket.service.HoldService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class HoldExpiryScheduler {
    private final HoldRepository holds;
    private final HoldService service;

    @Scheduled(fixedDelay = 30000)
    public void expireHolds() {
        for (String id : holds.findExpiredIds(Hold.HoldStatus.ACTIVE, LocalDateTime.now())) {
            service.expire(id);
        }
    }
}
