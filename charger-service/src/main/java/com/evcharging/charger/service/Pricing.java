package com.evcharging.charger.service;

import com.evcharging.charger.domain.Charger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** 충전 요금 (가상 단가). 실제 결제는 하지 않고 보여주기만 한다. */
@Component
public class Pricing {
    private final int fastPerKwh;
    private final int slowPerKwh;
    private final int batteryKwh;
    private final long fullChargeSeconds;
    private final long slowFullChargeSeconds;

    public Pricing(@Value("${app.price-fast-per-kwh}") int fastPerKwh,
                   @Value("${app.price-slow-per-kwh}") int slowPerKwh,
                   @Value("${app.battery-kwh}") int batteryKwh,
                   @Value("${app.full-charge-seconds:3600}") long fullChargeSeconds,
                   @Value("${app.slow-full-charge-seconds:32400}") long slowFullChargeSeconds) {
        this.fastPerKwh = fastPerKwh;
        this.slowPerKwh = slowPerKwh;
        this.batteryKwh = batteryKwh;
        this.fullChargeSeconds = fullChargeSeconds;
        this.slowFullChargeSeconds = slowFullChargeSeconds;
    }

    /** 0→100% 걸리는 시간(초) */
    public long fullChargeSeconds(Charger c) {
        return c.isFast() ? fullChargeSeconds : slowFullChargeSeconds;
    }

    public int pricePerKwh(Charger c) {
        return c.isFast() ? fastPerKwh : slowPerKwh;
    }

    public int fastPerKwh() { return fastPerKwh; }
    public int slowPerKwh() { return slowPerKwh; }
    public int batteryKwh() { return batteryKwh; }
    public long fastFullChargeSeconds() { return fullChargeSeconds; }
    public long slowFullChargeSeconds() { return slowFullChargeSeconds; }

    /** 배터리 %p → kWh (소수 첫째 자리) */
    public double kwh(int percentPoints) {
        return Math.round(percentPoints * batteryKwh / 10.0) / 10.0;
    }

    public int cost(int percentPoints, int pricePerKwh) {
        return (int) Math.round(percentPoints * batteryKwh / 100.0 * pricePerKwh);
    }
}
