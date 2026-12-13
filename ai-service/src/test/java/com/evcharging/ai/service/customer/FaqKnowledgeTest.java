package com.evcharging.ai.service.customer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FaqKnowledgeTest {
    @Test
    void 도움말_파일을_읽는다() {
        List<FaqKnowledge.Entry> entries = new FaqKnowledge().entries();
        assertEquals(15, entries.size());
        FaqKnowledge.Entry first = entries.get(0);
        assertEquals("예약", first.category());
        assertEquals("언제 예약할 수 있나요?", first.question());
        assertFalse(first.keywords().isEmpty());
        assertTrue(first.answer().contains("{slot_minutes|min}"));
    }

    @Test
    void 숫자를_설정값으로_채운다() {
        Map<String, Object> policy = Map.of("slot_minutes", 30, "no_show_grace_seconds", 300,
                "slow_full_charge_seconds", 32400, "fast_price_per_kwh", 3500, "battery_kwh", 64.0,
                "max_slow_minutes", 600, "next_move_grace_seconds", 20);
        assertEquals("30분 단위, 5분 안에, 9시간, 3,500원, 64kWh, 10시간, 20초",
                FaqKnowledge.fill("{slot_minutes|min} 단위, {no_show_grace_seconds|sec} 안에, "
                        + "{slow_full_charge_seconds|sec}, {fast_price_per_kwh|won}, {battery_kwh|num}kWh, "
                        + "{max_slow_minutes|min}, {next_move_grace_seconds|sec}", policy));
    }

    @Test
    void 못_받은_값은_표시() {
        assertEquals("하루 " + FaqKnowledge.MISSING + "회", FaqKnowledge.fill("하루 {max_daily_reservations|num}회", Map.of()));
    }

    @Test
    void 시간_표시() {
        assertEquals("1시간 30분", FaqKnowledge.minutes(90));
        assertEquals("1분 30초", FaqKnowledge.seconds(90));
        assertEquals("45초", FaqKnowledge.seconds(45));
    }

    @Test
    void 모든_칸이_채워진다() {
        Map<String, Object> policy = Map.ofEntries(Map.entry("slot_minutes", 30), Map.entry("max_daily_reservations", 3),
                Map.entry("max_daily_fast_minutes", 60), Map.entry("max_daily_slow_minutes", 600),
                Map.entry("max_fast_minutes", 60), Map.entry("max_slow_minutes", 600),
                Map.entry("fast_full_charge_seconds", 3600), Map.entry("slow_full_charge_seconds", 32400),
                Map.entry("check_in_early_seconds", 600), Map.entry("no_show_grace_seconds", 300),
                Map.entry("move_grace_seconds", 600), Map.entry("next_move_grace_seconds", 300),
                Map.entry("fast_price_per_kwh", 350), Map.entry("slow_price_per_kwh", 250), Map.entry("battery_kwh", 64));
        for (FaqKnowledge.Entry e : new FaqKnowledge().entries()) {
            String filled = FaqKnowledge.fill(e.answer(), policy);
            assertFalse(filled.contains("{") || filled.contains(FaqKnowledge.MISSING), e.question() + ": " + filled);
        }
    }
}
