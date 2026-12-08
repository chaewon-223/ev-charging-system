package com.evcharging.charger.controller;

import com.evcharging.charger.dto.*;
import com.evcharging.charger.exception.ApiException;
import com.evcharging.charger.service.AdminChargerService;
import com.evcharging.charger.service.ChargingService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 관리자 API. 관리자 nginx가 로그인 확인 후 넣어 주는 X-Admin 헤더가 있어야 한다. */
@RestController
@RequestMapping("/api/admin")
public class AdminChargingController {
    private static final String ADMIN = "X-Admin";
    private final ChargingService charging;
    private final AdminChargerService chargers;
    private final com.evcharging.charger.service.ReportService reports;

    public AdminChargingController(ChargingService charging, AdminChargerService chargers,
                                   com.evcharging.charger.service.ReportService reports) {
        this.charging = charging;
        this.chargers = chargers;
        this.reports = reports;
    }

    @GetMapping("/charging-sessions")
    public ApiResponse<List<ChargingSessionResponse>> sessions(@RequestHeader(value = ADMIN, required = false) String admin) {
        requireAdmin(admin);
        return ApiResponse.ok("충전 현황을 조회했습니다.", charging.recentForAdmin());
    }

    @GetMapping("/vehicle-warnings")
    public ApiResponse<List<VehicleWarningResponse>> warnings(@RequestHeader(value = ADMIN, required = false) String admin) {
        requireAdmin(admin);
        return ApiResponse.ok("차량 미이동 기록을 조회했습니다.", charging.warningsForAdmin());
    }

    @GetMapping("/charger-reports")
    public ApiResponse<List<ReportResponse>> reports(@RequestHeader(value = ADMIN, required = false) String admin) {
        requireAdmin(admin);
        return ApiResponse.ok("고장 신고를 조회했습니다.", reports.forAdmin());
    }

    @PostMapping("/charger-reports/{reportId}/resolve")
    public ApiResponse<ReportResponse> resolve(@RequestHeader(value = ADMIN, required = false) String admin,
                                               @PathVariable("reportId") Integer reportId) {
        requireAdmin(admin);
        return ApiResponse.ok("신고를 처리 완료로 바꿨습니다.", reports.resolve(reportId));
    }

    @PatchMapping("/chargers/{chargerId}/status")
    public ApiResponse<ChargerStatusChangeResponse> changeStatus(@RequestHeader(value = ADMIN, required = false) String admin,
                                                     @PathVariable("chargerId") Integer chargerId,
                                                     @RequestBody ChargerStatusRequest request) {
        requireAdmin(admin);
        return ApiResponse.ok("충전기 상태를 바꿨습니다.", chargers.changeStatus(chargerId, request.chargerStatus()));
    }

    private static void requireAdmin(String admin) {
        if (admin == null || admin.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "ADMIN_LOGIN_REQUIRED", "관리자 로그인이 필요합니다.");
        }
    }
}
