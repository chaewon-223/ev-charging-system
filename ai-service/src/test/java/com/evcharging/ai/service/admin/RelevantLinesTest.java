package com.evcharging.ai.service.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class RelevantLinesTest {
    private final List<String> lines = List.of("[기간] 최근 7일", "[예약] 전체 10건", "[미방문] 2건",
            "[예약 많은 시간대 TOP3] 18시 5건", "[충전] 8건", "[고장 신고] 3건", "[최근 고장 신고] A-03",
            "[지금 상태] 점검 없음", "[충전소별] 한국공학대", "[문제 합계] 7건", "[차량 미이동 경고] 2건");

    @Test
    void 고장_질문은_고장_줄만() {
        assertEquals(List.of("[기간] 최근 7일", "[예약] 전체 10건", "[고장 신고] 3건", "[최근 고장 신고] A-03", "[지금 상태] 점검 없음"),
                AdminAnalysisService.relevant("고장 신고가 많은 충전기는 어디야?", lines));
    }

    @Test
    void 문제_질문은_합계와_문제_줄() {
        List<String> r = AdminAnalysisService.relevant("최근 일주일 문제 발생한 거 얼마나 있어?", lines);
        assertEquals(true, r.contains("[문제 합계] 7건"));
        assertEquals(false, r.contains("[충전] 8건"));
    }

    @Test
    void 요약이나_모르는_질문은_전부() {
        assertEquals(lines, AdminAnalysisService.relevant("지난주 운영 요약해줘", lines));
        assertEquals(lines, AdminAnalysisService.relevant("음 어떤가요", lines));
    }

    @Test
    void 충전소_질문은_충전소별() {
        assertEquals(true, AdminAnalysisService.relevant("어느 충전소가 제일 바빠?", lines).contains("[충전소별] 한국공학대"));
    }
}
