package com.movieticket.movieticket.dto;

import org.springframework.http.HttpStatus;
import java.util.List;

public class BookingFlowException extends RuntimeException {
    private final HttpStatus status;
    private final List<String> conflictingSeats;

    public BookingFlowException(HttpStatus status, String message) {
        this(status, message, List.of());
    }

    public BookingFlowException(HttpStatus status, String message, List<String> conflictingSeats) {
        super(message);
        this.status = status;
        this.conflictingSeats = List.copyOf(conflictingSeats);
    }

    public HttpStatus getStatus() { return status; }
    public List<String> getConflictingSeats() { return conflictingSeats; }
}
