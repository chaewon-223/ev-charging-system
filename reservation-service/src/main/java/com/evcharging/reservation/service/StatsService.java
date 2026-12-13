package com.evcharging.reservation.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * 기간 통계 (관리자 AI 분석용, ai-service가 부른다).
 * 시간은 UTC로 저장되어 있으므로 시간대·요일·날짜는 한국 시간(+09:00)으로 바꿔서 센다.
 * 키는 snake_case로 직접 쓴다 (Map은 Spring의 이름 규칙을 거치지 않는다).
 */
@Service
public class StatsService {
    private static final String KST = "convert_tz(%s, '+00:00', '+09:00')";
    private final JdbcTemplate jdbc;

    public StatsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> reservations(Instant from, Instant to) {
        Timestamp f = Timestamp.from(from);
        Timestamp t = Timestamp.from(to);
        String start = KST.formatted("r.start_time");
        Map<String, Object> out = new LinkedHashMap<>();

        out.put("by_status", jdbc.queryForList("""
                select reservation_status as status, count(*) as count
                from reservations r where r.start_time >= ? and r.start_time < ?
                group by reservation_status""", f, t));

        // 아래 집계는 취소를 뺀 "실제로 잡힌 예약" 기준
        String active = " from reservations r where r.start_time >= ? and r.start_time < ? and r.reservation_status <> 'CANCELLED' ";
        out.put("by_hour", jdbc.queryForList(
                "select hour(" + start + ") as hour, count(*) as count, sum(r.reservation_status = 'NO_SHOW') as no_show"
                        + active + "group by hour order by hour", f, t));
        out.put("by_weekday", jdbc.queryForList(
                "select dayofweek(" + start + ") as weekday, count(*) as count" + active + "group by weekday order by weekday", f, t));
        out.put("by_date", jdbc.queryForList(
                "select date_format(" + start + ", '%Y-%m-%d') as date, count(*) as count, sum(r.reservation_status = 'NO_SHOW') as no_show"
                        + active + "group by date order by date", f, t));
        out.put("by_charger", jdbc.queryForList("""
                select r.charger_id, count(*) as count,
                       sum(r.reservation_status <> 'CANCELLED') as active,
                       sum(r.reservation_status = 'NO_SHOW') as no_show,
                       sum(r.reservation_status = 'CANCELLED') as cancelled,
                       sum(case when r.reservation_status <> 'CANCELLED'
                                then timestampdiff(minute, r.start_time, r.end_time) else 0 end) as minutes
                from reservations r where r.start_time >= ? and r.start_time < ?
                group by r.charger_id order by r.charger_id""", f, t));
        out.put("by_type", jdbc.queryForList(
                "select coalesce(r.charger_type, 'UNKNOWN') as type, count(*) as count" + active + "group by type", f, t));
        out.put("users", jdbc.queryForObject(
                "select count(distinct r.user_id)" + active, Integer.class, f, t));
        out.put("top_no_show_users", jdbc.queryForList("""
                select u.user_name, count(*) as count
                from reservations r join users u on u.user_id = r.user_id
                where r.start_time >= ? and r.start_time < ? and r.reservation_status = 'NO_SHOW'
                group by u.user_id, u.user_name order by count desc, u.user_name limit 5""", f, t));
        out.put("waiting_by_status", jdbc.queryForList("""
                select waiting_status as status, count(*) as count
                from waiting_list where start_time >= ? and start_time < ?
                group by waiting_status""", f, t));
        return out;
    }
}
