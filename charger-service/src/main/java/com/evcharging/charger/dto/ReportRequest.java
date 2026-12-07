package com.evcharging.charger.dto;

public record ReportRequest(Integer chargerId, String reportType, String message) {
}
