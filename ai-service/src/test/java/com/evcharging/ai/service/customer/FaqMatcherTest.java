package com.evcharging.ai.service.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 실제 도움말(faq.txt)로 손님이 할 법한 질문이 맞는 항목을 1등으로 찾는지 본다 */
class FaqMatcherTest {
    private static final List<FaqKnowledge.Entry> ENTRIES = new FaqKnowledge().entries();

    private static List<String> top(String q) {
        return FaqMatcher.top(q, ENTRIES, 3).stream().map(FaqKnowledge.Entry::question).toList();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "늦으면 어떻게 돼요?                 | 늦으면 어떻게 되나요? (미방문)",
            "노쇼하면 패널티 있어?               | 늦으면 어떻게 되나요? (미방문)",
            "요금 얼마야                         | 요금은 얼마인가요?",
            "충전 가격이 궁금해요                | 요금은 얼마인가요?",
            "예약 취소하면 횟수 돌려받아?        | 예약을 취소하면 횟수가 돌아오나요?",
            "충전 시간 연장 돼?                  | 충전 시간을 늘릴 수 있나요?",
            "대기 순번은 어디서 봐?              | 대기하면 어떻게 되나요?",
            "충전기가 작동을 안 해요             | 충전기가 고장 났어요.",
            "하루에 몇 번 예약 가능해?           | 하루에 몇 번, 얼마나 오래 쓸 수 있나요?",
            "내일 예약도 돼?                     | 언제 예약할 수 있나요?",
            "충전 끝나고 차 언제까지 빼야 해?    | 충전이 끝나면 무엇을 해야 하나요?",
            "도착하면 뭐 눌러야 해?              | 도착하면 무엇을 해야 하나요?",
            "자리가 다 찼는데 어떡해             | 원하는 시간이 꽉 찼어요.",
            "즐겨찾기 어떻게 해?                 | 자주 가는 충전소를 쉽게 찾고 싶어요.",
            "완충하려면 몇 시간 걸려?            | 얼마나 예약해야 할지 모르겠어요.",
            "알림은 어디서 봐?                   | 알림은 어떻게 받나요?",
    })
    void 맞는_항목이_1등(String question, String expected) {
        List<String> found = top(question);
        assertTrue(!found.isEmpty(), "관련 항목 없음: " + question);
        assertEquals(expected, found.get(0), question + " → " + found);
    }

    @ParameterizedTest
    @ValueSource(strings = {"오늘 날씨 어때?", "점심 메뉴 추천해줘", "안녕", "오늘 기분 어때"})
    void 상관없는_질문은_없음(String question) {
        assertEquals(List.of(), top(question), question);
    }

    @ParameterizedTest
    @ValueSource(strings = {"요금 얼마야", "늦으면 어떻게 돼요?"})
    void 최대_3개(String question) {
        assertTrue(top(question).size() <= 3);
    }
}
