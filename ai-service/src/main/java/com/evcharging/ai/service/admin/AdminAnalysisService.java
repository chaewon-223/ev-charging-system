package com.evcharging.ai.service.admin;

import com.evcharging.ai.client.GemmaClient;
import com.evcharging.ai.client.InternalClient;
import com.evcharging.ai.dto.admin.AnalysisResponse;
import com.evcharging.ai.exception.ApiException;
import java.time.LocalDate;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 관리자 AI 분석: 질문 → 기간 읽기 → 예약·충전 서비스에서 통계 받기 → 한국어 데이터로 정리 → Gemma가 브리핑.
 * 숫자는 코드가 세고 AI는 해석만 한다. AI가 꺼져 있어도 근거 데이터는 보여 준다.
 */
@Service
public class AdminAnalysisService {
    static final String SYSTEM = """
            너는 전기차 충전소 운영 관리자를 돕는 데이터 분석 비서다.
            [데이터]에 있는 숫자와 사실만 쓰고, 데이터에 없는 내용은 "데이터에 없음"이라고 말한다.
            숫자는 데이터에 적힌 값을 그대로 옮기고 새로 계산하지 않는다. 한국어 존댓말로 답한다.
            """;
    /** 답 모양 (질문 바로 뒤에 붙임). 예시 문장을 넣으면 작은 모델이 예시의 숫자를 베껴서 넣지 않는다. */
    static final String FORMAT = """
            [답하는 방법]
            1. 첫 줄: 질문에 대한 핵심 답 한 문장 (숫자 포함)
            2. 그다음 근거 2~3줄, 각 줄은 "- "로 시작하고 데이터의 숫자를 넣는다 (한 줄은 짧게)
            3. 마지막 줄: "조치 제안: "으로 시작해 관리자가 할 일 1개 (한 문장)
            표·영어·굵은 글씨(**)는 쓰지 않는다. [데이터]의 숫자와 이름을 그대로 쓴다.
            """;

    /** 질문 낱말 → 보여 줄 데이터 줄([...] 이름). 해당 없으면 전부. */
    private static final List<Map.Entry<List<String>, List<String>>> TOPICS = List.of(
            Map.entry(List.of("문제", "이슈", "사고", "말썽", "불편"),
                    List.of("문제 합계", "고장 신고", "차량 미이동 경고", "미방문", "미방문 많은 시간대", "미방문 많은 충전기 TOP3", "최근 고장 신고", "지금 상태")),
            Map.entry(List.of("고장", "신고", "점검", "수리", "케이블"),
                    List.of("고장 신고", "최근 고장 신고", "지금 상태")),
            Map.entry(List.of("미방문", "노쇼", "안 와", "안 온", "불참"),
                    List.of("미방문", "미방문 많은 시간대", "미방문 많은 충전기 TOP3", "미방문 많은 회원", "날짜별 예약(취소 제외)")),
            Map.entry(List.of("미이동", "이동", "안 빼", "방치"),
                    List.of("차량 미이동 경고")),
            Map.entry(List.of("많았", "붐", "몰리", "이용자", "언제", "시간대", "요일", "피크", "혼잡", "인기"),
                    List.of("예약 많은 시간대 TOP3", "시간대별 예약(취소 제외)", "요일별 예약(취소 제외)", "날짜별 예약(취소 제외)", "충전소별", "예약 많은 충전기 TOP5")),
            Map.entry(List.of("충전량", "요금", "매출", "수익", "kWh", "돈", "전력"),
                    List.of("충전", "충전소별", "종류별 예약(취소 제외)")),
            Map.entry(List.of("대기"), List.of("대기 신청")),
            Map.entry(List.of("회원", "사람", "누가"), List.of("미방문 많은 회원", "차량 미이동 경고")));

    private static final int MAX_QUESTION = 300;

    private final InternalClient internal;
    private final GemmaClient gemma;

    public AdminAnalysisService(InternalClient internal, GemmaClient gemma) {
        this.internal = internal;
        this.gemma = gemma;
    }

    private static final int MAX_CHARTS = 3;

    /**
     * 질문과 관련된 데이터 줄 이름들. "요약·전체·운영"처럼 넓은 질문이나 낱말이 안 맞으면 null(전부).
     */
    static Set<String> tags(String question) {
        String q = question.replace(" ", "");
        if (q.matches(".*(요약|전체|전반|브리핑|운영|정리|분석해|어땠).*")) return null;
        Set<String> tags = new LinkedHashSet<>(List.of("기간", "예약"));
        for (Map.Entry<List<String>, List<String>> t : TOPICS) {
            if (t.getKey().stream().anyMatch(k -> q.contains(k.replace(" ", "")))) tags.addAll(t.getValue());
        }
        if (tags.size() == 2 && q.matches(".*(충전소|어디|충전기).*")) tags.addAll(List.of("충전소별", "예약 많은 충전기 TOP5"));
        return tags.size() == 2 ? null : tags;
    }

    /** 질문과 관련된 줄만 남긴다 (작은 모델이 엉뚱한 숫자를 고르지 않게). [기간]·[예약]은 항상 넣는다. */
    static List<String> relevant(String question, List<String> lines) {
        Set<String> tags = tags(question);
        if (tags == null) return lines;
        return lines.stream().filter(l -> tags.contains(l.substring(1, Math.max(1, l.indexOf(']'))))).toList();
    }

    /** 질문과 관련된 그래프 (최대 3개, 질문 주제에 적힌 순서대로). 넓은 질문이면 "요약" 그래프. */
    static List<StatsFormatter.Chart> charts(String question, List<StatsFormatter.TaggedChart> all) {
        Set<String> tags = tags(question);
        List<String> want = tags == null ? List.of("요약") : List.copyOf(tags);
        return all.stream()
                .filter(c -> c.tags().stream().anyMatch(want::contains))
                .sorted(java.util.Comparator.comparingInt(c -> c.tags().stream().mapToInt(want::indexOf)
                        .filter(k -> k >= 0).min().orElse(Integer.MAX_VALUE)))
                .map(StatsFormatter.TaggedChart::chart).limit(MAX_CHARTS).toList();
    }

    public AnalysisResponse analyze(String rawQuestion) {
        String question = rawQuestion == null ? "" : rawQuestion.strip();
        if (question.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT", "질문을 입력하세요.");
        }
        if (question.length() > MAX_QUESTION) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT", "질문은 " + MAX_QUESTION + "자 이내로 입력하세요.");
        }
        PeriodParser.Period period = PeriodParser.parse(question, LocalDate.now(PeriodParser.KST));
        Map<String, Object> res = internal.reservationStats(period.from(), period.to());
        Map<String, Object> chg = internal.chargingStats(period.from(), period.to());
        StatsFormatter.Result data = StatsFormatter.format(period, res, chg);

        List<String> lines = relevant(question, data.lines());
        long started = System.currentTimeMillis();
        String answer = null;
        String error = null;
        try {
            answer = gemma.chat(SYSTEM, "[데이터]\n" + String.join("\n", lines) + "\n\n[질문]\n" + question
                    + "\n\n" + FORMAT, 0.2, 600);
        } catch (ApiException e) {
            error = e.getMessage();
        }
        return new AnalysisResponse(question, period.label(), answer, answer != null, error, gemma.model(),
                System.currentTimeMillis() - started, data.facts(), charts(question, data.charts()), lines);
    }
}
