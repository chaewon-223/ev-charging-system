package com.evcharging.ai.dto.customer;

import java.util.List;

/**
 * 고객 AI 도우미의 답.
 * matched=false: 관련 도움말이 없어 AI를 부르지 않고 안내 문장(answer)만 보냄.
 * ai_available=false: AI 연결이 안 됨 (answer=null, ai_error에 이유). 이때도 sources(관련 도움말 원문)는 보여 준다.
 */
public record FaqAnswerResponse(String question, String answer, boolean matched, boolean aiAvailable, String aiError,
                                String model, long elapsedMs, List<Source> sources) {

    /** 답의 근거가 된 도움말 항목 (question은 도움말 화면의 질문과 같은 글, answer는 숫자를 채운 원문) */
    public record Source(String category, String question, String answer) {}
}
