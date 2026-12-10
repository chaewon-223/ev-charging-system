package com.evcharging.reservation.dto;

import java.time.OffsetDateTime;

/** duration_minutes 가 없으면 칸 하나(기본 30분). 종료 시간은 서버가 계산한다. */
public record ReservationRequest(Integer userId, Integer chargerId, OffsetDateTime startTime, Integer durationMinutes) {
    public ReservationRequest withUser(Integer user) {
        return new ReservationRequest(user, chargerId, startTime, durationMinutes);
    }
}
