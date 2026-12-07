package com.evcharging.charger.service;

import com.evcharging.charger.domain.Charger;
import com.evcharging.charger.domain.ChargerStatus;
import com.evcharging.charger.dto.ChargerResponse;
import com.evcharging.charger.exception.ApiException;
import com.evcharging.charger.repository.ChargerRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class AdminChargerService {
    private final ChargerRepository chargers;
    private final TxRunner tx;
    private final Pricing pricing;

    public AdminChargerService(ChargerRepository chargers, TxRunner tx, Pricing pricing) {
        this.chargers = chargers;
        this.tx = tx;
        this.pricing = pricing;
    }

    /** 점검 시작/끝. 차가 있는 충전기(충전 중·이동 대기·미이동)는 바꿀 수 없다. */
    public ChargerResponse changeStatus(Integer chargerId, ChargerStatus status) {
        if (status != ChargerStatus.AVAILABLE && status != ChargerStatus.MAINTENANCE) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT",
                    "AVAILABLE(이용 가능) 또는 MAINTENANCE(점검 중)로만 바꿀 수 있습니다.");
        }
        return tx.run(() -> {
            Charger c = chargers.findByIdForUpdate(chargerId).orElseThrow(() ->
                    new ApiException(HttpStatus.NOT_FOUND, "CHARGER_NOT_FOUND", "충전기를 찾을 수 없습니다."));
            ChargerStatus now = c.getChargerStatus();
            if (now != ChargerStatus.AVAILABLE && now != ChargerStatus.MAINTENANCE) {
                throw new ApiException(HttpStatus.CONFLICT, "CHARGER_IN_USE", "이용 중인 충전기는 상태를 바꿀 수 없습니다.");
            }
            c.changeStatus(status);
            return ChargerResponse.of(chargers.saveAndFlush(c), pricing);
        });
    }
}
