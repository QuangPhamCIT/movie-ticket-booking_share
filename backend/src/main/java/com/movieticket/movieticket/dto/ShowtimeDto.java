package com.movieticket.movieticket.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ShowtimeDto {
    private Long id;
    private Long movieId;
    private String movieTitle;
    private String movieStatus;
    private Long theaterId;
    private String theaterName;
    private Long roomId;
    private String roomName;
    private LocalDate showDate;
    private LocalTime showTime;
    private LocalDateTime endDateTime;
    private String status;
    private BigDecimal price;
    private Integer availableSeats;
    private Integer totalSeats;
    private Integer roomRows;
    private Integer roomCols;
    private String roomLayout;
    private Boolean hasSoldTickets;
}
