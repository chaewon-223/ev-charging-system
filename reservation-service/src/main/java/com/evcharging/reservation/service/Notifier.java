package com.evcharging.reservation.service;

import com.evcharging.reservation.client.ChargerClient;
import com.evcharging.reservation.client.NotificationClient;
import com.evcharging.reservation.dto.ReservationResponse;
import com.evcharging.reservation.dto.WaitingResponse;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 예약·대기 알림. DB 처리가 끝난 뒤 따로 보내므로 알림이 실패해도 예약은 그대로 유지된다.
 */
@Component
public class Notifier {
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final NotificationClient client;
    private final ChargerClient chargers;

    public Notifier(NotificationClient client, ChargerClient chargers) {
        this.client = client;
        this.chargers = chargers;
    }

    @Async
    public void reservationConfirmed(ReservationResponse r) {
        send("reservation-" + r.reservationId() + "-confirmed", r.userId(), r.reservationId(),
                "RESERVATION_CONFIRMED", "예약 완료",
                slot(r.chargerId(), r.startTime(), r.endTime()) + " 예약이 완료되었습니다.");
    }

    @Async
    public void reservationCancelled(ReservationResponse r) {
        send("reservation-" + r.reservationId() + "-cancelled", r.userId(), r.reservationId(),
                "RESERVATION_CANCELLED", "예약 취소",
                slot(r.chargerId(), r.startTime(), r.endTime()) + " 예약이 취소되었습니다.");
    }

    @Async
    public void reservationCancelledByAdmin(ReservationResponse r) {
        send("reservation-" + r.reservationId() + "-cancelled", r.userId(), r.reservationId(),
                "RESERVATION_CANCELLED", "관리자 예약 취소",
                slot(r.chargerId(), r.startTime(), r.endTime()) + " 예약이 관리자에 의해 취소되었습니다.");
    }

    @Async
    public void reservationMovedForMaintenance(ReservationResponse r, Integer fromChargerId) {
        send("reservation-" + r.reservationId() + "-moved-" + r.chargerId(), r.userId(), r.reservationId(),
                "RESERVATION_MOVED", "충전기 변경",
                chargers.chargerName(fromChargerId) + " 점검으로 " + slot(r.chargerId(), r.startTime(), r.endTime())
                        + "(으)로 예약을 옮겼습니다. 시간은 그대로예요.");
    }

    @Async
    public void reservationCancelledForMaintenance(ReservationResponse r) {
        send("reservation-" + r.reservationId() + "-cancelled", r.userId(), r.reservationId(),
                "RESERVATION_CANCELLED", "점검으로 예약 취소",
                slot(r.chargerId(), r.startTime(), r.endTime())
                        + " 예약이 충전기 점검으로 취소되었습니다. 같은 시간에 옮길 충전기가 없었어요. 예약 횟수는 돌려드려요.");
    }

    @Async
    public void noShowCancelled(ReservationResponse r) {
        send("reservation-" + r.reservationId() + "-no-show", r.userId(), r.reservationId(),
                "NO_SHOW_CANCELLED", "미방문으로 예약 취소",
                slot(r.chargerId(), r.startTime(), r.endTime())
                        + " 예약 시간에 방문 확인이 없어 자동 취소되었습니다. 미방문 기록이 남습니다.");
    }

    @Async
    public void waitingRegistered(WaitingResponse w) {
        send("waiting-" + w.waitingId() + "-registered", w.userId(), null, "WAITING_REGISTERED", "대기 신청 완료",
                ("FAST".equals(w.chargerType()) ? "급속" : "완속") + " 충전기 " + HM.format(w.startTime()) + "~"
                        + HM.format(w.endTime()) + " 대기 " + w.waitingPosition()
                        + "번으로 신청되었습니다. 같은 충전소의 같은 종류 충전기 중 하나라도 비면 자동으로 배정돼요.");
    }

    @Async
    public void waitingAssigned(WaitingResponse w) {
        send("waiting-" + w.waitingId() + "-assigned", w.userId(), w.assignedReservationId(), "WAITING_ASSIGNED",
                "자동 배정 완료",
                "대기하던 " + slot(w.chargerId(), w.startTime(), w.endTime()) + " 예약이 자동으로 배정되었습니다.");
    }

    private String slot(Integer chargerId, OffsetDateTime start, OffsetDateTime end) {
        return chargers.chargerName(chargerId) + " " + HM.format(start) + "~" + HM.format(end);
    }

    private void send(String eventId, Integer userId, Integer reservationId, String type, String title, String message) {
        client.send(new NotificationClient.Request(eventId, userId, reservationId, type, title, message));
    }
}
