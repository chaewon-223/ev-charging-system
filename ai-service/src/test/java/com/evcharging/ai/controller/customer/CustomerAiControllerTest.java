package com.evcharging.ai.controller.customer;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evcharging.ai.client.GemmaClient;
import com.evcharging.ai.client.PolicyClient;
import com.evcharging.ai.exception.GlobalExceptionHandler;
import com.evcharging.ai.service.customer.FaqAssistantService;
import com.evcharging.ai.service.customer.FaqKnowledge;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = CustomerAiController.class)
@Import({FaqAssistantService.class, FaqKnowledge.class, GlobalExceptionHandler.class})
class CustomerAiControllerTest {
    @Autowired MockMvc mvc;
    @MockitoBean GemmaClient gemma;
    @MockitoBean PolicyClient policy;

    @Test
    void 도움말로_답하고_snake_case로_보낸다() throws Exception {
        given(policy.policy()).willReturn(Map.of("fast_price_per_kwh", 350, "slow_price_per_kwh", 250, "battery_kwh", 64));
        given(gemma.chat(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.anyInt()))
                .willReturn("급속은 350원/kWh예요.");
        given(gemma.model()).willReturn("gemma3:1b");

        mvc.perform(post("/api/ai/faq").header("X-User-Id", 1).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"요금 얼마야\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.answer").value("급속은 350원/kWh예요."))
                .andExpect(jsonPath("$.data.ai_available").value(true))
                .andExpect(jsonPath("$.data.sources[0].question").value("요금은 얼마인가요?"));
    }

    @Test
    void 로그인_헤더가_없으면_401() throws Exception {
        mvc.perform(post("/api/ai/faq").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"요금\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error_code").value("LOGIN_REQUIRED"));
    }

    @Test
    void 빈_질문은_422() throws Exception {
        mvc.perform(post("/api/ai/faq").header("X-User-Id", 1).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\" \"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.error_code").value("INVALID_INPUT"));
    }
}
