package com.evcharging.ai.controller.customer;

import com.evcharging.ai.dto.ApiResponse;
import com.evcharging.ai.dto.customer.FaqAnswerResponse;
import com.evcharging.ai.dto.customer.FaqAskRequest;
import com.evcharging.ai.service.customer.FaqAssistantService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 고객 AI 도우미 (손님 nginx의 /api/ai/ 로 연결). X-User-Id는 nginx가 로그인 확인 후 넣는다 → 없으면 401.
 */
@RestController
@RequestMapping("/api/ai")
public class CustomerAiController {
    private static final String USER = "X-User-Id";
    private final FaqAssistantService faq;

    public CustomerAiController(FaqAssistantService faq) {
        this.faq = faq;
    }

    /** 도움말 챗봇: 도움말(FAQ) 내용으로만 답한다 */
    @PostMapping("/faq")
    public ApiResponse<FaqAnswerResponse> ask(@RequestHeader(USER) Integer userId, @RequestBody FaqAskRequest request) {
        FaqAnswerResponse r = faq.ask(request.question());
        String message = !r.matched() ? "관련 도움말을 찾지 못했습니다."
                : r.aiAvailable() ? "AI가 답했습니다." : "AI에 연결하지 못해 관련 도움말만 보여 드려요.";
        return ApiResponse.ok(message, r);
    }
}
