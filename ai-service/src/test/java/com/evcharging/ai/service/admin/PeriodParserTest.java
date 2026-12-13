package com.evcharging.ai.service.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class PeriodParserTest {
    private final LocalDate today = LocalDate.of(2026, 12, 13); // 일요일

    @Test
    void 기간이_없으면_오늘_포함_최근_7일() {
        var p = PeriodParser.parse("언제 이용자가 많았어?", today);
        assertEquals(LocalDate.of(2026, 12, 7), p.fromDate());
        assertEquals(LocalDate.of(2026, 12, 14), p.toDateExclusive());
        assertTrue(p.label().contains("기본값"));
    }

    @Test
    void 오늘_어제() {
        assertEquals(1, PeriodParser.parse("오늘 문제 있었어?", today).days());
        assertEquals(LocalDate.of(2026, 12, 12), PeriodParser.parse("어제 미방문", today).fromDate());
    }

    @Test
    void 이번주는_월요일부터_지난주는_월부터_일까지() {
        var thisWeek = PeriodParser.parse("이번 주 예약", today);
        assertEquals(LocalDate.of(2026, 12, 7), thisWeek.fromDate());
        var lastWeek = PeriodParser.parse("지난주 고장 신고", today);
        assertEquals(LocalDate.of(2026, 11, 30), lastWeek.fromDate());
        assertEquals(LocalDate.of(2026, 12, 7), lastWeek.toDateExclusive());
    }

    @Test
    void 숫자_일_주_한달() {
        assertEquals(14, PeriodParser.parse("최근 14일 분석해줘", today).days());
        assertEquals(14, PeriodParser.parse("최근 2주", today).days());
        assertEquals(30, PeriodParser.parse("한 달 동안", today).days());
        assertEquals(90, PeriodParser.parse("최근 500일", today).days());
    }

    @Test
    void 날짜_표현_12월_3일은_3일치로_읽지_않는다() {
        assertTrue(PeriodParser.parse("12월 3일에 무슨 일 있었어?", today).label().contains("기본값"));
    }
}
