package com.evcharging.charger.service;

import com.evcharging.charger.client.ReservationClient;
import com.evcharging.charger.domain.Charger;
import com.evcharging.charger.domain.ChargerStatus;
import com.evcharging.charger.dto.ChargerResponse;
import com.evcharging.charger.dto.ChargerStatusChangeResponse;
import com.evcharging.charger.exception.ApiException;
import com.evcharging.charger.repository.ChargerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class AdminChargerService {
    private static final Logger log = LoggerFactory.getLogger(AdminChargerService.class);

    private final ChargerRepository chargers;
    private final TxRunner tx;
    private final Pricing pricing;
    private final ReservationClient reservations;

    public AdminChargerService(ChargerRepository chargers, TxRunner tx, Pricing pricing, ReservationClient reservations) {
        this.chargers = chargers;
        this.tx = tx;
        this.pricing = pricing;
        this.reservations = reservations;
    }

    /**
     * 점검 시작/끝. 차가 있는 충전기(충전 중·이동 대기·미이동)는 바꿀 수 없다.
     * 점검을 시작하면 상태를 먼저 바꿔 새 예약을 막은 뒤, 예약 서비스가 남은 예약을 옮기거나 취소한다.
     */
    public ChargerStatusChangeResponse changeStatus(Integer chargerId, ChargerStatus status) {
        ChargerResponse charger = saveStatus(chargerId, status);
        if (status != ChargerStatus.MAINTENANCE) {
            return new ChargerStatusChangeResponse(charger, true, 0, 0);
        }
        try {
            ReservationClient.MaintenanceResult r = reservations.handleMaintenance(chargerId);
            return new ChargerStatusChangeResponse(charger, true, r.moved(), r.cancelled());
        } catch (ApiException e) {
            log.warn("점검 충전기 {}의 예약 처리 실패: {}", chargerId, e.getMessage());
            return new ChargerStatusChangeResponse(charger, false, null, null);
        }
    }

    private ChargerResponse saveStatus(Integer chargerId, ChargerStatus status) {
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
