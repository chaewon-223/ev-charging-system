package com.evcharging.ai.service.admin;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 서비스들이 계산한 통계를 Gemma가 읽기 쉬운 한국어 줄로 바꾼다.
 * 숫자는 모두 여기(코드)에서 정해지고, AI는 해석만 한다. 화면의 "근거 데이터"에도 이 줄을 그대로 보여 준다.
 */
public final class StatsFormatter {
    private static final String[] WEEKDAY = {"", "일", "월", "화", "수", "목", "금", "토"}; // MySQL dayofweek: 1=일
    private static final Map<String, String> TYPE = Map.of("FAST", "급속", "SLOW", "완속");
    private static final Map<String, String> REPORT_TYPE = Map.of(
            "BROKEN", "고장", "CABLE", "케이블 손상", "BLOCKED", "주차 방해", "OTHER", "기타");
    private static final Map<String, String> WAITING = Map.of(
            "WAITING", "대기 중", "ASSIGNED", "자동 배정", "CANCELLED", "취소", "EXPIRED", "만료");

    private StatsFormatter() {}

    /** 화면 위쪽 숫자 카드 */
    public record Fact(String label, String value) {}

    /**
     * 화면 그래프. kind: column(세로 막대, 시간대·요일·날짜), bar(가로 막대, 순위).
     * bar.part: 막대 중 강조(빨강)할 부분 (예: 예약 중 미방문). note: 범례 설명.
     */
    public record Chart(String kind, String title, String note, List<Bar> bars) {}

    public record Bar(String label, long value, long part) {}

    /** tags: 이 그래프를 보여 줄 데이터 줄 이름들 (질문과 관련된 줄이 하나라도 있으면 보여 줌) */
    public record TaggedChart(List<String> tags, Chart chart) {}

    public record Result(List<String> lines, List<Fact> facts, List<TaggedChart> charts) {}

    private static final String NO_SHOW_NOTE = "빨간 부분 = 미방문";

