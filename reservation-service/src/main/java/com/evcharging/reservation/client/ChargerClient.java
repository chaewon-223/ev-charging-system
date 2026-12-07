package com.evcharging.reservation.client;

import com.evcharging.reservation.exception.ApiException;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * charger-service 호출 (다른 서비스의 DB는 직접 보지 않는다).
 * 이 RestClient는 Spring 설정(snake_case)을 쓰지 않으므로 JSON 이름을 직접 지정한다.
 */
@Component
public class ChargerClient {
    private final RestClient client;
    /** 충전기의 충전소·종류·이름은 바뀌지 않으므로 기억해 둔다 (상태는 매번 새로 읽음) */
    private final Map<Integer, Charger> fixed = new ConcurrentHashMap<>();

    public ChargerClient(@Value("${app.charger-service-url}") String url) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(url).requestFactory(factory).build();
    }

    /** 지금 상태를 포함한 충전기 정보 */
    public Charger get(Integer chargerId) {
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
        fixed.put(chargerId, body.data());
        return body.data();
    }

    public Charger requireUsable(Integer chargerId) {
        Charger c = get(chargerId);
        if (c.isMaintenance()) {
            throw new ApiException(HttpStatus.CONFLICT, "CHARGER_UNAVAILABLE", "점검 중인 충전기입니다.");
        }
        return c;
    }

    /** 같은 충전소의 충전기들 (지금 상태 포함) */
    public List<Charger> stationChargers(Integer stationId) {
        try {
            ListBody body = client.get().uri("/api/stations/{id}/chargers", stationId).retrieve().body(ListBody.class);
            if (body == null || body.data() == null) {
                throw unavailable();
            }
            body.data().forEach(c -> fixed.put(c.chargerId(), c));
            return body.data();
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    /** 충전소·종류 (자동 배정처럼 DB 잠금 중에 부르는 곳은 기억해 둔 값을 쓴다) */
    public Charger fixedInfo(Integer chargerId) {
        Charger c = fixed.get(chargerId);
        return c != null ? c : get(chargerId);
    }

    /** 알림 문구용. 실패하면 번호로 대신한다. */
    public String chargerName(Integer chargerId) {
        try {
            return fixedInfo(chargerId).name() + " 충전기";
        } catch (RuntimeException e) {
            return chargerId + "번 충전기";
        }
    }

    private ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                "충전기 서비스에 연결할 수 없습니다.");
    }

    private record Body(Charger data) {
    }

    private record ListBody(List<Charger> data) {
    }

    public record Charger(@JsonProperty("charger_id") Integer chargerId,
                          @JsonProperty("station_id") Integer stationId,
                          @JsonProperty("charger_name") String name,
                          @JsonProperty("charger_type") String type,
                          @JsonProperty("charger_status") String status) {
        public boolean isMaintenance() {
            return "MAINTENANCE".equals(status);
        }

        public String typeLabel() {
            return "FAST".equals(type) ? "급속" : "완속";
        }
    }
}
