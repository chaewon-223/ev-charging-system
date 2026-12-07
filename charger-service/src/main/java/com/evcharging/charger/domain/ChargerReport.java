package com.evcharging.charger.domain;

import jakarta.persistence.*;
import java.time.Instant;

/** 손님 고장 신고. report_type: BROKEN(작동 안 함) / CABLE(케이블·커넥터 손상) / BLOCKED(일반차 주차·진입 방해) / OTHER */
@Entity
@Table(name = "charger_reports")
public class ChargerReport {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer reportId;

    @Column(nullable = false)
    private Integer chargerId;

    @Column(nullable = false)
    private Integer userId;

    @Column(nullable = false, length = 30)
    private String reportType;

    @Column(length = 300)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(30)")
    private ReportStatus reportStatus;

    @Column(nullable = false, columnDefinition = "datetime")
    private Instant createdAt;

    @Column(columnDefinition = "datetime")
    private Instant resolvedAt;

    protected ChargerReport() {
    }

    public ChargerReport(Integer chargerId, Integer userId, String reportType, String message, Instant now) {
        this.chargerId = chargerId;
        this.userId = userId;
        this.reportType = reportType;
        this.message = message;
        this.reportStatus = ReportStatus.OPEN;
        this.createdAt = now;
    }

    public void resolve(Instant now) {
        this.reportStatus = ReportStatus.RESOLVED;
        this.resolvedAt = now;
    }

    public Integer getReportId() { return reportId; }
    public Integer getChargerId() { return chargerId; }
    public Integer getUserId() { return userId; }
    public String getReportType() { return reportType; }
    public String getMessage() { return message; }
    public ReportStatus getReportStatus() { return reportStatus; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getResolvedAt() { return resolvedAt; }
}
