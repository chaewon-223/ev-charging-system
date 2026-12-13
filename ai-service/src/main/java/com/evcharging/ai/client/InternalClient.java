package com.evcharging.ai.client;

import com.evcharging.ai.exception.ApiException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 다른 서비스의 /internal 통계·시연 기록 API 호출. ai-service는 DB가 없고 다른 서비스 DB도 직접 보지 않는다.
 * 응답은 {"success":..., "data": ...} 형식이고 data만 꺼내 쓴다.
 */
@Component
public class InternalClient {
    private final RestClient charger;
    private final RestClient reservation;

    public InternalClient(@Value("${app.charger-service-url}") String chargerUrl,
                          @Value("${app.reservation-service-url}") String reservationUrl) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(3));
        f.setReadTimeout(Duration.ofSeconds(30));   // 시연 기록 만들기는 몇 초 걸릴 수 있다
        this.charger = RestClient.builder().baseUrl(chargerUrl).requestFactory(f).build();
        this.reservation = RestClient.builder().baseUrl(reservationUrl).requestFactory(f).build();
    }

    public Map<String, Object> reservationStats(Instant from, Instant to) {
        return map(get(reservation, "/internal/stats/reservations?from={f}&to={t}", from, to));
    }

    public Map<String, Object> chargingStats(Instant from, Instant to) {
        return map(get(charger, "/internal/stats/charging?from={f}&to={t}", from, to));
    }

    public List<Map<String, Object>> chargers() {
        return list(get(charger, "/internal/stats/chargers"));
    }

    public Map<String, Object> createSampleReservations(Map<String, Object> body) {
        return map(post(reservation, "/internal/sample-history", body));
    }

    public Map<String, Object> createSampleCharging(Map<String, Object> body) {
        return map(post(charger, "/internal/sample-history", body));
    }

    public List<Integer> sampleUserIds() {
        return list(get(reservation, "/internal/sample-history/users"));
    }

    public Map<String, Object> deleteSampleCharging(List<Integer> userIds) {
        return map(post(charger, "/internal/sample-history/delete", Map.of("user_ids", userIds)));
    }

    public Map<String, Object> deleteSampleReservations() {
        try {
            return map(data(reservation.delete().uri("/internal/sample-history").retrieve().body(Map.class)));
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private Object get(RestClient client, String uri, Object... vars) {
        try {
            return data(client.get().uri(uri, vars).retrieve().body(Map.class));
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private Object post(RestClient client, String uri, Object body) {
        try {
            return data(client.post().uri(uri).body(body).retrieve().body(Map.class));
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private static Object data(Map<?, ?> body) {
        if (body == null || !Boolean.TRUE.equals(body.get("success"))) {
            throw unavailable();
        }
        return body.get("data");
    }

    @SuppressWarnings("unchecked")
    private static <T> Map<String, T> map(Object o) {
        return (Map<String, T>) o;
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> list(Object o) {
        return (List<T>) o;
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "STATS_UNAVAILABLE",
                "예약·충전 서비스에서 통계를 가져오지 못했습니다. 잠시 후 다시 시도하세요.");
    }
}
