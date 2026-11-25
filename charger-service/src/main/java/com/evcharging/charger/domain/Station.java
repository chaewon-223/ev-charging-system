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
}
