package com.evcharging.charger.dto;

import com.evcharging.charger.domain.VehicleWarning;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public record VehicleWarningResponse(Integer warningId, Integer sessionId, Integer userId, Integer chargerId,
                                     String chargerName, String message, OffsetDateTime createdAt) {
    public static VehicleWarningResponse of(VehicleWarning w, String chargerName) {
        return new VehicleWarningResponse(w.getWarningId(), w.getSessionId(), w.getUserId(), w.getChargerId(),
                chargerName, w.getMessage(), w.getCreatedAt().atZone(ZoneId.of("Asia/Seoul")).toOffsetDateTime());
    }
}
