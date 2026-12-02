package com.evcharging.reservation.dto;

import java.time.OffsetDateTime;

/** 손님 충전 화면용: 지금 처리할 예약과 방문 확인 가능 시간 */
public record ActiveReservationResponse(
        ReservationResponse reservation,
        OffsetDateTime checkInFrom,
        OffsetDateTime noShowAt) {
}
