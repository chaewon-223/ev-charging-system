package com.evcharging.charger.dto;

import com.evcharging.charger.domain.Charger;
import com.evcharging.charger.domain.ChargerStatus;

public record ChargerResponse(
        Integer chargerId,
        Integer stationId,
        String chargerName,
        String chargerType,
        ChargerStatus chargerStatus) {

    public static ChargerResponse of(Charger c) {
        return new ChargerResponse(c.getChargerId(), c.getStationId(), c.getChargerName(),
                c.getChargerType(), c.getChargerStatus());
    }
}
