package com.evcharging.ai.service.admin;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StatsFormatterTest {
    private static Map<String, Object> m(Object... kv) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) map.put((String) kv[i], kv[i + 1]);
        return map;
    }

    private static List<Object> l(Object... items) {
        return Arrays.asList(items);
    }

    @Test
    void 통계를_한국어_줄로_만든다() {
        var period = PeriodParser.parse("최근 7일", LocalDate.of(2026, 12, 13));
        Map<String, Object> res = m(
                "by_status", l(m("status", "COMPLETED", "count", 8), m("status", "NO_SHOW", "count", 2),
                        m("status", "CANCELLED", "count", 1)),
                "by_hour", l(m("hour", 18, "count", 6, "no_show", 2), m("hour", 8, "count", 4, "no_show", 0)),
                "by_weekday", l(m("weekday", 2, "count", 10)),
                "by_date", l(m("date", "2026-12-07", "count", 10, "no_show", 2)),
                "by_charger", l(m("charger_id", 101, "active", 10, "no_show", 2, "cancelled", 1, "minutes", 600)),
                "by_type", l(m("type", "FAST", "count", 10)),
                "users", 5,
                "top_no_show_users", l(m("user_name", "시연회원03", "count", 2)),
                "waiting_by_status", l());
        Map<String, Object> chg = m(
                "chargers", l(m("charger_id", 101, "station_id", 1, "station_name", "한국공학대 충전소",
                        "charger_name", "A-01", "charger_type", "FAST", "charger_status", "MAINTENANCE")),
                "sessions", 8, "kwh", 120.5, "cost", 42175,
                "sessions_by_charger", l(m("charger_id", 101, "sessions", 8, "kwh", 120.5, "cost", 42175)),
                "warnings", 1, "warning_users", 1,
                "warnings_by_charger", l(m("charger_id", 101, "count", 1)),
                "warnings_by_hour", l(m("hour", 19, "count", 1)),
                "reports_by_type", l(m("type", "BROKEN", "count", 1)),
                "reports_by_status", l(m("status", "OPEN", "count", 1)),
                "reports_by_charger", l(m("charger_id", 101, "count", 1)),
                "recent_reports", l(m("charger_id", 101, "type", "BROKEN", "status", "OPEN",
                        "message", "화면이 꺼져 있어요", "created_kst", "12/12 18:30")),
                "open_reports_total", 1);

        String text = String.join("\n", StatsFormatter.format(period, res, chg).lines());

        assertTrue(text.contains("전체 11건 = 이용 완료 8, 미방문 2, 취소 1"), text);
        assertTrue(text.contains("취소를 뺀 예약 10건 중 20.0%"), text);
        assertTrue(text.contains("[예약 많은 시간대 TOP3] 18시 6건(미방문 2), 8시 4건"), text);
        assertTrue(text.contains("12/7(월) 10건"), text);
        assertTrue(text.contains("한국공학대 A-01(급속) 10건"), text);
        assertTrue(text.contains("42,175원"), text);
        assertTrue(text.contains("점검 중 충전기: 한국공학대 A-01(급속)"), text);
        assertTrue(text.contains("\"화면이 꺼져 있어요\" (확인 중)"), text);
    }
}
