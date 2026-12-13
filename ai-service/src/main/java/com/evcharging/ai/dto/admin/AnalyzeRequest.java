package com.evcharging.ai.dto.admin;

/** 관리자 질문 (예: "최근 일주일 문제 생긴 거 얼마나 있어?") */
public record AnalyzeRequest(String question) {}
