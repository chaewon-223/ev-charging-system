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

    public Pricing(@Value("${app.price-fast-per-kwh}") int fastPerKwh,
                   @Value("${app.price-slow-per-kwh}") int slowPerKwh,
                   @Value("${app.battery-kwh}") int batteryKwh,
                   @Value("${app.full-charge-seconds:1800}") long fullChargeSeconds) {
        this.fastPerKwh = fastPerKwh;
        this.slowPerKwh = slowPerKwh;
        this.batteryKwh = batteryKwh;
        this.fullChargeSeconds = fullChargeSeconds;
    }

    /** 0→100% 걸리는 시간(초). 완속은 급속의 3배 */
    public long fullChargeSeconds(Charger c) {
        return c.isFast() ? fullChargeSeconds : fullChargeSeconds * 3;
    }

    public int pricePerKwh(Charger c) {
        return c.isFast() ? fastPerKwh : slowPerKwh;
    }

    /** 배터리 %p → kWh (소수 첫째 자리) */
    public double kwh(int percentPoints) {
        return Math.round(percentPoints * batteryKwh / 10.0) / 10.0;
    }

    public int cost(int percentPoints, int pricePerKwh) {
        return (int) Math.round(percentPoints * batteryKwh / 100.0 * pricePerKwh);
    }
}
