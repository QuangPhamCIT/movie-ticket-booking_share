package com.movieticket.movieticket.dto;

import com.movieticket.movieticket.entity.TicketType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class QuoteItem {
    @NotBlank
    private String seatNumber;
    @NotNull
    private TicketType ticketType;
}
