package com.evcharging.charger.domain;

import java.util.Set;

public enum ChargingStatus {
    CHARGING, COMPLETED, OVERSTAYED, FINISHED;

    /** 충전기를 차지하고 있는 상태 (차가 아직 있음) */
    public static final Set<ChargingStatus> OCCUPYING = Set.of(CHARGING, COMPLETED, OVERSTAYED);
}
