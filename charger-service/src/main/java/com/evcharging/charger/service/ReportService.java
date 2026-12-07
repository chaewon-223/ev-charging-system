package com.evcharging.charger.service;

import com.evcharging.charger.domain.Charger;
import com.evcharging.charger.domain.ChargerReport;
import com.evcharging.charger.domain.ReportStatus;
import com.evcharging.charger.dto.ReportRequest;
import com.evcharging.charger.dto.ReportResponse;
import com.evcharging.charger.exception.ApiException;
import com.evcharging.charger.repository.ChargerReportRepository;
import com.evcharging.charger.repository.ChargerRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** 손님 고장 신고 → 관리자 확인·처리 → 신고자에게 알림 */
@Service
public class ReportService {
    private static final Set<String> TYPES = Set.of("BROKEN", "CABLE", "BLOCKED", "OTHER");

    private final ChargerReportRepository reports;
    private final ChargerRepository chargers;
    private final ChargingNotifier notifier;
    private final TxRunner tx;

    public ReportService(ChargerReportRepository reports, ChargerRepository chargers, ChargingNotifier notifier,
                         TxRunner tx) {
        this.reports = reports;
        this.chargers = chargers;
        this.notifier = notifier;
        this.tx = tx;
    }

    public ReportResponse create(Integer userId, ReportRequest r) {
        if (r.chargerId() == null || r.reportType() == null || !TYPES.contains(r.reportType())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT", "충전기와 신고 종류를 고르세요.");
        }
        String message = r.message() == null ? null : r.message().trim();
        if (message != null && message.length() > 300) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT", "내용은 300자까지 쓸 수 있어요.");
        }
        Charger charger = chargers.findById(r.chargerId()).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "CHARGER_NOT_FOUND", "충전기를 찾을 수 없습니다."));
        return tx.run(() -> {
            if (reports.existsByUserIdAndChargerIdAndReportStatus(userId, charger.getChargerId(), ReportStatus.OPEN)) {
                throw new ApiException(HttpStatus.CONFLICT, "REPORT_ALREADY_OPEN",
                        "이 충전기에 처리 중인 신고가 이미 있어요.");
            }
            ChargerReport saved = reports.saveAndFlush(new ChargerReport(charger.getChargerId(), userId,
                    r.reportType(), message == null || message.isEmpty() ? null : message,
                    Instant.now().truncatedTo(ChronoUnit.SECONDS)));
            return ReportResponse.of(saved, charger.getChargerName());
        });
    }

    public List<ReportResponse> mine(Integer userId) {
        return responses(reports.findTop30ByUserIdOrderByReportIdDesc(userId));
    }

    /** 처리 중인 신고가 먼저 */
    public List<ReportResponse> forAdmin() {
        return responses(reports.findTop50ByOrderByReportStatusAscReportIdDesc());
    }

    public ReportResponse resolve(Integer reportId) {
        ChargerReport done = tx.run(() -> {
            ChargerReport r = reports.findByIdForUpdate(reportId).orElseThrow(() ->
                    new ApiException(HttpStatus.NOT_FOUND, "REPORT_NOT_FOUND", "신고를 찾을 수 없습니다."));
            if (r.getReportStatus() == ReportStatus.RESOLVED) {
                throw new ApiException(HttpStatus.CONFLICT, "REPORT_ALREADY_RESOLVED", "이미 처리한 신고입니다.");
            }
            r.resolve(Instant.now().truncatedTo(ChronoUnit.SECONDS));
            return reports.saveAndFlush(r);
        });
        String name = chargers.findById(done.getChargerId()).map(Charger::getChargerName).orElse("충전기");
        notifier.reportResolved(done, name);
        return ReportResponse.of(done, name);
    }

    private List<ReportResponse> responses(List<ChargerReport> list) {
        Map<Integer, String> names = chargers.findAll().stream()
                .collect(Collectors.toMap(Charger::getChargerId, Charger::getChargerName));
        return list.stream().map(r -> ReportResponse.of(r, names.get(r.getChargerId()))).toList();
    }
}
