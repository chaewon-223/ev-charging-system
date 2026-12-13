package com.evcharging.ai.controller.admin;

import com.evcharging.ai.client.GemmaClient;
import com.evcharging.ai.dto.ApiResponse;
import com.evcharging.ai.dto.admin.AnalysisResponse;
import com.evcharging.ai.dto.admin.AnalyzeRequest;
import com.evcharging.ai.dto.admin.SampleHistoryRequest;
import com.evcharging.ai.service.admin.AdminAnalysisService;
import com.evcharging.ai.service.admin.AdminSampleService;
import java.util.Map;
import org.springframework.web.bind.annotation.*;

/**
 * 관리자 AI (관리자 nginx의 /api/admin/ai/ 로만 연결). X-Admin 헤더는 nginx가 로그인 확인 후 넣는다 → 없으면 401.
 */
@RestController
@RequestMapping("/api/admin/ai")
public class AdminAiController {
    private static final String ADMIN = "X-Admin";
    private final AdminAnalysisService analysis;
    private final AdminSampleService samples;
    private final GemmaClient gemma;

    public AdminAiController(AdminAnalysisService analysis, AdminSampleService samples, GemmaClient gemma) {
        this.analysis = analysis;
        this.samples = samples;
        this.gemma = gemma;
    }

    /** AI 연결 상태 (모델 이름, 준비 여부) */
    @GetMapping("/status")
    public ApiResponse<Map<String, Object>> status(@RequestHeader(ADMIN) String admin) {
        return ApiResponse.ok("AI 상태를 조회했습니다.", gemma.status());
    }

    /** 질문형 통계 분석 브리핑 */
    @PostMapping("/analyze")
    public ApiResponse<AnalysisResponse> analyze(@RequestHeader(ADMIN) String admin, @RequestBody AnalyzeRequest request) {
        AnalysisResponse r = analysis.analyze(request.question());
        return ApiResponse.ok(r.aiAvailable() ? "AI 분석을 마쳤습니다." : "AI에 연결하지 못해 데이터만 보여 드려요.", r);
    }

    /** 시연용 지난 기록 다시 만들기 (이전 시연 기록은 지우고 새로 만듦) */
    @PostMapping("/sample-history")
    public ApiResponse<Map<String, Object>> createSamples(@RequestHeader(ADMIN) String admin,
                                                          @RequestBody(required = false) SampleHistoryRequest request) {
        return ApiResponse.ok("시연용 지난 기록을 만들었습니다.", samples.regenerate(request == null ? null : request.days()));
    }

    @DeleteMapping("/sample-history")
    public ApiResponse<Map<String, Object>> deleteSamples(@RequestHeader(ADMIN) String admin) {
        return ApiResponse.ok("시연용 지난 기록을 지웠습니다.", samples.delete());
    }
}
