package com.evcharging.charger.dto;

import com.evcharging.charger.domain.ChargerReport;
import com.evcharging.charger.domain.ReportStatus;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public record ReportResponse(Integer reportId, Integer chargerId, String chargerName, Integer userId,
                             String reportType, String message, ReportStatus reportStatus,
                             OffsetDateTime createdAt, OffsetDateTime resolvedAt) {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    public static ReportResponse of(ChargerReport r, String chargerName) {
        return new ReportResponse(r.getReportId(), r.getChargerId(), chargerName, r.getUserId(), r.getReportType(),
                r.getMessage(), r.getReportStatus(), r.getCreatedAt().atZone(KST).toOffsetDateTime(),
                r.getResolvedAt() == null ? null : r.getResolvedAt().atZone(KST).toOffsetDateTime());
    }
}
