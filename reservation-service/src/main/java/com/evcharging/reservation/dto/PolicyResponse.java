package com.evcharging.reservation.dto;

/** 화면에서 이용 시간 고르기와 이용 안내(FAQ)에 쓰는 규칙 */
public record PolicyResponse(long slotMinutes, int maxFastMinutes, int maxSlowMinutes,
                             int maxDailyReservations, int maxDailyFastMinutes, int maxDailySlowMinutes,
                             long checkInEarlySeconds, long noShowGraceSeconds) {
}
