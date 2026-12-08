package com.evcharging.reservation.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.evcharging.reservation.client.ChargerClient;
import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.domain.ReservationStatus;
import com.evcharging.reservation.dto.MaintenanceResultResponse;
import com.evcharging.reservation.dto.ReservationResponse;
import com.evcharging.reservation.repository.ReservationRepository;
import com.evcharging.reservation.repository.UserRepository;
import com.evcharging.reservation.repository.WaitingRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** 충전기 점검: 남은 예약을 같은 충전소·같은 종류의 빈 충전기로 옮기고, 없으면 취소한다. */
class MaintenanceTest {
    private static final Instant NOW = Instant.parse("2026-12-16T05:00:00Z"); // 한국 14:00
    private final ReservationRepository reservations = mock(ReservationRepository.class);
    private final ChargerClient chargers = mock(ChargerClient.class);
    private final Notifier notifier = mock(Notifier.class);
    private final BookingRules rules = mock(BookingRules.class);
    private ReservationService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        TxRunner tx = mock(TxRunner.class);
        given(tx.run(any())).willAnswer(inv -> ((Supplier<Object>) inv.getArgument(0)).get());
        SlotPolicy slots = new SlotPolicy(Clock.fixed(NOW, ZoneOffset.UTC), 15);
        service = new ReservationService(mock(UserRepository.class), reservations, chargers, slots, tx,
                mock(WaitingRepository.class), mock(WaitingService.class), notifier, 3, rules);
        // 충전소 1의 급속: 101(점검할 것), 102(사용 가능), 완속 103은 종류가 달라 후보가 아니다
        given(chargers.fixedInfo(101)).willReturn(charger(101, "FAST", "MAINTENANCE"));
        given(chargers.stationChargers(1)).willReturn(List.of(
                charger(101, "FAST", "MAINTENANCE"), charger(102, "FAST", "AVAILABLE"), charger(103, "SLOW", "AVAILABLE")));
    }

    @Test
    void 빈_충전기가_있으면_옮기고_없으면_취소한다() {
        Reservation early = reservation(1, 101, "05:30", "06:00");  // 102가 비어 있어 옮겨짐
        Reservation late = reservation(2, 101, "07:00", "07:30");   // 102도 그 시간에 차 있어 취소됨
        given(reservations.findChargerOverlaps(eq(101), anyCollection(), any(), any())).willReturn(List.of(late, early));
        given(reservations.findByIdForUpdate(1)).willReturn(Optional.of(early));
        given(reservations.findByIdForUpdate(2)).willReturn(Optional.of(late));
        given(reservations.findChargerOverlaps(eq(102), anyCollection(), eq(at("05:30")), eq(at("06:00")))).willReturn(List.of());
        given(reservations.findChargerOverlaps(eq(102), anyCollection(), eq(at("07:00")), eq(at("07:30"))))
                .willReturn(List.of(reservation(9, 102, "07:00", "07:30")));

        MaintenanceResultResponse result = service.handleMaintenance(101);

        assertEquals(new MaintenanceResultResponse(1, 1), result);
        assertEquals(102, early.getChargerId());
        assertEquals(ReservationStatus.CONFIRMED, early.getReservationStatus());
        assertEquals(ReservationStatus.CANCELLED, late.getReservationStatus());
        verify(rules).occupy(early);
        verify(reservations).releaseSlot(1);
        verify(reservations).releaseSlot(2);
        verify(notifier).reservationMovedForMaintenance(any(ReservationResponse.class), eq(101));
        verify(notifier).reservationCancelledForMaintenance(any(ReservationResponse.class));
    }

    @Test
    void 그_사이_충전을_시작한_예약은_건드리지_않는다() {
        Reservation charging = reservation(3, 101, "04:45", "05:15");
        charging.changeStatus(ReservationStatus.IN_PROGRESS);
        given(reservations.findChargerOverlaps(eq(101), anyCollection(), any(), any())).willReturn(List.of(charging));
        given(reservations.findByIdForUpdate(3)).willReturn(Optional.of(charging));

        assertEquals(new MaintenanceResultResponse(0, 0), service.handleMaintenance(101));
        verify(reservations, never()).releaseSlot(3);
        assertEquals(101, charging.getChargerId());
    }

    private static Instant at(String utcTime) {
        return Instant.parse("2026-12-16T" + utcTime + ":00Z");
    }

    private static Reservation reservation(int id, int chargerId, String start, String end) {
        Reservation r = new Reservation(1, chargerId, "FAST", at(start), at(end));
        ReflectionTestUtils.setField(r, "reservationId", id);
        return r;
    }

    private static ChargerClient.Charger charger(int id, String type, String status) {
        return new ChargerClient.Charger(id, 1, "A-0" + (id % 100), type, status);
    }
}
