package com.evcharging.charger.client;

import com.evcharging.charger.exception.ApiException;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * reservation-service 내부 API 호출.
 * 이 RestClient는 Spring 설정(snake_case)을 쓰지 않으므로 JSON 이름을 직접 지정한다.
 */
@Component
public class ReservationClient {
    private final RestClient client;

    public ReservationClient(@Value("${app.reservation-service-url}") String url) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public Reservation get(Integer reservationId) {
        return call(() -> client.get().uri("/internal/reservations/{id}", reservationId).retrieve().body(Body.class));
    }

    public Reservation startCharging(Integer reservationId, Integer userId) {
        return call(() -> client.post().uri("/internal/reservations/{id}/start-charging", reservationId)
                .body(Map.of("user_id", userId)).retrieve().body(Body.class));
    }

    public void cancelCharging(Integer reservationId) {
        call(() -> client.post().uri("/internal/reservations/{id}/cancel-charging", reservationId)
                .retrieve().body(Body.class));
    }

    public Reservation extend(Integer reservationId, Integer userId) {
        return call(() -> client.post().uri("/internal/reservations/{id}/extend", reservationId)
                .body(Map.of("user_id", userId)).retrieve().body(Body.class));
    }

    /** 이 충전기를 from 이후 within 안에 쓰기 시작하는 다음 예약이 있는지. 확인할 수 없으면 없다고 본다. */
    public boolean hasUpcoming(Integer chargerId, java.time.Instant from, Duration within) {
        try {
            Body body = client.get().uri(b -> b.path("/internal/reservations/upcoming")
                            .queryParam("charger_id", chargerId)
                            .queryParam("from", from.atOffset(java.time.ZoneOffset.UTC).toString())
                            .queryParam("within_seconds", within.toSeconds()).build())
                    .retrieve().body(Body.class);
            return body != null && body.data() != null;
        } catch (RestClientException e) {
            return false;
        }
    }

    /** 충전기 점검: 남은 예약을 다른 충전기로 옮기거나 취소하게 한다. 연결이 안 되면 예외. */
    public MaintenanceResult handleMaintenance(Integer chargerId) {
        try {
            MaintenanceBody body = client.post().uri("/internal/reservations/chargers/{id}/maintenance", chargerId)
                    .retrieve().body(MaintenanceBody.class);
            if (body == null || body.data() == null) {
                throw unavailable();
            }
            return body.data();
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private record MaintenanceBody(MaintenanceResult data) {
    }

    public record MaintenanceResult(@JsonProperty("moved_reservations") int moved,
                                    @JsonProperty("cancelled_reservations") int cancelled) {
    }

    public void finish(Integer reservationId) {
        call(() -> client.post().uri("/internal/reservations/{id}/finish", reservationId).retrieve().body(Body.class));
    }

    private Reservation call(java.util.function.Supplier<Body> request) {
        try {
            Body body = request.get();
            if (body == null || body.data() == null) {
                throw unavailable();
            }
            return body.data();
        } catch (RestClientResponseException e) {
            // 예약 서비스가 보낸 오류를 그대로 전달 (예: 방문 확인 전)
            Error error = null;
            try {
                error = e.getResponseBodyAs(Error.class);
            } catch (RuntimeException ignored) {
                // 본문이 JSON이 아님
            }
            if (e.getStatusCode().is4xxClientError() && error != null && error.code() != null) {
                throw new ApiException(HttpStatus.valueOf(e.getStatusCode().value()), error.code(), error.message());
            }
            throw unavailable();
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE", "예약 서비스에 연결할 수 없습니다.");
    }

    private record Body(Reservation data) {
    }

    private record Error(@JsonProperty("error_code") String code, @JsonProperty("message") String message) {
    }

    public record Reservation(@JsonProperty("reservation_id") Integer reservationId,
                              @JsonProperty("user_id") Integer userId,
                              @JsonProperty("charger_id") Integer chargerId,
                              @JsonProperty("start_time") OffsetDateTime startTime,
                              @JsonProperty("end_time") OffsetDateTime endTime,
                              @JsonProperty("reservation_status") String status) {
    }
}
