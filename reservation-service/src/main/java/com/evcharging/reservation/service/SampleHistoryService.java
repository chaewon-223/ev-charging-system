package com.evcharging.reservation.service;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 시연용 지난 기록 (관리자 AI 분석을 보여 주기 위한 가짜 이용 기록).
 * - 시연 회원(아이디 sample_01~sample_20: 가입 규칙상 만들 수 없는 아이디, 비밀번호 없어 로그인 불가)의 지난 며칠 예약만 만들고 지운다. 실제 회원 기록은 건드리지 않는다.
 * - 오늘 이전 날짜만 만들어서 오늘 예약·슬롯·하루 횟수에는 영향이 없다 (슬롯 표는 쓰지 않는다).
 * - 패턴: 평일 > 주말, 출근(7~9시)·점심·퇴근(17~21시)에 몰림, 저녁 미방문이 더 많음, 한국공학대가 가장 붐빔.
 */
@Service
public class SampleHistoryService {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final int SAMPLE_USERS = 20;
    /** 0~23시 예약 비중 */
    private static final int[] HOUR_WEIGHT = {0, 0, 0, 0, 0, 1, 2, 6, 8, 5, 3, 3, 6, 5, 3, 3, 4, 7, 9, 9, 7, 4, 2, 1};

    private final JdbcTemplate jdbc;

    public SampleHistoryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record ChargerInfo(int chargerId, int stationId, String chargerType) {}

    /** 만든 예약 (charger-service가 충전 기록을 만드는 데 쓴다) */
    public record SampleReservation(int reservationId, int userId, int chargerId, String chargerType,
                                    Instant startTime, Instant endTime, String status) {}

    /** 이전 시연 기록을 지우고 오늘 기준 지난 days일 기록을 새로 만든다. */
    @Transactional
    public List<SampleReservation> regenerate(int days, List<ChargerInfo> chargers) {
        List<Integer> users = ensureUsers();
        deleteFor(users);
        if (chargers.isEmpty()) {
            return List.of();
        }
        LocalDate today = LocalDate.now(KST);
        Random rnd = new Random(today.toEpochDay());
        Map<Integer, List<ChargerInfo>> byStation = new HashMap<>();
        chargers.forEach(c -> byStation.computeIfAbsent(c.stationId(), k -> new ArrayList<>()).add(c));
        List<Integer> stationIds = byStation.keySet().stream().sorted().toList();

        List<SampleReservation> made = new ArrayList<>();
        for (int d = days; d >= 1; d--) {
            LocalDate date = today.minusDays(d);
            boolean weekend = date.getDayOfWeek() == DayOfWeek.SATURDAY || date.getDayOfWeek() == DayOfWeek.SUNDAY;
            int target = weekend ? 12 + rnd.nextInt(6) : 22 + rnd.nextInt(10);
            Map<Integer, boolean[]> chargerBusy = new HashMap<>();   // 30분 칸 48개
            Map<Integer, boolean[]> userBusy = new HashMap<>();
            Map<Integer, Integer> userCount = new HashMap<>();
            int created = 0;
            for (int attempt = 0; created < target && attempt < target * 30; attempt++) {
                int hour = pickHour(rnd);
                int startSlot = hour * 2 + rnd.nextInt(2);
                int station = pickStation(rnd, stationIds);
                boolean fast = rnd.nextInt(100) < 45;
                List<ChargerInfo> pool = byStation.get(station).stream()
                        .filter(c -> fast == "FAST".equals(c.chargerType())).toList();
                if (pool.isEmpty()) continue;
                ChargerInfo charger = pool.get(rnd.nextInt(pool.size()));
                int slots = fast ? (rnd.nextInt(10) < 6 ? 2 : 1) : 2 + rnd.nextInt(7); // 급속 30·60분, 완속 1~4시간
                if (startSlot + slots > 48) continue;
                boolean[] cBusy = chargerBusy.computeIfAbsent(charger.chargerId(), k -> new boolean[48]);
                if (any(cBusy, startSlot, slots)) continue;
                Integer user = pickUser(rnd, users, userBusy, userCount, startSlot, slots);
                if (user == null) continue;

                mark(cBusy, startSlot, slots);
                mark(userBusy.computeIfAbsent(user, k -> new boolean[48]), startSlot, slots);
                userCount.merge(user, 1, Integer::sum);

                LocalDateTime startLocal = date.atStartOfDay().plusMinutes(startSlot * 30L);
                Instant start = startLocal.atZone(KST).toInstant();
                Instant end = start.plusSeconds(slots * 1800L);
                boolean evening = hour >= 18 && hour <= 20;
                int roll = rnd.nextInt(100);
                String status = roll < (evening ? 14 : 5) ? "NO_SHOW" : roll < (evening ? 24 : 14) ? "CANCELLED" : "COMPLETED";
                Instant createdAt = start.minusSeconds(3600L * (1 + rnd.nextInt(8)));
                Instant checkedIn = "COMPLETED".equals(status) ? start.minusSeconds(60L * rnd.nextInt(8)) : null;
                Instant cancelledAt = "CANCELLED".equals(status) ? start.minusSeconds(60L * (20 + rnd.nextInt(200))) : null;
                int id = insert(user, charger, start, end, status, checkedIn, cancelledAt, createdAt);
                made.add(new SampleReservation(id, user, charger.chargerId(), charger.chargerType(), start, end, status));
                created++;
            }
        }
        return made;
    }

