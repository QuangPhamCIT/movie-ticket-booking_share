package com.movieticket.movieticket.controller;

import com.movieticket.movieticket.dto.ApiResponse;
import com.movieticket.movieticket.service.FavoriteTheaterService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/users/favorite-theaters")
@RequiredArgsConstructor
public class FavoriteTheaterController {
    private final FavoriteTheaterService service;

    @GetMapping
    public ApiResponse<List<Long>> list(Authentication authentication) {
        return ApiResponse.success(service.list(authentication.getName()));
    }

    @PutMapping("/{theaterId}")
    public ApiResponse<Void> add(@PathVariable Long theaterId, Authentication authentication) {
        service.add(authentication.getName(), theaterId);
        return ApiResponse.success("Đã thêm rạp yêu thích", null);
    }

    @DeleteMapping("/{theaterId}")
    public ApiResponse<Void> remove(@PathVariable Long theaterId, Authentication authentication) {
        service.remove(authentication.getName(), theaterId);
        return ApiResponse.success("Đã bỏ rạp yêu thích", null);
    }
}
