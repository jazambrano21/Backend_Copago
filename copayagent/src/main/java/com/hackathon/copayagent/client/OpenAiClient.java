package com.hackathon.copayagent.client;

import com.hackathon.copayagent.dto.OpenAiRequest;
import com.hackathon.copayagent.dto.OpenAiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

@Component
@RequiredArgsConstructor
public class OpenAiClient {
    private final WebClient openAiWebClient;

    @Value("${openai.api-key}")
    private String apiKey;

    public Mono<OpenAiResponse> getSpecialtyAndPriority(OpenAiRequest request) {
        return openAiWebClient.post()
                .uri("/v1/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(request)
                .retrieve()
                .bodyToMono(OpenAiResponse.class)
                .timeout(java.time.Duration.ofSeconds(10))
                .onErrorResume(WebClientResponseException.class, ex -> Mono.error(new RuntimeException("OpenAI API error: " + ex.getMessage())))
                .onErrorResume(ex -> Mono.error(new RuntimeException("OpenAI error: " + ex.getMessage())));
    }
}
