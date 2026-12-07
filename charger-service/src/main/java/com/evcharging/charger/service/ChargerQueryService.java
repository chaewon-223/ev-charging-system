package com.evcharging.charger.service;

import com.evcharging.charger.domain.Charger;
import com.evcharging.charger.domain.Station;
import com.evcharging.charger.dto.ChargerResponse;
import com.evcharging.charger.dto.StationResponse;
import com.evcharging.charger.exception.ApiException;
import com.evcharging.charger.repository.ChargerRepository;
import com.evcharging.charger.repository.StationRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ChargerQueryService {
    private final StationRepository stationRepository;
    private final ChargerRepository chargerRepository;
    private final Pricing pricing;

    public ChargerQueryService(StationRepository stationRepository, ChargerRepository chargerRepository,
                               Pricing pricing) {
        this.stationRepository = stationRepository;
        this.chargerRepository = chargerRepository;
        this.pricing = pricing;
    }

    public List<StationResponse> getStations() {
        Map<Integer, List<Charger>> chargersByStation = chargerRepository.findAll().stream()
                .collect(Collectors.groupingBy(Charger::getStationId));
        return stationRepository.findAllByOrderByStationIdAsc().stream()
                .map(s -> StationResponse.of(s, chargersByStation.getOrDefault(s.getStationId(), List.of())))
                .toList();
    }

    public StationResponse getStation(Integer stationId) {
        Station station = findStation(stationId);
        return StationResponse.of(station, chargerRepository.findByStationIdOrderByChargerIdAsc(stationId));
    }

    public List<ChargerResponse> getStationChargers(Integer stationId) {
        findStation(stationId);
        return chargerRepository.findByStationIdOrderByChargerIdAsc(stationId).stream()
                .map(c -> ChargerResponse.of(c, pricing))
                .toList();
    }

    public ChargerResponse getCharger(Integer chargerId) {
        return chargerRepository.findById(chargerId)
                .map(c -> ChargerResponse.of(c, pricing))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CHARGER_NOT_FOUND",
                        "충전기를 찾을 수 없습니다."));
    }

    private Station findStation(Integer stationId) {
        return stationRepository.findById(stationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "STATION_NOT_FOUND",
                        "충전소를 찾을 수 없습니다."));
    }
}
