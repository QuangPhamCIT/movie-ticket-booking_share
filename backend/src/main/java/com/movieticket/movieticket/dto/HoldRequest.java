package com.movieticket.movieticket.dto;

import com.movieticket.movieticket.entity.TicketType;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import java.util.List;
import java.util.Map;

@Data
public class HoldRequest {
    @NotEmpty
    private List<@NotBlank String> seatNumbers;
    private Map<String, TicketType> ticketTypes;
}
