package com.evcharging.reservation.client;

import com.evcharging.reservation.exception.ApiException;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** charger-service 호출 (다른 서비스의 DB는 직접 보지 않는다) */
@Component
public class ChargerClient {
    private final RestClient client;
    private final Map<Integer, String> names = new ConcurrentHashMap<>();

    public ChargerClient(@Value("${app.charger-service-url}") String url) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    public void requireUsable(Integer chargerId) {
        Body body;
        try {
            body = client.get().uri("/api/chargers/{id}", chargerId).retrieve().body(Body.class);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CHARGER_NOT_FOUND", "충전기를 찾을 수 없습니다.");
        } catch (RestClientException e) {
            throw unavailable();
        }
        if (body == null || body.data() == null) {
            throw unavailable();
        }
        if ("MAINTENANCE".equals(body.data().status())) {
            throw new ApiException(HttpStatus.CONFLICT, "CHARGER_UNAVAILABLE", "점검 중인 충전기입니다.");
        }
    }

    /** 알림 문구용. 실패하면 번호로 대신한다. */
    public String chargerName(Integer chargerId) {
        String name = names.computeIfAbsent(chargerId, id -> {
            try {
                Body body = client.get().uri("/api/chargers/{id}", id).retrieve().body(Body.class);
                return body.data().name() + " 충전기";
            } catch (RuntimeException e) {
                return null; // 저장하지 않고 다음에 다시 시도
            }
        });
        return name != null ? name : chargerId + "번 충전기";
    }

    private ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "충전기 서비스에 연결할 수 없습니다.");
    }

    private record Body(Charger data) {
    }

    private record Charger(@JsonProperty("charger_status") String status,
                           @JsonProperty("charger_name") String name) {
    }
}
