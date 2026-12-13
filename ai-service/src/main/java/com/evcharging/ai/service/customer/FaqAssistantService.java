package com.evcharging.ai.service.customer;

import com.evcharging.ai.client.GemmaClient;
import com.evcharging.ai.client.PolicyClient;
import com.evcharging.ai.dto.customer.FaqAnswerResponse;
import com.evcharging.ai.dto.customer.FaqAnswerResponse.Source;
import com.evcharging.ai.exception.ApiException;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 고객 AI 도우미(도움말 챗봇): 질문 → 관련 도움말 항목 고르기 → 숫자를 서버 설정값으로 채우기 → Gemma가 쉽게 설명.
 * 답의 내용과 숫자는 도움말에서만 나오게 하고(AI가 규칙을 지어내지 않게), AI가 꺼져 있어도 관련 도움말 원문은 보여 준다.
 */
@Service
public class FaqAssistantService {
    static final String SYSTEM = """
            너는 전기차 충전기 예약 사이트의 도움말 상담원이다.
            [도움말]에 적힌 내용만으로 답하고, 도움말에 없는 규칙이나 숫자는 지어내지 않는다.
            도움말로 답할 수 없으면 "도움말에서 찾을 수 없는 내용이에요."라고만 말한다.
            손님의 개인 예약·충전 기록은 볼 수 없다. 내 예약이 언제인지 같은 질문에는 [내 예약] 메뉴를 보라고 안내한다.
            한국어 존댓말로 답한다.
            """;
    static final String FORMAT = """
            [답하는 방법]
            질문에 대한 답을 2~3문장으로 짧게 쓴다. 숫자와 메뉴 이름([충전] 등)은 도움말에 적힌 그대로 쓴다.
            표·영어·굵은 글씨(**)·목록 기호는 쓰지 않는다.
            """;
    static final String NO_MATCH = "도움말에서 관련 내용을 찾지 못했어요. 다른 말로 물어보거나 아래 도움말 목록을 확인해 주세요.";
    static final int MAX_QUESTION = 200;
    /** AI에게 넘길 도움말 항목 수 (작은 모델은 적을수록 정확하다) */
    static final int MAX_SOURCES = 3;

    private final FaqKnowledge knowledge;
    private final PolicyClient policyClient;
    private final GemmaClient gemma;

    public FaqAssistantService(FaqKnowledge knowledge, PolicyClient policyClient, GemmaClient gemma) {
        this.knowledge = knowledge;
        this.policyClient = policyClient;
        this.gemma = gemma;
    }

    public FaqAnswerResponse ask(String rawQuestion) {
        String question = rawQuestion == null ? "" : rawQuestion.strip();
        if (question.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT", "질문을 입력하세요.");
        }
        if (question.length() > MAX_QUESTION) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT",
                    "질문은 " + MAX_QUESTION + "자 이내로 입력하세요.");
        }
        List<FaqKnowledge.Entry> found = FaqMatcher.top(question, knowledge.entries(), MAX_SOURCES);
        if (found.isEmpty()) {
            return new FaqAnswerResponse(question, NO_MATCH, false, true, null, gemma.model(), 0, List.of());
        }
        Map<String, Object> policy = policyClient.policy();
        List<Source> sources = found.stream()
                .map(e -> new Source(e.category(), e.question(), FaqKnowledge.fill(e.answer(), policy)))
                .toList();

        long started = System.currentTimeMillis();
        String answer = null;
        String error = null;
        try {
            answer = clean(gemma.chat(SYSTEM, prompt(question, sources), 0.2, 300));
        } catch (ApiException e) {
            error = e.getMessage();
        }
        return new FaqAnswerResponse(question, answer, true, answer != null, error, gemma.model(),
                System.currentTimeMillis() - started, sources);
    }

    static String prompt(String question, List<Source> sources) {
        StringBuilder sb = new StringBuilder("[도움말]\n");
        for (Source s : sources) {
            sb.append("질문: ").append(s.question()).append('\n').append("답: ").append(s.answer()).append("\n\n");
        }
        return sb.append("[손님 질문]\n").append(question).append("\n\n").append(FORMAT).toString();
    }

    /** 작은 모델이 지시를 어기고 넣는 굵은 글씨·목록 기호를 지운다 */
    static String clean(String text) {
        return text.replace("**", "").replaceAll("(?m)^\\s*[-*•]\\s+", "").strip();
    }
}
