package com.movieticket.movieticket.controller;

import com.movieticket.movieticket.dto.ApiResponse;
import com.movieticket.movieticket.dto.BookingFlowException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import java.util.Map;

@RestControllerAdvice
public class BookingFlowExceptionHandler {
    @ExceptionHandler(BookingFlowException.class)
    public ResponseEntity<ApiResponse<Map<String, Object>>> handle(BookingFlowException e) {
        ApiResponse<Map<String, Object>> response = ApiResponse.error(e.getMessage());
        response.setData(Map.of("conflictingSeats", e.getConflictingSeats()));
        return ResponseEntity.status(e.getStatus()).body(response);
    }
}
