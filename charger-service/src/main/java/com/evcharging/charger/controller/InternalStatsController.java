package com.evcharging.charger.controller;

import com.evcharging.charger.dto.ApiResponse;
import com.evcharging.charger.service.SampleHistoryService;
import com.evcharging.charger.service.SampleHistoryService.SampleReservation;
import com.evcharging.charger.service.StatsService;
import java.time.Instant;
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

    /** 기간 충전·차량 미이동·고장 신고 통계 (+ 충전기 목록) */
    @GetMapping("/stats/charging")
    public ApiResponse<Map<String, Object>> charging(@RequestParam("from") OffsetDateTime from,
                                                     @RequestParam("to") OffsetDateTime to) {
        return ApiResponse.ok("충전 통계를 조회했습니다.", stats.charging(from.toInstant(), to.toInstant()));
    }

    @GetMapping("/stats/chargers")
    public ApiResponse<List<Map<String, Object>>> chargers() {
        return ApiResponse.ok("충전기 목록을 조회했습니다.", stats.chargers());
    }

    /** body: {"user_ids": [...], "reservations": [{reservation_id, user_id, charger_id, charger_type, start_time, end_time, status}]} */
    @PostMapping("/sample-history")
    public ApiResponse<Map<String, Integer>> regenerate(@RequestBody Map<String, Object> body) {
        List<SampleReservation> list = rows(body.get("reservations")).stream().map(m -> new SampleReservation(
                ((Number) m.get("reservation_id")).intValue(),
                ((Number) m.get("user_id")).intValue(),
                ((Number) m.get("charger_id")).intValue(),
                String.valueOf(m.get("charger_type")),
                Instant.parse(String.valueOf(m.get("start_time"))),
                Instant.parse(String.valueOf(m.get("end_time"))),
                String.valueOf(m.get("status")))).toList();
        return ApiResponse.ok("시연용 충전 기록을 만들었습니다.", samples.regenerate(ids(body.get("user_ids")), list));
    }

    /** body: {"user_ids": [...]} */
    @PostMapping("/sample-history/delete")
    public ApiResponse<Map<String, Integer>> delete(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok("시연용 충전 기록을 지웠습니다.", Map.of("deleted_sessions", samples.delete(ids(body.get("user_ids")))));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Object o) {
        return o == null ? List.of() : (List<Map<String, Object>>) o;
    }

    private static List<Integer> ids(Object o) {
        return o == null ? List.of() : ((List<?>) o).stream().map(x -> ((Number) x).intValue()).toList();
    }
}
