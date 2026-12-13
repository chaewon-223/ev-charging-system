package com.evcharging.charger.service;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 시연용 지난 충전 기록·차량 미이동 경고·고장 신고.
 * 예약 서비스가 만든 시연 예약(이용 완료)에 맞춰 만들고, 시연 회원 번호로만 지운다.
 */
@Service
public class SampleHistoryService {
    private static final String[][] REPORT_TEXT = {
            {"BROKEN", "충전 시작 버튼을 눌러도 반응이 없어요"},
            {"BROKEN", "화면이 꺼져 있고 충전이 안 돼요"},
            {"CABLE", "커넥터 고정 걸쇠가 부러져 있어요"},
            {"CABLE", "케이블 피복이 벗겨져 있어요"},
            {"BLOCKED", "일반 차량이 충전 구역에 주차해 있어요"},
            {"BLOCKED", "충전기 앞에 공사 자재가 놓여 있어요"},
            {"OTHER", "충전 중 소음이 심해요"},
    };

    private final JdbcTemplate jdbc;
    private final Pricing pricing;
    private final StatsService stats;
    private final long moveGraceSeconds;

    public SampleHistoryService(JdbcTemplate jdbc, Pricing pricing, StatsService stats,
                                @Value("${app.move-grace-seconds}") long moveGraceSeconds) {
        this.jdbc = jdbc;
        this.pricing = pricing;
        this.stats = stats;
        this.moveGraceSeconds = moveGraceSeconds;
    }

    public record SampleReservation(int reservationId, int userId, int chargerId, String chargerType,
                                    Instant start, Instant end, String status) {}

    @Transactional
    public Map<String, Integer> regenerate(List<Integer> userIds, List<SampleReservation> reservations) {
        delete(userIds);
        if (reservations.isEmpty() || userIds.isEmpty()) {
            return Map.of("sessions", 0, "warnings", 0, "reports", 0);
        }
        Random rnd = new Random(reservations.size() * 31L + reservations.get(0).reservationId());
        int sessions = 0;
        int warnings = 0;
        for (SampleReservation r : reservations) {
            if (!"COMPLETED".equals(r.status())) continue;
            boolean fast = "FAST".equals(r.chargerType());
            long fullMinutes = (fast ? pricing.fastFullChargeSeconds() : pricing.slowFullChargeSeconds()) / 60;
            long booked = (r.end().getEpochSecond() - r.start().getEpochSecond()) / 60;
            int initial = 10 + rnd.nextInt(41);
            long minutes = Math.max(10, Math.round(booked * (0.7 + rnd.nextDouble() * 0.3)));
            int gained = (int) Math.min(100 - initial, Math.round(minutes * 100.0 / fullMinutes));
            minutes = Math.min(minutes, (long) Math.ceil(gained * fullMinutes / 100.0));
            Instant started = r.start().plusSeconds(60L * rnd.nextInt(6));
            Instant completed = started.plusSeconds(minutes * 60);
            Instant deadline = completed.plusSeconds(moveGraceSeconds);
            boolean overstay = rnd.nextInt(100) < (fast ? 12 : 7);
            Instant moved = overstay ? deadline.plusSeconds(60L * (5 + rnd.nextInt(36)))
                    : completed.plusSeconds(60L * (1 + rnd.nextInt(8)));
            int price = fast ? pricing.fastPerKwh() : pricing.slowPerKwh();
            int sessionId = insertSession(r, initial, initial + gained, started, completed, moved, price, deadline);
            sessions++;
            if (overstay) {
                jdbc.update("""
                        insert into vehicle_warnings (session_id, user_id, charger_id, message, created_at)
                        values (?, ?, ?, ?, ?)""", sessionId, r.userId(), r.chargerId(),
                        "충전 완료 후 차량을 이동하지 않음 (시연 기록)", Timestamp.from(deadline));
                warnings++;
            }
        }
        int reports = makeReports(rnd, userIds, reservations);
        return Map.of("sessions", sessions, "warnings", warnings, "reports", reports);
    }

