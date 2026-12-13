package com.evcharging.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Gemma(Ollama)를 쓰는 AI 기능. 관리자 AI 분석과 고객 AI 도우미가 여기에 있다. */
@SpringBootApplication
public class AiServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(AiServiceApplication.class, args);
    }
}
