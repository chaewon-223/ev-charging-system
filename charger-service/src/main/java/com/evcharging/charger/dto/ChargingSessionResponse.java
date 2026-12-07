package com.evcharging.charger.dto;

import com.evcharging.charger.domain.ChargingSession;
import com.evcharging.charger.domain.ChargingStatus;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/** battery_level 은 지금 배터리, charging_progress 는 시작 배터리부터 100%까지의 진행률 */
public record ChargingSessionResponse(
        Integer sessionId,
        Integer reservationId,
        Integer chargerId,
        String chargerName,
        Integer userId,
        Integer initialBatteryLevel,
        Integer batteryLevel,
        Integer chargingProgress,
        ChargingStatus chargingStatus,
        OffsetDateTime chargingStartedAt,
        OffsetDateTime estimatedCompletionAt,
        OffsetDateTime chargingCompletedAt,
        OffsetDateTime moveDeadlineAt,
        OffsetDateTime reservationEndAt,
        OffsetDateTime vehicleMovedAt,
        boolean hasWarning,
        double chargedKwh,
        Integer pricePerKwh,
        Integer chargeCost) {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    /** charged_kwh·charge_cost 는 충전 중이면 지금까지의 예상 값, 끝났으면 최종 값 */
    public static ChargingSessionResponse of(ChargingSession s, String chargerName, Instant now,
                                             Duration moveGrace, boolean hasWarning,
                                             com.evcharging.charger.service.Pricing pricing) {
        int level = s.levelAt(now);
        int points = level - s.getInitialBatteryLevel();
        Integer price = s.getPricePerKwh();
        return new ChargingSessionResponse(s.getSessionId(), s.getReservationId(), s.getChargerId(), chargerName,
                s.getUserId(), s.getInitialBatteryLevel(), level, s.progressAt(now), s.getChargingStatus(),
                kst(s.getStartedAt()), kst(s.getEstimatedCompletionAt()), kst(s.getCompletedAt()),
                kst(s.moveDeadline(moveGrace)), kst(s.getReservationEndAt()),
                kst(s.getMovedAt()), hasWarning, pricing.kwh(points), price,
                price == null ? null : pricing.cost(points, price));
    }

    private static OffsetDateTime kst(Instant t) {
        return t == null ? null : t.atZone(KST).toOffsetDateTime();
    }
}
