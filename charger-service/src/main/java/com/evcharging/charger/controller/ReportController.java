package com.evcharging.charger.controller;

import com.evcharging.charger.dto.ApiResponse;
import com.evcharging.charger.dto.ReportRequest;
import com.evcharging.charger.dto.ReportResponse;
import com.evcharging.charger.service.ReportService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 손님 고장 신고. 사용자는 nginx가 넣어 주는 X-User-Id 로만 정한다. */
@RestController
@RequestMapping("/api/charger-reports")
public class ReportController {
    private final ReportService reports;

    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReportResponse> create(@RequestHeader("X-User-Id") Integer userId,
                                              @RequestBody ReportRequest request) {
        return ApiResponse.ok("신고가 접수됐어요. 관리자가 확인할게요.", reports.create(userId, request));
    }

    @GetMapping
    public ApiResponse<List<ReportResponse>> mine(@RequestHeader("X-User-Id") Integer userId) {
        return ApiResponse.ok("신고 내역을 조회했습니다.", reports.mine(userId));
    }
}
