package com.movieticket.movieticket.controller;

import com.movieticket.movieticket.dto.*;
import com.movieticket.movieticket.service.HoldService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class HoldController {
    private final HoldService service;

    @PostMapping("/showtimes/{showtimeId}/holds")
    public ResponseEntity<ApiResponse<HoldResponse>> create(@PathVariable Long showtimeId,
            @Valid @RequestBody HoldRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Giữ chỗ thành công", service.create(showtimeId, request, authentication.getName())));
    }

    @DeleteMapping("/holds/{holdId}")
    public ApiResponse<Void> release(@PathVariable String holdId, Authentication authentication) {
        service.release(holdId, authentication.getName());
        return ApiResponse.success("Đã hủy giữ chỗ", null);
    }

    @PostMapping("/showtimes/{showtimeId}/quote")
    public ApiResponse<QuoteResponse> quote(@PathVariable Long showtimeId,
            @Valid @RequestBody QuoteRequest request, Authentication authentication) {
        return ApiResponse.success(service.quote(showtimeId, request, authentication.getName()));
    }
}
