package com.movieticket.movieticket.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BookingRequest {
    
    @NotNull(message = "Showtime ID is required")
    private Long showtimeId;
    
    private List<String> seats;  // Danh sách mã ghế: ["A1", "A2"]
    
    @NotNull(message = "Payment method is required")
    private String paymentMethod;  // momo, zalopay, bank, movie

    private String holdId;
    private List<QuoteItem> items;
    private BigDecimal pointsRedeemed = BigDecimal.ZERO;
}
