package com.evcharging.ai.service.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.evcharging.ai.client.GemmaClient;
import com.evcharging.ai.client.PolicyClient;
import com.evcharging.ai.dto.customer.FaqAnswerResponse;
import com.evcharging.ai.exception.ApiException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class FaqAssistantServiceTest {
    private static final FaqKnowledge KNOWLEDGE = new FaqKnowledge();

    /** Gemma 대신: 받은 글을 기억하고 정해 둔 답을 돌려준다 (answer=null이면 연결 실패) */
    static class FakeGemma extends GemmaClient {
        final String answer;
        String lastPrompt;
        int calls;

        FakeGemma(String answer) {
            super("http://localhost:1", "gemma3:1b", 1);
            this.answer = answer;
        }

        @Override
        public String chat(String system, String user, double temperature, int maxTokens) {
            calls++;
            lastPrompt = user;
            if (answer == null) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", "AI(Gemma)에 연결할 수 없습니다.");
            }
            return answer;
        }
    }

    static class FakePolicy extends PolicyClient {
        FakePolicy() {
            super("http://localhost:1", "http://localhost:1");
        }

        @Override
        public Map<String, Object> policy() {
            return Map.of("no_show_grace_seconds", 300, "fast_price_per_kwh", 350, "slow_price_per_kwh", 250,
                    "battery_kwh", 64, "move_grace_seconds", 600, "next_move_grace_seconds", 300);
        }
    }

    @Test
    void 관련_도움말과_설정값을_AI에_넘긴다() {
        FakeGemma gemma = new FakeGemma("**예약 시작 후 5분 안에** 방문 확인을 해야 해요.");
        FaqAnswerResponse r = new FaqAssistantService(KNOWLEDGE, new FakePolicy(), gemma).ask("늦으면 어떻게 돼요?");

        assertTrue(r.matched());
        assertTrue(r.aiAvailable());
        assertEquals("예약 시작 후 5분 안에 방문 확인을 해야 해요.", r.answer());   // ** 지움
        assertEquals("늦으면 어떻게 되나요? (미방문)", r.sources().get(0).question());
        assertTrue(r.sources().get(0).answer().contains("5분 안에"));
        assertTrue(gemma.lastPrompt.contains("5분 안에"));            // 숫자는 서버 설정값으로 채워서 넘김
        assertFalse(gemma.lastPrompt.contains("{"));
        assertTrue(gemma.lastPrompt.contains("[손님 질문]\n늦으면 어떻게 돼요?"));
    }

    @Test
    void AI가_꺼져도_관련_도움말은_보낸다() {
        FaqAnswerResponse r = new FaqAssistantService(KNOWLEDGE, new FakePolicy(), new FakeGemma(null)).ask("요금 얼마야");

        assertTrue(r.matched());
        assertFalse(r.aiAvailable());
        assertNull(r.answer());
        assertTrue(r.aiError().contains("연결할 수 없습니다"));
        assertEquals("요금은 얼마인가요?", r.sources().get(0).question());
        assertTrue(r.sources().get(0).answer().contains("350원/kWh"));
    }

    @Test
    void 상관없는_질문은_AI를_부르지_않는다() {
        FakeGemma gemma = new FakeGemma("답");
        FaqAnswerResponse r = new FaqAssistantService(KNOWLEDGE, new FakePolicy(), gemma).ask("오늘 날씨 어때?");

        assertFalse(r.matched());
        assertEquals(FaqAssistantService.NO_MATCH, r.answer());
        assertEquals(0, gemma.calls);
        assertTrue(r.sources().isEmpty());
    }

    @Test
    void 빈_질문과_긴_질문은_거절() {
        FaqAssistantService s = new FaqAssistantService(KNOWLEDGE, new FakePolicy(), new FakeGemma("답"));
        assertThrows(ApiException.class, () -> s.ask("  "));
        assertThrows(ApiException.class, () -> s.ask("가".repeat(FaqAssistantService.MAX_QUESTION + 1)));
    }

    @Test
    void 목록_기호를_지운다() {
        assertEquals("첫째\n둘째", FaqAssistantService.clean("- 첫째\n* 둘째"));
    }
}
