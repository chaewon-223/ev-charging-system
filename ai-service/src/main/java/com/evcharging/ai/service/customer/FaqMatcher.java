package com.evcharging.ai.service.customer;

import com.evcharging.ai.service.customer.FaqKnowledge.Entry;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 질문과 관련된 도움말 항목 고르기. 작은 모델(gemma3:1b)은 글이 길면 엉뚱한 항목을 섞어 답하므로
 * 관련 항목 몇 개만 넘긴다. 한국어는 낱말 끝이 바뀌므로(늦으면·늦었어요) 두 글자씩 잘라 비교하고,
 * 여러 항목에 다 나오는 글자(예약, 나요)는 가볍게 센다.
 */
public final class FaqMatcher {
    /** 이보다 점수가 낮으면 관련 항목이 없다고 본다 */
    static final double MIN_SCORE = 3.0;
    /** 1등 점수의 이 비율 이상인 항목만 같이 넘긴다 */
    static final double KEEP_RATIO = 0.6;
    /**
     * 찾기용 낱말 중 충전과 상관없는 질문에도 흔히 나오는 것. 질문에 이것만 맞으면 관련 없다고 본다
     * ("오늘 날씨 어때?", "점심 메뉴 추천해줘"가 도움말에 걸리지 않게).
     */
    static final Set<String> GENERIC = Set.of("오늘", "내일", "추천", "시간", "날짜", "몇시", "지난", "얼마나",
            "끝", "찾기", "위치", "추가", "미리", "일찍", "알려", "기록", "남은", "오래", "최대", "제한", "순서", "자주");

    private FaqMatcher() {
    }

    record Scored(Entry entry, double score) {}

    /** 관련 높은 순으로 최대 limit개. 관련 항목이 없으면 빈 목록. */
    public static List<Entry> top(String question, List<Entry> entries, int limit) {
        List<Scored> scored = scoreAll(question, entries);
        if (scored.isEmpty() || scored.get(0).score() < MIN_SCORE || !aboutService(question, entries)) {
            return List.of();
        }
        double best = scored.get(0).score();
        return scored.stream().filter(s -> s.score() >= best * KEEP_RATIO).limit(limit).map(Scored::entry).toList();
    }

    static List<Scored> scoreAll(String question, List<Entry> entries) {
        String q = normalize(question);
        Set<String> qGrams = grams(q);
        List<String> heads = entries.stream().map(e -> normalize(e.question() + String.join("", e.keywords()))).toList();
        List<String> bodies = entries.stream().map(e -> normalize(e.answer().replaceAll("\\{[^}]*}", ""))).toList();
        int n = entries.size();
        return java.util.stream.IntStream.range(0, n).mapToObj(i -> {
            double score = 0;
            for (String g : qGrams) {
                int df = 0;
                for (int j = 0; j < n; j++) {
                    if (heads.get(j).contains(g) || bodies.get(j).contains(g)) df++;
                }
                double idf = Math.log((n + 1.0) / (df + 0.5));
                if (heads.get(i).contains(g)) score += 2 * idf;
                else if (bodies.get(i).contains(g)) score += idf;
            }
            for (String k : entries.get(i).keywords()) {
                String kn = normalize(k);
                if (!kn.isEmpty() && q.contains(kn)) score += kn.length() >= 2 ? 2 : 1;
            }
            return new Scored(entries.get(i), score);
        }).filter(s -> s.score() > 0)
                .sorted(Comparator.comparingDouble(Scored::score).reversed())
                .toList();
    }

    /** 질문에 도움말의 찾기용 낱말(흔한 낱말 제외)이 하나라도 있는지 */
    static boolean aboutService(String question, List<Entry> entries) {
        String q = normalize(question);
        return entries.stream().flatMap(e -> e.keywords().stream())
                .filter(k -> !GENERIC.contains(k))
                .map(FaqMatcher::normalize)
                .anyMatch(k -> !k.isEmpty() && q.contains(k));
    }

    static String normalize(String s) {
        return s.toLowerCase().replaceAll("[^0-9a-z가-힣]", "");
    }

    /** 두 글자씩 (한 글자뿐이면 그 글자) */
    static Set<String> grams(String s) {
        Set<String> out = new HashSet<>();
        if (s.length() == 1) out.add(s);
        for (int i = 0; i + 2 <= s.length(); i++) out.add(s.substring(i, i + 2));
        return out;
    }
}
