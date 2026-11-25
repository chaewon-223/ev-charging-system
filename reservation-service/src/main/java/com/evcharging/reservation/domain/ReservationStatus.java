package com.evcharging.reservation.domain;

import java.util.Set;

public enum ReservationStatus {
    CONFIRMED, CHECKED_IN, IN_PROGRESS, COMPLETED, CANCELLED, NO_SHOW;

    /** 충전기 시간을 차지하고 있는 상태 */
    public static final Set<ReservationStatus> ACTIVE = Set.of(CONFIRMED, CHECKED_IN, IN_PROGRESS);
}
