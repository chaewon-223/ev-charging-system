package com.evcharging.charger.dto;

public record StartChargingRequest(Integer reservationId, Integer initialBatteryLevel) {
}
