package com.evcharging.reservation.dto;

import com.evcharging.reservation.domain.WaitingStatus;
import java.time.OffsetDateTime;

/**
 * 관리자 대기 목록. 대기는 충전소·종류 단위라 대기 중에는 charger_id가 없을 수 있다
 * (그래서 station_id·charger_type으로 어느 충전소의 급속/완속을 기다리는지 보여 준다).
 */
public record AdminWaitingResponse(
        Integer waitingId,
        Integer userId,
        String userName,
        Integer chargerId,
        Integer stationId,
        String chargerType,
        OffsetDateTime startTime,
        WaitingStatus waitingStatus,
        Integer waitingPosition,
        Integer assignedReservationId) {
}
