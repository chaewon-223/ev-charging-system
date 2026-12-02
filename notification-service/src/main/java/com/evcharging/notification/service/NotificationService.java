package com.evcharging.notification.service;

import com.evcharging.notification.domain.Notification;
import com.evcharging.notification.dto.NotificationListResponse;
import com.evcharging.notification.dto.NotificationRequest;
import com.evcharging.notification.dto.NotificationResponse;
import com.evcharging.notification.exception.ApiException;
import com.evcharging.notification.repository.NotificationRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
    private final NotificationRepository repository;

    public NotificationService(NotificationRepository repository) {
        this.repository = repository;
    }

    /** 새로 만들었으면 true. 이미 받은 event_id면 기존 알림을 돌려준다. */
    public Created create(NotificationRequest r) {
        if (isBlank(r.eventId()) || r.userId() == null || isBlank(r.notificationType())
                || isBlank(r.title()) || isBlank(r.message())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT",
                    "event_id, user_id, notification_type, title, message 를 입력하세요.");
        }
        var existing = repository.findByEventId(r.eventId());
        if (existing.isPresent()) {
            return new Created(false, NotificationResponse.of(existing.get()));
        }
        try {
            Notification saved = repository.saveAndFlush(new Notification(r.eventId(), r.userId(),
                    r.reservationId(), r.sessionId(), r.notificationType(), cut(r.title(), 100),
                    cut(r.message(), 500), Instant.now().truncatedTo(ChronoUnit.SECONDS)));
            return new Created(true, NotificationResponse.of(saved));
        } catch (DataIntegrityViolationException e) {
            // 같은 이벤트가 동시에 두 번 들어온 경우
            return new Created(false, NotificationResponse.of(repository.findByEventId(r.eventId()).orElseThrow()));
        }
    }

    @Transactional(readOnly = true)
    public NotificationListResponse list(Integer userId) {
        return new NotificationListResponse(repository.countByUserIdAndIsReadFalse(userId),
                repository.findTop50ByUserIdOrderByNotificationIdDesc(userId).stream()
                        .map(NotificationResponse::of).toList());
    }

    @Transactional
    public NotificationResponse markRead(Integer notificationId, Integer userId) {
        Notification n = repository.findById(notificationId)
                .filter(found -> found.getUserId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOTIFICATION_NOT_FOUND",
                        "알림을 찾을 수 없습니다."));
        n.markRead(Instant.now());
        return NotificationResponse.of(n);
    }

    @Transactional
    public int markAllRead(Integer userId) {
        return repository.markAllRead(userId, Instant.now());
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String cut(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    public record Created(boolean isNew, NotificationResponse notification) {
    }
}
