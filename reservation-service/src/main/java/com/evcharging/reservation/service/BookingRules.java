package com.evcharging.reservation.service;

import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.dto.PolicyResponse;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.repository.ReservationRepository;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/** 예약 시간 규칙: 이용 시간(15분 단위), 종류별 최대 시간, 하루 횟수·총 시간 */
@Component
public class BookingRules {
    private final SlotPolicy slots;
    private final ReservationRepository reservations;
    private final int maxDaily;
    private final int maxFastMinutes;
    private final int maxSlowMinutes;
    private final int maxDailyMinutes;

    public BookingRules(SlotPolicy slots, ReservationRepository reservations,
                        @Value("${app.max-daily-reservations}") int maxDaily,
                        @Value("${app.max-fast-minutes}") int maxFastMinutes,
                        @Value("${app.max-slow-minutes}") int maxSlowMinutes,
                        @Value("${app.max-daily-minutes}") int maxDailyMinutes) {
        this.slots = slots;
        this.reservations = reservations;
        this.maxDaily = maxDaily;
        this.maxFastMinutes = maxFastMinutes;
        this.maxSlowMinutes = maxSlowMinutes;
        this.maxDailyMinutes = maxDailyMinutes;
    }

    public PolicyResponse policy() {
        return new PolicyResponse(slots.slotMinutes(), maxFastMinutes, maxSlowMinutes, maxDaily, maxDailyMinutes);
    }

    public int maxMinutes(String chargerType) {
        return "FAST".equals(chargerType) ? maxFastMinutes : maxSlowMinutes;
    }

    /** 이용 시간 확인: 없으면 칸 하나, 칸 길이의 배수, 종류별 최대 이하 */
    public Duration duration(Integer minutes, String chargerType) {
        long slot = slots.slotMinutes();
        long m = minutes == null ? slot : minutes;
        if (m < slot || m % slot != 0) {
            throw invalid("이용 시간은 " + slot + "분 단위로 고르세요.");
        }
        if (m > maxMinutes(chargerType)) {
            throw invalid(("FAST".equals(chargerType) ? "급속" : "완속") + "은 한 번에 최대 "
                    + maxMinutes(chargerType) + "분까지 예약할 수 있어요.");
        }
        return Duration.ofMinutes(m);
    }

    /** 오늘 안에 끝나야 한다 */
    public void requireToday(Instant end) {
        if (end.isAfter(slots.dayEnd())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESERVATION_TIME", "오늘 안에 끝나는 시간만 예약할 수 있어요.");
        }
    }

    /** 하루 횟수·총 시간 (사용자를 잠근 상태에서 부른다). addCount=false 는 연장처럼 횟수는 그대로일 때 */
    public void requireDailyQuota(Integer userId, long addMinutes, boolean addCount) {
        if (addCount && reservations.countDaily(userId, slots.dayStart(), slots.dayEnd()) >= maxDaily) {
            throw new ApiException(HttpStatus.CONFLICT, "RESERVATION_LIMIT_EXCEEDED",
                    "하루 예약 가능 횟수(" + maxDaily + "회)를 모두 사용했습니다.");
        }
        long used = reservations.sumDailyMinutes(userId, slots.dayStart(), slots.dayEnd());
        if (used + addMinutes > maxDailyMinutes) {
            throw new ApiException(HttpStatus.CONFLICT, "RESERVATION_LIMIT_EXCEEDED",
                    "하루 이용 시간(" + maxDailyMinutes + "분)을 넘어요. 오늘 남은 시간: " + Math.max(0, maxDailyMinutes - used) + "분");
        }
    }

    public long usedMinutes(Integer userId) {
        return reservations.sumDailyMinutes(userId, slots.dayStart(), slots.dayEnd());
    }

    public int maxDaily() { return maxDaily; }
    public int maxDailyMinutes() { return maxDailyMinutes; }

    /** 예약이 차지하는 칸을 모두 등록 (from 부터: 연장할 때는 늘어난 부분만) */
    public void occupy(Reservation r, Instant from) {
        for (Instant chunk : slots.chunkStarts(from, r.getEndTime())) {
            reservations.occupyChunk(r.getChargerId(), chunk, r.getReservationId(), r.getUserId());
        }
    }

    public void occupy(Reservation r) {
        occupy(r, r.getStartTime());
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT", message);
    }
}