    /** 시연 회원의 충전 기록·경고·신고 지우기 */
    @Transactional
    public int delete(List<Integer> userIds) {
        if (userIds.isEmpty()) return 0;
        String in = String.join(",", userIds.stream().map(String::valueOf).toList());
        jdbc.update("delete from vehicle_warnings where user_id in (" + in + ")");
        jdbc.update("delete from charger_reports where user_id in (" + in + ")");
        return jdbc.update("delete from charging_sessions where user_id in (" + in + ")");
    }

    /** 하루 1건 정도. 첫 충전소의 세 번째 충전기(A-03)에 고장·케이블 신고가 몰리게 한다. 최근 3일 것은 확인 중. */
    private int makeReports(Random rnd, List<Integer> userIds, List<SampleReservation> reservations) {
        List<Map<String, Object>> chargers = stats.chargers();
        if (chargers.isEmpty()) return 0;
        Map<String, Object> hot = chargers.stream()
                .filter(c -> String.valueOf(c.get("charger_name")).endsWith("03"))
                .min(Comparator.comparingInt(c -> ((Number) c.get("charger_id")).intValue()))
                .orElse(chargers.get(0));
        Instant first = reservations.stream().map(SampleReservation::start).min(Instant::compareTo).orElseThrow();
        Instant last = reservations.stream().map(SampleReservation::start).max(Instant::compareTo).orElseThrow();
        long spanDays = Math.max(1, (last.getEpochSecond() - first.getEpochSecond()) / 86400 + 1);
        int count = (int) Math.max(4, Math.round(spanDays * 0.8));
        int made = 0;
        for (int i = 0; i < count; i++) {
            boolean toHot = i % 3 == 0;
            Map<String, Object> charger = toHot ? hot : chargers.get(rnd.nextInt(chargers.size()));
            String[] text = toHot ? REPORT_TEXT[rnd.nextInt(4)] : REPORT_TEXT[rnd.nextInt(REPORT_TEXT.length)];
            // 첫 예약 날짜(한국 시간 자정)부터 며칠째 7~22시 사이
            Instant dayStart = first.atZone(java.time.ZoneId.of("Asia/Seoul")).toLocalDate()
                    .atStartOfDay(java.time.ZoneId.of("Asia/Seoul")).toInstant();
            Instant created = dayStart.plusSeconds(86400L * rnd.nextInt((int) spanDays)
                    + 3600L * (7 + rnd.nextInt(16)) + 60L * rnd.nextInt(60));
            boolean recent = last.getEpochSecond() - created.getEpochSecond() < 3 * 86400;
            Instant resolved = recent ? null : created.plusSeconds(3600L * (2 + rnd.nextInt(30)));
            jdbc.update("""
                    insert into charger_reports (charger_id, user_id, report_type, message, report_status, created_at, resolved_at)
                    values (?, ?, ?, ?, ?, ?, ?)""",
                    charger.get("charger_id"), userIds.get(rnd.nextInt(userIds.size())), text[0], text[1],
                    recent ? "OPEN" : "RESOLVED", Timestamp.from(created), resolved == null ? null : Timestamp.from(resolved));
            made++;
        }
        return made;
    }

    private int insertSession(SampleReservation r, int initial, int finalLevel, Instant started, Instant completed,
                              Instant moved, int price, Instant deadline) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    insert into charging_sessions (reservation_id, charger_id, user_id, initial_battery_level, battery_level,
                        charging_status, charging_started_at, charging_completed_at, estimated_completion_at,
                        reservation_end_at, vehicle_moved_at, price_per_kwh, move_deadline_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, 'FINISHED', ?, ?, ?, ?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, r.reservationId());
            ps.setInt(2, r.chargerId());
            ps.setInt(3, r.userId());
            ps.setInt(4, initial);
            ps.setInt(5, finalLevel);
            ps.setTimestamp(6, Timestamp.from(started));
            ps.setTimestamp(7, Timestamp.from(completed));
            ps.setTimestamp(8, Timestamp.from(completed));
            ps.setTimestamp(9, Timestamp.from(r.end()));
            ps.setTimestamp(10, Timestamp.from(moved));
            ps.setInt(11, price);
            ps.setTimestamp(12, Timestamp.from(deadline));
            ps.setTimestamp(13, Timestamp.from(started));
            ps.setTimestamp(14, Timestamp.from(moved));
            return ps;
        }, key);
        return key.getKey().intValue();
    }
}
