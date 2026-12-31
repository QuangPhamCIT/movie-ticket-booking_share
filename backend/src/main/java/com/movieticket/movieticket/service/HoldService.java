package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.HoldRequest;
import com.movieticket.movieticket.dto.HoldResponse;
import com.movieticket.movieticket.dto.QuoteRequest;
import com.movieticket.movieticket.dto.QuoteResponse;

public interface HoldService {
    HoldResponse create(Long showtimeId, HoldRequest request, String username);
    void release(String holdId, String username);
    void expire(String holdId);
    void releaseAllForShowtime(Long showtimeId);
    QuoteResponse quote(Long showtimeId, QuoteRequest request, String username);
}
