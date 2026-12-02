package com.evcharging.reservation.config;

import com.evcharging.reservation.service.SlotPolicy;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
@EnableAsync
public class AppConfig {
    @Bean
    public SlotPolicy slotPolicy(@Value("${app.slot-minutes}") int slotMinutes) {
        return new SlotPolicy(Clock.systemUTC(), slotMinutes);
    }
}