    public static Result format(PeriodParser.Period p, Map<String, Object> res, Map<String, Object> chg) {
        Map<Integer, Map<String, Object>> chargers = new HashMap<>();
        for (Map<String, Object> c : rows(chg.get("chargers"))) chargers.put(i(c.get("charger_id")), c);
        List<String> lines = new ArrayList<>();
        List<Fact> facts = new ArrayList<>();
        List<TaggedChart> charts = new ArrayList<>();

        lines.add("[기간] " + p.label() + " (한국 시간, " + p.days() + "일)");

        Map<String, Long> status = counts(res.get("by_status"), "status");
        long total = status.values().stream().mapToLong(Long::longValue).sum();
        long done = status.getOrDefault("COMPLETED", 0L);
        long noShow = status.getOrDefault("NO_SHOW", 0L);
        long cancelled = status.getOrDefault("CANCELLED", 0L);
        long upcoming = total - done - noShow - cancelled;
        long active = total - cancelled;
        lines.add("[예약] 전체 " + total + "건 = 이용 완료 " + done + ", 미방문 " + noShow + ", 취소 " + cancelled
                + ", 예정·진행 중 " + upcoming + " / 이용한 회원 " + l(res.get("users")) + "명");
        lines.add("[미방문] " + noShow + "건 (취소를 뺀 예약 " + active + "건 중 " + pct(noShow, active) + ")");
        facts.add(new Fact("예약", total + "건"));
        facts.add(new Fact("미방문", noShow + "건 (" + pct(noShow, active) + ")"));

        List<Map<String, Object>> hours = rows(res.get("by_hour"));
        if (!hours.isEmpty()) {
            lines.add("[시간대별 예약(취소 제외)] " + hours.stream()
                    .map(h -> l(h.get("hour")) + "시 " + l(h.get("count")) + "건").collect(Collectors.joining(", ")));
            lines.add("[예약 많은 시간대 TOP3] " + hours.stream()
                    .sorted(Comparator.comparingLong((Map<String, Object> h) -> l(h.get("count"))).reversed()).limit(3)
                    .map(h -> l(h.get("hour")) + "시 " + l(h.get("count")) + "건(미방문 " + l(h.get("no_show")) + ")")
                    .collect(Collectors.joining(", ")));
            lines.add("[미방문 많은 시간대] " + hours.stream().filter(h -> l(h.get("no_show")) > 0)
                    .sorted(Comparator.comparingLong((Map<String, Object> h) -> l(h.get("no_show"))).reversed()).limit(3)
                    .map(h -> l(h.get("hour")) + "시 " + l(h.get("no_show")) + "건").collect(Collectors.joining(", ")));
            long[][] byHour = new long[24][2];
            for (Map<String, Object> h : hours) {
                byHour[i(h.get("hour"))][0] = l(h.get("count"));
                byHour[i(h.get("hour"))][1] = l(h.get("no_show"));
            }
            List<Bar> bars = new ArrayList<>();
            for (int h = 0; h < 24; h++) bars.add(new Bar(h + "시", byHour[h][0], byHour[h][1]));
            charts.add(new TaggedChart(List.of("요약", "시간대별 예약(취소 제외)", "예약 많은 시간대 TOP3", "미방문 많은 시간대"),
                    new Chart("column", "시간대별 예약", NO_SHOW_NOTE, bars)));
        }
        List<Map<String, Object>> weekdays = rows(res.get("by_weekday"));
        if (!weekdays.isEmpty()) {
            lines.add("[요일별 예약(취소 제외)] " + weekdays.stream()
                    .map(w -> WEEKDAY[i(w.get("weekday"))] + " " + l(w.get("count")) + "건").collect(Collectors.joining(", ")));
            long[] byDay = new long[8];
            for (Map<String, Object> wd : weekdays) byDay[i(wd.get("weekday"))] = l(wd.get("count"));
            List<Bar> bars = new ArrayList<>();
            for (int k : new int[] {2, 3, 4, 5, 6, 7, 1}) bars.add(new Bar(WEEKDAY[k], byDay[k], 0)); // 월~일
            charts.add(new TaggedChart(List.of("요일별 예약(취소 제외)"), new Chart("column", "요일별 예약", null, bars)));
        }
        List<Map<String, Object>> dates = rows(res.get("by_date"));
        if (!dates.isEmpty()) {
            lines.add("[날짜별 예약(취소 제외)] " + dates.stream()
                    .map(d -> shortDate(String.valueOf(d.get("date"))) + " " + l(d.get("count")) + "건(미방문 " + l(d.get("no_show")) + ")")
                    .collect(Collectors.joining(", ")));
            charts.add(new TaggedChart(List.of("날짜별 예약(취소 제외)"), new Chart("column", "날짜별 예약", NO_SHOW_NOTE,
                    dates.stream().map(d -> new Bar(shortDate(String.valueOf(d.get("date"))), l(d.get("count")), l(d.get("no_show")))).toList())));
        }

        // 충전소별: 예약·미방문·취소·예약률, 충전량·요금
        Map<String, long[]> station = new LinkedHashMap<>(); // 예약(취소 제외), 미방문, 취소, 분, 충전기 수
        for (Map<String, Object> c : chargers.values().stream().sorted(Comparator.comparingInt(c -> i(c.get("charger_id")))).toList()) {
            station.computeIfAbsent(str(c.get("station_name")), k -> new long[5])[4]++;
        }
        for (Map<String, Object> r : rows(res.get("by_charger"))) {
            long[] s = station.computeIfAbsent(stationOf(chargers, r.get("charger_id")), k -> new long[5]);
            s[0] += l(r.get("active"));
            s[1] += l(r.get("no_show"));
            s[2] += l(r.get("cancelled"));
            s[3] += l(r.get("minutes"));
        }
        Map<String, double[]> stationCharge = new LinkedHashMap<>();
        for (Map<String, Object> r : rows(chg.get("sessions_by_charger"))) {
            double[] s = stationCharge.computeIfAbsent(stationOf(chargers, r.get("charger_id")), k -> new double[2]);
            s[0] += d(r.get("kwh"));
            s[1] += d(r.get("cost"));
        }
        List<String> st = new ArrayList<>();
        station.forEach((name, s) -> {
            double[] ch = stationCharge.getOrDefault(name, new double[2]);
            st.add(name + ": 예약 " + s[0] + "건, 미방문 " + s[1] + ", 취소 " + s[2] + ", 예약률 "
                    + pct(s[3], s[4] * 24 * 60 * p.days()) + ", 충전량 " + round1(ch[0]) + "kWh, 요금 " + won(ch[1]));
        });
        if (!station.isEmpty()) {
            List<Bar> bars = new ArrayList<>();
            station.forEach((n, v) -> bars.add(new Bar(n.replace(" 충전소", ""), v[0], v[1])));
            charts.add(new TaggedChart(List.of("요약", "충전소별"), new Chart("bar", "충전소별 예약", NO_SHOW_NOTE, bars)));
            List<Bar> kwh = new ArrayList<>();
            station.keySet().forEach(n -> kwh.add(new Bar(n.replace(" 충전소", ""),
                    Math.round(stationCharge.getOrDefault(n, new double[2])[0]), 0)));
            charts.add(new TaggedChart(List.of("충전"), new Chart("bar", "충전소별 충전량 (kWh)", null, kwh)));
        }
        if (!st.isEmpty()) lines.add("[충전소별] " + String.join(" / ", st) + " (예약률 = 예약된 시간 ÷ (충전기 수 × 24시간 × 기간))");

        List<Map<String, Object>> byCharger = rows(res.get("by_charger"));
        if (!byCharger.isEmpty()) {
            lines.add("[예약 많은 충전기 TOP5] " + byCharger.stream()
                    .sorted(Comparator.comparingLong((Map<String, Object> r) -> l(r.get("active"))).reversed()).limit(5)
                    .map(r -> name(chargers, r.get("charger_id")) + " " + l(r.get("active")) + "건")
                    .collect(Collectors.joining(", ")));
            String ns = byCharger.stream().filter(r -> l(r.get("no_show")) > 0)
                    .sorted(Comparator.comparingLong((Map<String, Object> r) -> l(r.get("no_show"))).reversed()).limit(3)
                    .map(r -> name(chargers, r.get("charger_id")) + " " + l(r.get("no_show")) + "건")
                    .collect(Collectors.joining(", "));
            if (!ns.isEmpty()) lines.add("[미방문 많은 충전기 TOP3] " + ns);
            charts.add(new TaggedChart(List.of("예약 많은 충전기 TOP5"), new Chart("bar", "예약 많은 충전기 TOP5", NO_SHOW_NOTE,
                    byCharger.stream().sorted(Comparator.comparingLong((Map<String, Object> x) -> l(x.get("active"))).reversed()).limit(5)
                            .map(x -> new Bar(name(chargers, x.get("charger_id")), l(x.get("active")), l(x.get("no_show")))).toList())));
            List<Bar> nsBars = byCharger.stream().filter(x -> l(x.get("no_show")) > 0)
                    .sorted(Comparator.comparingLong((Map<String, Object> x) -> l(x.get("no_show"))).reversed()).limit(5)
                    .map(x -> new Bar(name(chargers, x.get("charger_id")), l(x.get("no_show")), l(x.get("no_show")))).toList();
            if (!nsBars.isEmpty()) charts.add(new TaggedChart(List.of("미방문 많은 충전기 TOP3"),
                    new Chart("bar", "미방문 많은 충전기", null, nsBars)));
        }
        List<Map<String, Object>> types = rows(res.get("by_type"));
        if (!types.isEmpty()) {
            lines.add("[종류별 예약(취소 제외)] " + types.stream()
                    .map(t -> TYPE.getOrDefault(str(t.get("type")), str(t.get("type"))) + " " + l(t.get("count")) + "건")
                    .collect(Collectors.joining(", ")));
            charts.add(new TaggedChart(List.of("종류별 예약(취소 제외)"), new Chart("bar", "종류별 예약", null,
                    types.stream().map(t -> new Bar(TYPE.getOrDefault(str(t.get("type")), str(t.get("type"))), l(t.get("count")), 0)).toList())));
        }
        Map<String, Long> waiting = counts(res.get("waiting_by_status"), "status");
        long waitTotal = waiting.values().stream().mapToLong(Long::longValue).sum();
        lines.add("[대기 신청] " + waitTotal + "건" + (waitTotal == 0 ? "" : " (" + waiting.entrySet().stream()
                .map(e -> WAITING.getOrDefault(e.getKey(), e.getKey()) + " " + e.getValue()).collect(Collectors.joining(", ")) + ")"));
        List<Map<String, Object>> topNoShow = rows(res.get("top_no_show_users"));
        if (!topNoShow.isEmpty()) {
            lines.add("[미방문 많은 회원] " + topNoShow.stream()
                    .map(u -> str(u.get("user_name")) + " " + l(u.get("count")) + "회").collect(Collectors.joining(", ")));
        }

        lines.add("[충전] " + l(chg.get("sessions")) + "건, 충전량 " + round1(d(chg.get("kwh"))) + "kWh, 요금 합계 " + won(d(chg.get("cost"))));
        facts.add(new Fact("충전량", round1(d(chg.get("kwh"))) + "kWh"));
        facts.add(new Fact("요금", won(d(chg.get("cost")))));

        long warnings = l(chg.get("warnings"));
        StringBuilder w = new StringBuilder("[차량 미이동 경고] " + warnings + "건, 회원 " + l(chg.get("warning_users")) + "명");
        List<Map<String, Object>> wc = rows(chg.get("warnings_by_charger"));
        if (!wc.isEmpty()) w.append(". 충전기별: ").append(wc.stream().limit(5)
                .map(r -> name(chargers, r.get("charger_id")) + " " + l(r.get("count")) + "건").collect(Collectors.joining(", ")));
        List<Map<String, Object>> wh = rows(chg.get("warnings_by_hour"));
        if (!wh.isEmpty()) w.append(". 시간대별: ").append(wh.stream()
                .map(r -> l(r.get("hour")) + "시 " + l(r.get("count")) + "건").collect(Collectors.joining(", ")));
        lines.add(w.toString());
        if (!wc.isEmpty()) charts.add(new TaggedChart(List.of("차량 미이동 경고"), new Chart("bar", "차량 미이동 경고 (충전기별)", null,
                wc.stream().limit(5).map(x -> new Bar(name(chargers, x.get("charger_id")), l(x.get("count")), 0)).toList())));
        facts.add(new Fact("차량 미이동", warnings + "건"));

        Map<String, Long> rs = counts(chg.get("reports_by_status"), "status");
        long reports = rs.values().stream().mapToLong(Long::longValue).sum();
        StringBuilder r = new StringBuilder("[고장 신고] " + reports + "건 (확인 중 " + rs.getOrDefault("OPEN", 0L)
                + ", 처리 완료 " + rs.getOrDefault("RESOLVED", 0L) + ")");
        List<Map<String, Object>> rt = rows(chg.get("reports_by_type"));
        if (!rt.isEmpty()) r.append(". 유형: ").append(rt.stream()
                .map(t -> REPORT_TYPE.getOrDefault(str(t.get("type")), str(t.get("type"))) + " " + l(t.get("count")))
                .collect(Collectors.joining(", ")));
        List<Map<String, Object>> rc = rows(chg.get("reports_by_charger"));
        if (!rc.isEmpty()) r.append(". 충전기별: ").append(rc.stream().limit(5)
                .map(x -> name(chargers, x.get("charger_id")) + " " + l(x.get("count")) + "건").collect(Collectors.joining(", ")));
        lines.add(r.toString());
        facts.add(new Fact("고장 신고", reports + "건"));
        if (!rc.isEmpty()) charts.add(new TaggedChart(List.of("고장 신고"), new Chart("bar", "고장 신고 (충전기별)", null,
                rc.stream().limit(5).map(x -> new Bar(name(chargers, x.get("charger_id")), l(x.get("count")), 0)).toList())));
        if (!rt.isEmpty()) charts.add(new TaggedChart(List.of("최근 고장 신고"), new Chart("bar", "고장 신고 (유형별)", null,
                rt.stream().map(t -> new Bar(REPORT_TYPE.getOrDefault(str(t.get("type")), str(t.get("type"))), l(t.get("count")), 0)).toList())));
        // 문제 합계는 맨 앞에 보이게
        charts.add(0, new TaggedChart(List.of("요약", "문제 합계"), new Chart("bar", "문제 종류별 건수", null, List.of(
                new Bar("미방문", noShow, noShow), new Bar("차량 미이동", warnings, 0), new Bar("고장 신고", reports, 0)))));
        lines.add("[문제 합계] 미방문 " + noShow + "건 + 차량 미이동 " + warnings + "건 + 고장 신고 " + reports + "건 = "
                + (noShow + warnings + reports) + "건");
        for (Map<String, Object> x : rows(chg.get("recent_reports"))) {
            lines.add("[최근 고장 신고] " + str(x.get("created_kst")) + " " + name(chargers, x.get("charger_id")) + " "
                    + REPORT_TYPE.getOrDefault(str(x.get("type")), str(x.get("type"))) + " \"" + str(x.get("message")) + "\" ("
                    + ("OPEN".equals(str(x.get("status"))) ? "확인 중" : "처리 완료") + ")");
        }

        String maintenance = chargers.values().stream().filter(c -> "MAINTENANCE".equals(str(c.get("charger_status"))))
                .sorted(Comparator.comparingInt(c -> i(c.get("charger_id"))))
                .map(c -> name(chargers, c.get("charger_id"))).collect(Collectors.joining(", "));
        lines.add("[지금 상태] 점검 중 충전기: " + (maintenance.isEmpty() ? "없음" : maintenance)
                + " / 처리 안 된 고장 신고(기간 상관없이) " + l(chg.get("open_reports_total")) + "건");
        return new Result(lines, facts, charts);
    }

