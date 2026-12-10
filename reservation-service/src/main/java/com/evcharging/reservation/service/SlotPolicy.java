package com.evcharging.reservation.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** 한국 시간의 '오늘'을 일정한 길이의 예약 칸으로 나눈다. */
public class SlotPolicy {
    public static final ZoneId KST = ZoneId.of("Asia/Seoul");
    /**
     * 화면에 보여 줄 최대 칸 수. 기본 30분 칸이면 하루 48칸, 15분 칸이어도 96칸이라 오늘 남은 시간이 모두 보인다.
     * 시연 모드처럼 칸이 아주 짧을 때(3분이면 하루 480칸)만 앞쪽 96칸으로 줄인다.
     */
    private static final int MAX_VISIBLE_SLOTS = 96;

    private final Clock clock;
    private final Duration length;

    public SlotPolicy(Clock clock, int slotMinutes) {
        if (slotMinutes < 1 || 1440 % slotMinutes != 0) {
            throw new IllegalArgumentException("RESERVATION_SLOT_MINUTES는 1440을 나누어떨어지게 하는 값이어야 합니다.");
        }
        this.clock = clock;
        this.length = Duration.ofMinutes(slotMinutes);
    }

    public static OffsetDateTime kst(Instant time) {
        return time.atZone(KST).toOffsetDateTime();
    }

    public Instant now() { return clock.instant(); }
    public Instant dayStart() { return today().atStartOfDay(KST).toInstant(); }
    public Instant dayEnd() { return today().plusDays(1).atStartOfDay(KST).toInstant(); }
    public Instant endOf(Instant start) { return start.plus(length); }
    public Duration length() { return length; }
    public long slotMinutes() { return length.toMinutes(); }

    /** 예약이 차지하는 칸들의 시작 시각 (예: 45분 예약 = 칸 3개) */
    public List<Instant> chunkStarts(Instant start, Instant end) {
        List<Instant> list = new ArrayList<>();
        for (Instant s = start; s.isBefore(end); s = s.plus(length)) {
            list.add(s);
        }
        return list;
    }

    /** 오늘이고, 아직 시작하지 않았고, 칸의 시작 시각과 정확히 맞아야 한다. */
    public boolean isBookable(Instant start) {
        return start.isAfter(now()) && start.isBefore(dayEnd())
                && Duration.between(dayStart(), start).toNanos() % length.toNanos() == 0;
    }

    public List<Instant> bookableStarts() {
        Instant base = dayStart();
        long next = Duration.between(base, now()).dividedBy(length) + 1;
        List<Instant> starts = new ArrayList<>();
        for (Instant s = base.plus(length.multipliedBy(next));
                s.isBefore(dayEnd()) && starts.size() < MAX_VISIBLE_SLOTS; s = s.plus(length)) {
            starts.add(s);
        }
        return starts;
    }

    private LocalDate today() { return LocalDate.ofInstant(now(), KST); }
}
