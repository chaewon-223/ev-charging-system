package com.evcharging.charger.controller;

import com.evcharging.charger.dto.ApiResponse;
import com.evcharging.charger.dto.ChargerResponse;
import com.evcharging.charger.dto.StationResponse;
import com.evcharging.charger.service.ChargerQueryService;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/stations")
public class StationController {
    private final ChargerQueryService service;

    public StationController(ChargerQueryService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<StationResponse>> getStations() {
        return ApiResponse.ok("충전소 목록을 조회했습니다.", service.getStations());
    }

    @GetMapping("/{stationId}")
    public ApiResponse<StationResponse> getStation(@PathVariable("stationId") Integer stationId) {
        return ApiResponse.ok("충전소를 조회했습니다.", service.getStation(stationId));
    }

    @GetMapping("/{stationId}/chargers")
    public ApiResponse<List<ChargerResponse>> getChargers(@PathVariable("stationId") Integer stationId) {
        return ApiResponse.ok("충전기 목록을 조회했습니다.", service.getStationChargers(stationId));
    }
}
