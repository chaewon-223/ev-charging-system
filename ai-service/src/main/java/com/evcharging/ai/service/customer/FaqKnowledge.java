package com.evcharging.ai.service.customer;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 도움말(resources/customer/faq.txt)을 읽어 둔다. 답의 숫자는 {정책이름|단위} 자리에 서버 설정값을 넣어 만든다.
 * 정책 값은 환경변수라 시연 모드에서 바뀌므로 도움말 글에 숫자를 직접 쓰지 않는다.
 */
@Component
public class FaqKnowledge {
    static final String MISSING = "(설정값을 불러오지 못함)";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([a-z_]+)\\|(min|sec|won|num)}");

    /** category: 분류, question: 화면의 질문과 같은 글, keywords: 찾기용 낱말, answer: {..} 자리가 남은 원문 */
    public record Entry(String category, String question, List<String> keywords, String answer) {}

    private final List<Entry> entries;

    public FaqKnowledge() {
        try (InputStream in = getClass().getResourceAsStream("/customer/faq.txt")) {
            if (in == null) {
                throw new IllegalStateException("customer/faq.txt 가 없습니다.");
            }
            this.entries = parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<Entry> entries() {
        return entries;
    }

    static List<Entry> parse(String text) {
        List<Entry> out = new ArrayList<>();
        String category = "";
        String question = null;
        List<String> keywords = List.of();
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.startsWith("## ")) {
                category = line.substring(3).strip();
            } else if (line.startsWith("Q:")) {
                question = line.substring(2).strip();
                keywords = List.of();
            } else if (line.startsWith("K:")) {
                keywords = List.of(line.substring(2).strip().split("\\s+"));
            } else if (line.startsWith("A:") && question != null) {
                out.add(new Entry(category, question, keywords, line.substring(2).strip()));
                question = null;
            }
        }
        return List.copyOf(out);
    }

    /** {slot_minutes|min} → "30분" 처럼 설정값을 넣는다. 못 받은 값은 MISSING. */
    static String fill(String template, Map<String, Object> policy) {
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            Object value = policy.get(m.group(1));
            String text = value instanceof Number n ? format(n, m.group(2)) : MISSING;
            m.appendReplacement(sb, Matcher.quoteReplacement(text));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String format(Number n, String unit) {
        return switch (unit) {
            case "min" -> minutes(n.longValue());
            case "sec" -> seconds(n.longValue());
            case "won" -> String.format("%,d원", n.longValue());
            default -> n.doubleValue() == Math.rint(n.doubleValue()) ? String.valueOf(n.longValue()) : n.toString();
        };
    }

    /** 90 → "1시간 30분" (화면의 formatMinutes와 같게) */
    static String minutes(long m) {
        long h = m / 60;
        return h > 0 ? h + "시간" + (m % 60 != 0 ? " " + m % 60 + "분" : "") : m + "분";
    }

    /** 45 → "45초", 90 → "1분 30초", 32400 → "9시간" (화면의 formatSeconds와 같게) */
    static String seconds(long s) {
        if (s < 60) return s + "초";
        if (s % 60 != 0) return s / 60 + "분 " + s % 60 + "초";
        return minutes(s / 60);
    }
}
