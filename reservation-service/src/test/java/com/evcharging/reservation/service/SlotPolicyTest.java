package com.evcharging.reservation.service;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class SlotPolicyTest {
    private SlotPolicy at(String now, int minutes) {
        return new SlotPolicy(Clock.fixed(Instant.parse(now), ZoneOffset.UTC), minutes);
    }

    @Test
    void 오늘은_한국_날짜_기준이다() {
        // UTC 12/15 23:10 = 한국 12/16 08:10
        SlotPolicy p = at("2026-12-15T23:10:00Z", 30);
        assertEquals(Instant.parse("2026-12-15T15:00:00Z"), p.dayStart());
        assertEquals(Instant.parse("2026-12-15T23:30:00Z"), p.bookableStarts().get(0));
    }

    @Test
    void 지난_시간과_내일과_어긋난_시간은_예약할_수_없다() {
        SlotPolicy p = at("2026-12-16T05:00:00Z", 30); // 한국 14:00
        assertFalse(p.isBookable(Instant.parse("2026-12-16T05:00:00Z")));
        assertTrue(p.isBookable(Instant.parse("2026-12-16T05:30:00Z")));
        assertFalse(p.isBookable(Instant.parse("2026-12-16T05:45:00Z")));
        assertFalse(p.isBookable(Instant.parse("2026-12-16T15:00:00Z")));
    }

    @Test
    void 자정_직전에는_남은_칸이_없다() {
        assertTrue(at("2026-12-16T14:45:00Z", 30).bookableStarts().isEmpty()); // 한국 23:45
    }

    @Test
    void 시연_모드는_2분_칸이다() {
        SlotPolicy p = at("2026-12-16T05:00:30Z", 2);
        assertEquals(Instant.parse("2026-12-16T05:02:00Z"), p.bookableStarts().get(0));
        assertTrue(p.isBookable(Instant.parse("2026-12-16T05:04:00Z")));
    }
}
