package com.evcharging.charger.dto;

/**
 * 점검 시작/끝 결과. 점검을 시작하면 남은 예약을 다른 충전기로 옮기거나(moved) 취소(cancelled)한다.
 * reservations_handled 가 false면 예약 서비스에 연결하지 못해 예약은 그대로다 (예약 수는 null).
 */
public record ChargerStatusChangeResponse(
        ChargerResponse charger,
        boolean reservationsHandled,
        Integer movedReservations,
        Integer cancelledReservations) {
}
