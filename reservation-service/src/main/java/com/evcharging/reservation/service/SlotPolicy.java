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
    private static final int MAX_VISIBLE_SLOTS = 48;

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
