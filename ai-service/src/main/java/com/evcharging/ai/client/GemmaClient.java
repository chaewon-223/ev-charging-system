package com.evcharging.ai.client;

import com.evcharging.ai.exception.ApiException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Gemma 호출 (Ollama의 /api/chat). 관리자·고객 AI가 같이 쓴다.
 * 연결이 안 되면 AI_UNAVAILABLE(503)을 던진다 → 다른 기능은 그대로 쓸 수 있게 화면에서 안내만 한다.
 */
@Component
public class GemmaClient {
    private final RestClient chatClient;
    private final RestClient quickClient;
    private final String model;

    public GemmaClient(@Value("${app.ollama-url}") String url,
                       @Value("${app.ollama-model}") String model,
                       @Value("${app.ollama-timeout-seconds}") long timeoutSeconds) {
        this.model = model;
        this.chatClient = RestClient.builder().baseUrl(url).requestFactory(factory(timeoutSeconds)).build();
        this.quickClient = RestClient.builder().baseUrl(url).requestFactory(factory(3)).build();
    }

    private static SimpleClientHttpRequestFactory factory(long readSeconds) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(3));
        f.setReadTimeout(Duration.ofSeconds(readSeconds));
        return f;
    }

    public String model() {
        return model;
    }

    /**
     * 시스템 지시문 + 질문으로 답을 받는다.
     * @param temperature 낮을수록 같은 질문에 같은 답 (분석은 0.2 정도)
     * @param maxTokens   답 길이 상한
     */
    public String chat(String system, String user, double temperature, int maxTokens) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("stream", false);
        body.put("keep_alive", "30m");   // 시연 중에 모델을 다시 올리느라 느려지지 않게
        body.put("messages", List.of(
                Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", user)));
        body.put("options", Map.of("temperature", temperature, "num_predict", maxTokens, "num_ctx", 8192));
        try {
            Map<?, ?> res = chatClient.post().uri("/api/chat").body(body).retrieve().body(Map.class);
            Object message = res == null ? null : res.get("message");
            Object content = message instanceof Map<?, ?> m ? m.get("content") : null;
            if (content == null || content.toString().isBlank()) {
                throw unavailable("AI가 빈 답을 보냈습니다. 다시 시도하세요.");
            }
            return content.toString().trim();
        } catch (RestClientException e) {
            throw unavailable("AI(Gemma)에 연결할 수 없습니다. 모델을 내려받는 중이거나 Ollama가 꺼져 있어요.");
        }
    }

    /** 연결 상태와 모델 준비 여부 (화면 표시용, 3초 안에 답한다) */
    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("model", model);
        try {
            Map<?, ?> res = quickClient.get().uri("/api/tags").retrieve().body(Map.class);
            List<?> models = res == null ? List.of() : (List<?>) res.get("models");
            boolean ready = models.stream()
                    .map(m -> String.valueOf(((Map<?, ?>) m).get("name")))
                    .anyMatch(n -> n.equals(model) || n.equals(model + ":latest"));
            out.put("connected", true);
            out.put("model_ready", ready);
        } catch (RestClientException | ClassCastException e) {
            out.put("connected", false);
            out.put("model_ready", false);
        }
        return out;
    }

    private static ApiException unavailable(String message) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE", message);
    }
}