    /** 시연 기록 전부 지우기 (시연 회원 계정은 남겨 둔다) */
    @Transactional
    public int delete() {
        return deleteFor(sampleUserIds());
    }

    public List<Integer> sampleUserIds() {
        return jdbc.queryForList("select user_id from users where left(username, 7) = 'sample_' order by user_id", Integer.class);
    }

    private int deleteFor(List<Integer> users) {
        if (users.isEmpty()) return 0;
        String in = String.join(",", users.stream().map(String::valueOf).toList());
        jdbc.update("delete from waiting_list where user_id in (" + in + ")");
        jdbc.update("delete from reservation_slots where user_id in (" + in + ")");
        return jdbc.update("delete from reservations where user_id in (" + in + ")");
    }

    private List<Integer> ensureUsers() {
        for (int i = 1; i <= SAMPLE_USERS; i++) {
            String no = "%02d".formatted(i);
            // 비밀번호 없음 → 로그인할 수 없는 계정
            jdbc.update("insert ignore into users (user_name, username) values (?, ?)", "시연회원" + no, "sample_" + no);
        }
        return sampleUserIds();
    }

    private int insert(int user, ChargerInfo c, Instant start, Instant end, String status,
                       Instant checkedIn, Instant cancelledAt, Instant createdAt) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                    insert into reservations (user_id, charger_id, charger_type, start_time, end_time,
                        reservation_status, checked_in_at, cancelled_at, created_at, updated_at)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""", Statement.RETURN_GENERATED_KEYS);
            ps.setInt(1, user);
            ps.setInt(2, c.chargerId());
            ps.setString(3, c.chargerType());
            ps.setTimestamp(4, Timestamp.from(start));
            ps.setTimestamp(5, Timestamp.from(end));
            ps.setString(6, status);
            ps.setTimestamp(7, checkedIn == null ? null : Timestamp.from(checkedIn));
            ps.setTimestamp(8, cancelledAt == null ? null : Timestamp.from(cancelledAt));
            ps.setTimestamp(9, Timestamp.from(createdAt));
            ps.setTimestamp(10, Timestamp.from(end));
            return ps;
        }, key);
        return key.getKey().intValue();
    }

    private static int pickHour(Random rnd) {
        int total = 0;
        for (int w : HOUR_WEIGHT) total += w;
        int r = rnd.nextInt(total);
        for (int h = 0; h < 24; h++) {
            r -= HOUR_WEIGHT[h];
            if (r < 0) return h;
        }
        return 18;
    }

    /** 첫 충전소(한국공학대)가 가장 붐비고 뒤로 갈수록 덜 붐빈다 */
    private static int pickStation(Random rnd, List<Integer> stationIds) {
        int n = stationIds.size();
        int total = n * (n + 1) / 2;
        int r = rnd.nextInt(total);
        for (int i = 0; i < n; i++) {
            r -= n - i;
            if (r < 0) return stationIds.get(i);
        }
        return stationIds.get(0);
    }

    private static Integer pickUser(Random rnd, List<Integer> users, Map<Integer, boolean[]> busy,
                                    Map<Integer, Integer> count, int startSlot, int slots) {
        for (int i = 0; i < 10; i++) {
            Integer u = users.get(rnd.nextInt(users.size()));
            if (count.getOrDefault(u, 0) >= 3) continue;
            boolean[] b = busy.get(u);
            if (b == null || !any(b, startSlot, slots)) return u;
        }
        return null;
    }

    private static boolean any(boolean[] busy, int from, int n) {
        for (int i = from; i < from + n; i++) if (busy[i]) return true;
        return false;
    }

    private static void mark(boolean[] busy, int from, int n) {
        for (int i = from; i < from + n; i++) busy[i] = true;
    }

    /** 응답용 (snake_case 키) */
    public static Map<String, Object> toMap(SampleReservation r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("reservation_id", r.reservationId());
        m.put("user_id", r.userId());
        m.put("charger_id", r.chargerId());
        m.put("charger_type", r.chargerType());
        m.put("start_time", r.startTime().toString());
        m.put("end_time", r.endTime().toString());
        m.put("status", r.status());
        return m;
    }
}
