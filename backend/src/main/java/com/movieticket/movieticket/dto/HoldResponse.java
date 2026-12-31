package com.movieticket.movieticket.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record HoldResponse(String holdId, OffsetDateTime expiresAt, List<String> seatNumbers, QuoteResponse quote) {}
