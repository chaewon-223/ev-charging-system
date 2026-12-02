package com.evcharging.notification.dto;

/** 다른 서비스가 보내는 알림. 같은 event_id 는 한 번만 저장된다. */
public record NotificationRequest(
        String eventId,
        Integer userId,
        Integer reservationId,
        Integer sessionId,
        String notificationType,
        String title,
        String message) {
}
