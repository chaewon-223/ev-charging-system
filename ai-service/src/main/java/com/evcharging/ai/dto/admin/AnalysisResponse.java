package com.evcharging.ai.dto.admin;

import com.evcharging.ai.service.admin.StatsFormatter.Fact;
import java.util.List;

/**
 * answer: Gemma의 브리핑 (AI 연결이 안 되면 null, ai_available=false). data_lines: AI에게 준 근거 데이터 그대로.
 */
public record AnalysisResponse(String question, String period, String answer, boolean aiAvailable, String aiError,
                               String model, long elapsedMs, List<Fact> facts, List<String> dataLines) {}
