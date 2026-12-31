package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.QuoteItem;
import com.movieticket.movieticket.dto.QuoteResponse;
import com.movieticket.movieticket.entity.*;
import java.math.BigDecimal;
import java.util.List;

public interface PricingService {
    BigDecimal calculate(Showtime showtime, SeatType seatType, TicketType ticketType, User user);
    QuoteResponse quote(Showtime showtime, List<Seat> seats, List<QuoteItem> items, User user);
    QuoteResponse quote(Showtime showtime, List<Seat> seats, List<QuoteItem> items, BigDecimal membershipPercent);
    String snapshot(Showtime showtime, List<Seat> seats, BigDecimal membershipPercent);
    QuoteResponse quoteSnapshot(String snapshot, List<QuoteItem> items);
}
