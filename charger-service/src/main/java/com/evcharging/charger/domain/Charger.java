package com.evcharging.charger.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "chargers")
public class Charger {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer chargerId;

    @Column(nullable = false)
    private Integer stationId;

    @Column(nullable = false, length = 100)
    private String chargerName;

    @Column(nullable = false, length = 30)
    private String chargerType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(30)")
    private ChargerStatus chargerStatus;

    protected Charger() {
    }

    public Charger(Integer chargerId, Integer stationId, String chargerName, String chargerType,
                   ChargerStatus chargerStatus) {
        this.chargerId = chargerId;
        this.stationId = stationId;
        this.chargerName = chargerName;
        this.chargerType = chargerType;
        this.chargerStatus = chargerStatus;
    }

    public void changeStatus(ChargerStatus status) {
        this.chargerStatus = status;
    }

    public boolean isFast() {
        return "FAST".equals(chargerType);
    }

    public Integer getChargerId() { return chargerId; }
    public Integer getStationId() { return stationId; }
    public String getChargerName() { return chargerName; }
    public String getChargerType() { return chargerType; }
    public ChargerStatus getChargerStatus() { return chargerStatus; }
}
