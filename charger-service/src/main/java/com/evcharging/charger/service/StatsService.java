package com.evcharging.charger.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 기간 통계 (관리자 AI 분석용, ai-service가 부른다).
 * 충전량은 배터리 %p × 배터리 용량으로, 요금은 그 충전 당시 단가로 계산한다 (화면의 충전 기록과 같은 식).
 */
@Service
public class StatsService {
    private static final String KST = "convert_tz(%s, '+00:00', '+09:00')";
    private final JdbcTemplate jdbc;
    private final Pricing pricing;

    public StatsService(JdbcTemplate jdbc, Pricing pricing) {
        this.jdbc = jdbc;
        this.pricing = pricing;
    }

    /** 충전기 목록 (충전소 이름·종류·지금 상태) */
    public List<Map<String, Object>> chargers() {
        return jdbc.queryForList("""
                select c.charger_id, c.station_id, s.station_name, c.charger_name, c.charger_type, c.charger_status
                from chargers c join stations s on s.station_id = c.station_id
                order by c.charger_id""");
    }

    public Map<String, Object> charging(Instant from, Instant to) {
        Timestamp f = Timestamp.from(from);
        Timestamp t = Timestamp.from(to);
        double kwhPerPoint = pricing.batteryKwh() / 100.0;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("chargers", chargers());

        List<Map<String, Object>> byCharger = jdbc.queryForList("""
                select charger_id, count(*) as sessions,
                       sum(battery_level - initial_battery_level) as points,
                       sum((battery_level - initial_battery_level) * coalesce(price_per_kwh, 0)) as point_won
                from charging_sessions where charging_started_at >= ? and charging_started_at < ?
                group by charger_id order by charger_id""", f, t);
        long sessions = 0;
        double kwh = 0;
        long cost = 0;
        for (Map<String, Object> row : byCharger) {
            double k = num(row.remove("points")) * kwhPerPoint;
            long won = Math.round(num(row.remove("point_won")) * kwhPerPoint);
            row.put("kwh", Math.round(k * 10) / 10.0);
            row.put("cost", won);
            sessions += (long) num(row.get("sessions"));
            kwh += k;
            cost += won;
        }
        out.put("sessions", sessions);
        out.put("kwh", Math.round(kwh * 10) / 10.0);
        out.put("cost", cost);
        out.put("sessions_by_charger", byCharger);

        out.put("warnings", jdbc.queryForObject(
                "select count(*) from vehicle_warnings where created_at >= ? and created_at < ?", Long.class, f, t));
        out.put("warnings_by_charger", jdbc.queryForList("""
                select charger_id, count(*) as count from vehicle_warnings
                where created_at >= ? and created_at < ? group by charger_id order by count desc""", f, t));
        out.put("warnings_by_hour", jdbc.queryForList(
                "select hour(" + KST.formatted("created_at") + ") as hour, count(*) as count from vehicle_warnings"
                        + " where created_at >= ? and created_at < ? group by hour order by hour", f, t));
        out.put("warning_users", jdbc.queryForObject(
                "select count(distinct user_id) from vehicle_warnings where created_at >= ? and created_at < ?",
                Long.class, f, t));

        String inRange = " from charger_reports where created_at >= ? and created_at < ? ";
        out.put("reports_by_type", jdbc.queryForList(
                "select report_type as type, count(*) as count" + inRange + "group by report_type", f, t));
        out.put("reports_by_status", jdbc.queryForList(
                "select report_status as status, count(*) as count" + inRange + "group by report_status", f, t));
        out.put("reports_by_charger", jdbc.queryForList(
                "select charger_id, count(*) as count" + inRange + "group by charger_id order by count desc", f, t));
        out.put("recent_reports", jdbc.queryForList(
                "select report_id, charger_id, report_type as type, report_status as status, message, date_format("
                        + KST.formatted("created_at") + ", '%m/%d %H:%i') as created_kst"
                        + inRange + "order by created_at desc limit 8", f, t));
        out.put("open_reports_total", jdbc.queryForObject(
                "select count(*) from charger_reports where report_status = 'OPEN'", Long.class));
        return out;
    }

    private static double num(Object o) {
        return o == null ? 0 : ((Number) o).doubleValue();
    }
}
