package com.evcharging.ai.service.admin;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 질문에서 기간을 읽는다 (한국 날짜 기준, 끝은 포함하지 않음).
 * AI에게 기간을 맡기지 않고 코드로 정해야 숫자가 틀리지 않는다. 기간이 없으면 최근 7일.
 */
public final class PeriodParser {
    public static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final int MAX_DAYS = 90;
    private static final Pattern DAYS = Pattern.compile("(\\d{1,3})\\s*일");
    private static final Pattern WEEKS = Pattern.compile("(\\d{1,2})\\s*주");
    private static final DateTimeFormatter MD = DateTimeFormatter.ofPattern("M/d");

    private PeriodParser() {}

    public record Period(LocalDate fromDate, LocalDate toDateExclusive, String label) {
        public Instant from() { return fromDate.atStartOfDay(KST).toInstant(); }
        public Instant to() { return toDateExclusive.atStartOfDay(KST).toInstant(); }
        public long days() { return toDateExclusive.toEpochDay() - fromDate.toEpochDay(); }
    }

    public static Period parse(String question, LocalDate today) {
        String q = question == null ? "" : question.replace(" ", "");
        LocalDate tomorrow = today.plusDays(1);
        LocalDate monday = today.with(DayOfWeek.MONDAY);

        if (q.contains("오늘")) return of(today, tomorrow, "오늘");
        if (q.contains("어제")) return of(today.minusDays(1), today, "어제");
        if (q.contains("지난주") || q.contains("저번주")) return of(monday.minusWeeks(1), monday, "지난주");
        if (q.contains("이번주")) return of(monday, tomorrow, "이번 주");
        if (q.contains("지난달") || q.contains("저번달")) {
            LocalDate first = today.withDayOfMonth(1);
            return of(first.minusMonths(1), first, "지난달");
        }
        if (q.contains("이번달")) return of(today.withDayOfMonth(1), tomorrow, "이번 달");
        if (q.contains("한달") || q.contains("한개월") || q.contains("1개월")) return last(today, 30);
        if (q.contains("일주일") || q.contains("한주")) return last(today, 7);
        if (q.contains("보름")) return last(today, 15);
        Matcher d = DAYS.matcher(q);
        if (d.find() && !q.contains("월" + d.group(1) + "일")) return last(today, Integer.parseInt(d.group(1)));
        Matcher w = WEEKS.matcher(q);
        if (w.find()) return last(today, Integer.parseInt(w.group(1)) * 7);
        Period p = last(today, 7);
        return new Period(p.fromDate(), p.toDateExclusive(), p.label() + " (기간을 말하지 않아 기본값)");
    }

    /** 오늘을 포함한 최근 n일 */
    private static Period last(LocalDate today, int n) {
        int days = Math.max(1, Math.min(MAX_DAYS, n));
        return of(today.minusDays(days - 1L), today.plusDays(1), "최근 " + days + "일");
    }

    private static Period of(LocalDate from, LocalDate toExclusive, String name) {
        String range = from.equals(toExclusive.minusDays(1))
                ? from.format(MD) : from.format(MD) + " ~ " + toExclusive.minusDays(1).format(MD);
        return new Period(from, toExclusive, name + " " + range);
    }
}
