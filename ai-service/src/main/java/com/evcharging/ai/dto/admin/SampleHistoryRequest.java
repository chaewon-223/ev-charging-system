package com.evcharging.ai.dto.admin;

/** 시연용 지난 기록을 며칠치 만들지 (기본 14일, 최대 30일) */
public record SampleHistoryRequest(Integer days) {}
