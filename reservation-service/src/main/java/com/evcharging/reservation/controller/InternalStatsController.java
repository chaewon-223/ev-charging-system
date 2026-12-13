package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.ApiResponse;
import com.evcharging.reservation.service.SampleHistoryService;
import com.evcharging.reservation.service.SampleHistoryService.ChargerInfo;
import com.evcharging.reservation.service.StatsService;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/** 관리자 AI 분석용 (ai-service만 부른다). 손님·관리자 nginx에는 연결하지 않는다. */
@RestController
@RequestMapping("/internal")
public class InternalStatsController {
    private final StatsService stats;
    private final SampleHistoryService samples;

    public InternalStatsController(StatsService stats, SampleHistoryService samples) {
        this.stats = stats;
        this.samples = samples;
    }

    /** 기간(예약 시작 시각 기준) 예약·대기 통계 */
    @GetMapping("/stats/reservations")
    public ApiResponse<Map<String, Object>> reservations(@RequestParam("from") OffsetDateTime from,
                                                         @RequestParam("to") OffsetDateTime to) {
        return ApiResponse.ok("예약 통계를 조회했습니다.", stats.reservations(from.toInstant(), to.toInstant()));
    }

    /** 시연용 지난 기록 다시 만들기. body: {"days": 14, "chargers": [{"charger_id":101,"station_id":1,"charger_type":"FAST"}]} */
    @PostMapping("/sample-history")
    public ApiResponse<Map<String, Object>> regenerate(@RequestBody Map<String, Object> body) {
        int days = Math.max(1, Math.min(30, ((Number) body.getOrDefault("days", 14)).intValue()));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> raw = (List<Map<String, Object>>) body.getOrDefault("chargers", List.of());
        List<ChargerInfo> chargers = raw.stream().map(m -> new ChargerInfo(
                ((Number) m.get("charger_id")).intValue(),
                ((Number) m.get("station_id")).intValue(),
                String.valueOf(m.get("charger_type")))).toList();
        var made = samples.regenerate(days, chargers);
        return ApiResponse.ok("시연용 예약 기록을 만들었습니다.", Map.of(
                "user_ids", samples.sampleUserIds(),
                "reservations", made.stream().map(SampleHistoryService::toMap).toList()));
    }

    /** 시연 회원 번호 (charger-service가 시연 충전 기록을 지울 때 쓴다) */
    @GetMapping("/sample-history/users")
    public ApiResponse<List<Integer>> sampleUsers() {
        return ApiResponse.ok("시연 회원을 조회했습니다.", samples.sampleUserIds());
    }

    @DeleteMapping("/sample-history")
    public ApiResponse<Map<String, Object>> delete() {
        return ApiResponse.ok("시연용 예약 기록을 지웠습니다.", Map.of("deleted_reservations", samples.delete()));
    }
}
