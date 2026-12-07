package com.evcharging.charger.dto;

import com.evcharging.charger.domain.Charger;
import com.evcharging.charger.domain.ChargerStatus;
import com.evcharging.charger.domain.Station;
import java.util.List;

public record StationResponse(
        Integer stationId,
        String stationName,
        String stationAddress,
        Double latitude,
        Double longitude,
        int totalChargers,
        int availableChargers) {

    public static StationResponse of(Station station, List<Charger> chargers) {
        int available = (int) chargers.stream()
                .filter(c -> c.getChargerStatus() == ChargerStatus.AVAILABLE)
                .count();
        return new StationResponse(station.getStationId(), station.getStationName(),
                station.getStationAddress(), station.getLatitude(), station.getLongitude(), chargers.size(), available);
    }
}
