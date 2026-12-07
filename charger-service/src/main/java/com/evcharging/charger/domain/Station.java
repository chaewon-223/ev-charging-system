package com.evcharging.charger.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "stations")
public class Station {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer stationId;

    @Column(nullable = false, length = 100)
    private String stationName;

    @Column(nullable = false)
    private String stationAddress;

    /** 지도 표시용 좌표 (없으면 지도에 안 나옴) */
    private Double latitude;

    private Double longitude;

    protected Station() {
    }

    public Station(Integer stationId, String stationName, String stationAddress) {
        this.stationId = stationId;
        this.stationName = stationName;
        this.stationAddress = stationAddress;
    }

    public Integer getStationId() { return stationId; }
    public String getStationName() { return stationName; }
    public String getStationAddress() { return stationAddress; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
}
