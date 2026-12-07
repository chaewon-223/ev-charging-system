package com.evcharging.charger.repository;

import com.evcharging.charger.domain.ChargerReport;
import com.evcharging.charger.domain.ReportStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChargerReportRepository extends JpaRepository<ChargerReport, Integer> {
    boolean existsByUserIdAndChargerIdAndReportStatus(Integer userId, Integer chargerId, ReportStatus status);

    List<ChargerReport> findTop30ByUserIdOrderByReportIdDesc(Integer userId);

    List<ChargerReport> findTop50ByOrderByReportStatusAscReportIdDesc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ChargerReport r where r.reportId = :id")
    Optional<ChargerReport> findByIdForUpdate(@Param("id") Integer id);
}
