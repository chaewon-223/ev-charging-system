package com.evcharging.ai.controller;

import com.evcharging.ai.client.GemmaClient;
import com.evcharging.ai.dto.ApiResponse;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 고객 화면용 AI 연결 상태 (손님 nginx의 /api/ai/ 로 연결). 고객 AI 도우미 화면에서 쓴다. */
@RestController
public class AiStatusController {
    private final GemmaClient gemma;

    public AiStatusController(GemmaClient gemma) {
        this.gemma = gemma;
    }

    @GetMapping("/api/ai/status")
    public ApiResponse<Map<String, Object>> status() {
        return ApiResponse.ok("AI 상태를 조회했습니다.", gemma.status());
    }
}
