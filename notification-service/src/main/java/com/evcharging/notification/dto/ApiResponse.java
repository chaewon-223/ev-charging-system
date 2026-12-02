package com.evcharging.notification.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 공통 응답 형식. error_code는 실패했을 때만 나간다. */
public record ApiResponse<T>(
        boolean success,
        @JsonInclude(JsonInclude.Include.NON_NULL) String errorCode,
        String message,
        T data) {

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, null, message, data);
    }

    public static ApiResponse<Void> fail(String errorCode, String message) {
        return new ApiResponse<>(false, errorCode, message, null);
    }
}
