package com.evcharging.ai.client;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 손님 화면이 쓰는 공개 정책 API(예약 규칙·충전 요금)를 불러 합친다. 고객 AI 도우미가 도움말의 숫자를 채울 때 쓴다.
 * 한 서비스가 꺼져 있어도 나머지 값은 돌려준다 (못 받은 값은 빠짐).
 */
@Component
public class PolicyClient {
    private final RestClient charger;
    private final RestClient reservation;

    public PolicyClient(@Value("${app.charger-service-url}") String chargerUrl,
                        @Value("${app.reservation-service-url}") String reservationUrl) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(3));
        f.setReadTimeout(Duration.ofSeconds(5));
        this.charger = RestClient.builder().baseUrl(chargerUrl).requestFactory(f).build();
        this.reservation = RestClient.builder().baseUrl(reservationUrl).requestFactory(f).build();
    }

    /** 예약 규칙 + 충전 규칙. 값 이름은 API의 snake_case 그대로 (slot_minutes, fast_price_per_kwh ...) */
    public Map<String, Object> policy() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.putAll(data(reservation, "/api/reservations/policy"));
        out.putAll(data(charger, "/api/chargers/policy"));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(RestClient client, String uri) {
        try {
            Map<String, Object> body = client.get().uri(uri).retrieve().body(Map.class);
            if (body != null && Boolean.TRUE.equals(body.get("success")) && body.get("data") instanceof Map<?, ?> d) {
                return (Map<String, Object>) d;
            }
        } catch (RestClientException e) {
            // 서비스가 꺼져 있으면 그 값만 빼고 답한다
        }
        return Map.of();
    }
}
