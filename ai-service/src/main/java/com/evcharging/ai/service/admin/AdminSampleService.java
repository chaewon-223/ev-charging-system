package com.evcharging.ai.service.admin;

import com.evcharging.ai.client.InternalClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * 시연용 지난 기록 만들기·지우기. 예약 서비스가 시연 회원의 지난 예약을 만들고,
 * 그중 이용 완료된 예약에 맞춰 충전 서비스가 충전 기록·미이동 경고·고장 신고를 만든다.
 */
@Service
public class AdminSampleService {
    private final InternalClient internal;

    public AdminSampleService(InternalClient internal) {
        this.internal = internal;
    }

    public Map<String, Object> regenerate(Integer requestedDays) {
        int days = requestedDays == null ? 14 : Math.max(1, Math.min(30, requestedDays));
        List<Map<String, Object>> chargers = internal.chargers().stream().map(c -> Map.<String, Object>of(
                "charger_id", c.get("charger_id"), "station_id", c.get("station_id"), "charger_type", c.get("charger_type"))).toList();
        Map<String, Object> made = internal.createSampleReservations(Map.of("days", days, "chargers", chargers));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> reservations = (List<Map<String, Object>>) made.get("reservations");
        Map<String, Object> charging = internal.createSampleCharging(Map.of(
                "user_ids", made.get("user_ids"), "reservations", reservations));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("days", days);
        out.put("reservations", reservations.size());
        out.put("no_show", reservations.stream().filter(r -> "NO_SHOW".equals(r.get("status"))).count());
        out.put("cancelled", reservations.stream().filter(r -> "CANCELLED".equals(r.get("status"))).count());
        out.putAll(charging);
        return out;
    }

    public Map<String, Object> delete() {
        List<Integer> users = internal.sampleUserIds();
        Map<String, Object> out = new LinkedHashMap<>(internal.deleteSampleCharging(users));
        out.putAll(internal.deleteSampleReservations());
        return out;
    }
}
