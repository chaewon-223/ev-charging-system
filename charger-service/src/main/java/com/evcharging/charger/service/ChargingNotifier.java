package com.evcharging.charger.service;

import com.evcharging.charger.client.NotificationClient;
import com.evcharging.charger.domain.ChargingSession;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class ChargingNotifier {
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.of("Asia/Seoul"));
    private final NotificationClient client;

    public ChargingNotifier(NotificationClient client) {
        this.client = client;
    }

    @Async
    public void completed(ChargingSession s, String chargerName, Instant moveDeadline) {
        client.send(new NotificationClient.Request("session-" + s.getSessionId() + "-completed", s.getUserId(),
                s.getReservationId(), "CHARGING_COMPLETED", "충전 완료 · 차량 이동 요청",
                chargerName + " 충전이 끝났습니다. " + HM.format(moveDeadline) + "까지 차량을 이동해 주세요."));
    }

    @Async
    public void reportResolved(com.evcharging.charger.domain.ChargerReport r, String chargerName) {
        client.send(new NotificationClient.Request("report-" + r.getReportId() + "-resolved", r.getUserId(), null,
                "REPORT_RESOLVED", "고장 신고 처리 완료",
                "신고하신 " + chargerName + " 충전기 문제를 관리자가 확인하고 처리했습니다. 감사합니다."));
    }

    @Async
    public void overstayed(ChargingSession s, String chargerName) {
        client.send(new NotificationClient.Request("session-" + s.getSessionId() + "-overstay", s.getUserId(),
                s.getReservationId(), "OVERSTAY_WARNING", "차량 미이동 경고",
                chargerName + "에서 차량 이동 시간이 지났습니다. 경고가 기록되었으며 과태료가 부과될 수 있습니다."));
    }
}
