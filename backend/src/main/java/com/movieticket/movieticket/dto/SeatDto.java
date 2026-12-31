package com.movieticket.movieticket.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeatDto {
    private Long id;
    private String seatNumber;
    private String status;
    private String seatType;
    private boolean heldByMe;
    private OffsetDateTime holdExpiresAt;
    private String holdId;
    private Long showtimeId;
    private String rowLabel;
    private Integer columnNumber;
}
