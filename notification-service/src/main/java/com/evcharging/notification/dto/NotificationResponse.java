package com.evcharging.notification.dto;

import com.evcharging.notification.domain.Notification;
import java.time.OffsetDateTime;
import java.time.ZoneId;

public record NotificationResponse(
        Integer notificationId,
        Integer userId,
        Integer reservationId,
        String notificationType,
        String title,
        String message,
        boolean isRead,
        OffsetDateTime createdAt) {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    public static NotificationResponse of(Notification n) {
        return new NotificationResponse(n.getNotificationId(), n.getUserId(), n.getReservationId(),
                n.getNotificationType(), n.getTitle(), n.getMessage(), n.isRead(),
                n.getCreatedAt().atZone(KST).toOffsetDateTime());
    }
}
