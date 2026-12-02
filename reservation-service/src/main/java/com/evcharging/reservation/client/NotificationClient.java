package com.evcharging.reservation.client;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * notification-service 호출. 같은 event_id로 다시 보내도 알림은 하나만 생긴다.
 * 이 RestClient는 Spring 설정(snake_case)을 쓰지 않으므로 JSON 이름을 직접 지정한다.
 */
@Component
public class NotificationClient {
    private static final Logger log = LoggerFactory.getLogger(NotificationClient.class);
    private static final int MAX_ATTEMPTS = 3;

    private final RestClient client;

    public NotificationClient(@Value("${app.notification-service-url}") String url) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public void send(Request request) {
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                client.post().uri("/internal/notifications").body(request).retrieve().toBodilessEntity();
                return;
            } catch (HttpClientErrorException e) {
                // 요청 내용이 잘못된 경우는 다시 보내도 같으므로 멈춘다
                log.error("알림 요청이 거절되었습니다. event_id={}: {}", request.eventId(), e.getMessage());
                return;
            } catch (RestClientException e) {
                log.warn("알림 전송 실패 {}/{} event_id={}: {}", attempt, MAX_ATTEMPTS, request.eventId(), e.getMessage());
                sleep(attempt * 1000L);
            }
        }
        log.error("알림을 보내지 못했습니다. event_id={}", request.eventId());
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Request(@JsonProperty("event_id") String eventId,
                          @JsonProperty("user_id") Integer userId,
                          @JsonProperty("reservation_id") Integer reservationId,
                          @JsonProperty("notification_type") String notificationType,
                          @JsonProperty("title") String title,
                          @JsonProperty("message") String message) {
    }
}
