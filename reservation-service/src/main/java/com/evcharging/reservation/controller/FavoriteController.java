package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.ApiResponse;
import com.evcharging.reservation.service.FavoriteService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reservations/favorites")
public class FavoriteController {
    private final FavoriteService favorites;

    public FavoriteController(FavoriteService favorites) {
        this.favorites = favorites;
    }

    @GetMapping
    public ApiResponse<List<Integer>> list(@RequestHeader(AuthController.USER_HEADER) Integer userId) {
        return ApiResponse.ok("즐겨찾기를 조회했습니다.", favorites.list(userId));
    }

    @PutMapping("/{stationId}")
    public ApiResponse<List<Integer>> add(@RequestHeader(AuthController.USER_HEADER) Integer userId,
                                          @PathVariable("stationId") Integer stationId) {
        return ApiResponse.ok("즐겨찾기에 추가했습니다.", favorites.add(userId, stationId));
    }

    @DeleteMapping("/{stationId}")
    public ApiResponse<List<Integer>> remove(@RequestHeader(AuthController.USER_HEADER) Integer userId,
                                             @PathVariable("stationId") Integer stationId) {
        return ApiResponse.ok("즐겨찾기에서 뺐습니다.", favorites.remove(userId, stationId));
    }
}