    private static String name(Map<Integer, Map<String, Object>> chargers, Object id) {
        Map<String, Object> c = chargers.get(i(id));
        if (c == null) return "충전기 " + id;
        return str(c.get("station_name")).replace(" 충전소", "") + " " + str(c.get("charger_name"))
                + "(" + TYPE.getOrDefault(str(c.get("charger_type")), "") + ")";
    }

    private static String stationOf(Map<Integer, Map<String, Object>> chargers, Object id) {
        Map<String, Object> c = chargers.get(i(id));
        return c == null ? "알 수 없는 충전소" : str(c.get("station_name"));
    }

    private static String shortDate(String ymd) {
        java.time.LocalDate d = java.time.LocalDate.parse(ymd);
        return d.getMonthValue() + "/" + d.getDayOfMonth() + "(" + WEEKDAY[d.getDayOfWeek().getValue() % 7 + 1] + ")";
    }

    private static Map<String, Long> counts(Object list, String key) {
        Map<String, Long> m = new LinkedHashMap<>();
        for (Map<String, Object> r : rows(list)) m.put(str(r.get(key)), l(r.get("count")));
        return m;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Object o) {
        return o == null ? List.of() : (List<Map<String, Object>>) o;
    }

    private static String pct(double part, double whole) {
        return whole <= 0 ? "0%" : Math.round(part * 1000 / whole) / 10.0 + "%";
    }

    private static String won(double n) {
        return String.format("%,d원", Math.round(n));
    }

    private static double round1(double n) {
        return Math.round(n * 10) / 10.0;
    }

    private static String str(Object o) {
        return o == null ? "" : o.toString();
    }

    private static long l(Object o) {
        return o == null ? 0 : ((Number) o).longValue();
    }

    private static int i(Object o) {
        return o == null ? 0 : ((Number) o).intValue();
    }

    private static double d(Object o) {
        return o == null ? 0 : ((Number) o).doubleValue();
    }
}
