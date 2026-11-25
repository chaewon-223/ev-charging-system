package com.evcharging.reservation.dto;

import java.time.OffsetDateTime;

/** 종료 시간은 서버가 계산한다. */
public record ReservationRequest(Integer userId, Integer chargerId, OffsetDateTime startTime) {
}
