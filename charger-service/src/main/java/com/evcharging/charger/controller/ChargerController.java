package com.evcharging.charger.controller;

import com.evcharging.charger.dto.ApiResponse;
import com.evcharging.charger.dto.ChargerResponse;
import com.evcharging.charger.service.ChargerQueryService;
import org.springframework.web.bind.annotation.*;

@RestController
public class ChargerController {
    private final ChargerQueryService service;

    public ChargerController(ChargerQueryService service) {
        this.service = service;
    }

    @GetMapping("/api/chargers/{chargerId}")
    public ApiResponse<ChargerResponse> getCharger(@PathVariable("chargerId") Integer chargerId) {
        return ApiResponse.ok("충전기를 조회했습니다.", service.getCharger(chargerId));
    }
}
