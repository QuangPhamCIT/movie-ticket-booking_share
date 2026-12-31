package com.movieticket.movieticket.dto;

import com.movieticket.movieticket.entity.SeatType;
import com.movieticket.movieticket.entity.TicketType;
import java.math.BigDecimal;
import java.util.List;

public record QuoteResponse(List<Line> items, BigDecimal total, BigDecimal totalDiscount) {
    public record Line(String seatNumber, SeatType seatType, TicketType ticketType, BigDecimal basePrice,
                       BigDecimal ticketDiscount, BigDecimal membershipDiscount, BigDecimal roundingDiscount,
                       BigDecimal price) {}
}
