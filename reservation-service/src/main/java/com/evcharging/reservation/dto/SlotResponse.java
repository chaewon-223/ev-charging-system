package com.evcharging.reservation.dto;

import java.time.OffsetDateTime;

/**
 * 고른 충전기의 시간 칸.
 * slot_status: AVAILABLE(예약 가능) / RESERVED(다른 사람 예약) / MINE(내 예약)
 * alternative_*: 이 칸이 찼을 때 같은 충전소·같은 종류 중 비어 있는 충전기 (있으면 그쪽으로 바로 예약)
 * can_wait: 같은 종류가 모두 찼을 때만 true (대기 신청 가능)
 * waiting_count / is_waiting: 같은 충전소·같은 종류 대기 인원 / 내가 대기 중인지
 * has_my_reservation: 이 시간에 다른 충전기에 내 예약이 있음
 */
public record SlotResponse(
        OffsetDateTime startTime,
        OffsetDateTime endTime,
        String slotStatus,
        Integer alternativeChargerId,
        String alternativeChargerName,
        boolean canWait,
        long waitingCount,
        boolean isWaiting,
        boolean hasMyReservation) {
}
