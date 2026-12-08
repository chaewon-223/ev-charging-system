package com.evcharging.reservation.dto;

/** 충전기 점검으로 처리한 예약 수: 다른 충전기로 옮긴 수, 옮길 곳이 없어 취소한 수 */
public record MaintenanceResultResponse(int movedReservations, int cancelledReservations) {
}
