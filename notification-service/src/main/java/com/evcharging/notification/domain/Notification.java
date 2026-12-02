package com.evcharging.notification.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "notifications")
public class Notification {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer notificationId;

    @Column(nullable = false, length = 100)
    private String eventId;

    @Column(nullable = false)
    private Integer userId;

    private Integer reservationId;

    private Integer sessionId;

    @Column(nullable = false, length = 50)
    private String notificationType;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(nullable = false)
    private boolean isRead;

    @Column(nullable = false, columnDefinition = "datetime")
    private Instant createdAt;

    @Column(columnDefinition = "datetime")
    private Instant readAt;

    protected Notification() {
    }

    public Notification(String eventId, Integer userId, Integer reservationId, Integer sessionId,
                        String notificationType, String title, String message, Instant createdAt) {
        this.eventId = eventId;
        this.userId = userId;
        this.reservationId = reservationId;
        this.sessionId = sessionId;
        this.notificationType = notificationType;
        this.title = title;
        this.message = message;
        this.createdAt = createdAt;
    }

    public void markRead(Instant now) {
        if (!isRead) {
            isRead = true;
            readAt = now;
        }
    }

    public Integer getNotificationId() { return notificationId; }
    public String getEventId() { return eventId; }
    public Integer getUserId() { return userId; }
    public Integer getReservationId() { return reservationId; }
    public Integer getSessionId() { return sessionId; }
    public String getNotificationType() { return notificationType; }
    public String getTitle() { return title; }
    public String getMessage() { return message; }
    public boolean isRead() { return isRead; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReadAt() { return readAt; }
}
