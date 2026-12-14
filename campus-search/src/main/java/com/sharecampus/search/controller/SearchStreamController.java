package com.sharecampus.search.controller;

import com.sharecampus.common.security.AccessGuard;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api/v1/search")
public class SearchStreamController {
    private final WebClient client;
    private final String sharedKey;

    public SearchStreamController(@Value("${campus.stream.url:http://localhost:8091}") String url,
                                  @Value("${campus.stream.shared-key:}") String sharedKey) {
        this.client = WebClient.builder().baseUrl(url)
                .clientConnector(new org.springframework.http.client.reactive.ReactorClientHttpConnector(
                        reactor.netty.http.client.HttpClient.create().option(
                                io.netty.channel.ChannelOption.CONNECT_TIMEOUT_MILLIS, 3000)))
                .codecs(config -> config.defaultCodecs().maxInMemorySize(65536)).build();
        this.sharedKey = sharedKey;
    }

    @GetMapping(value = "/product/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> stream(@RequestParam String keyword,
                                               @RequestParam(defaultValue = "20") int size) {
        AccessGuard.userId();
        long tenantId = AccessGuard.tenantId();
        if (keyword.isBlank() || keyword.length() > 200 || size < 1 || size > 100)
            throw new IllegalArgumentException("Invalid stream parameters");
        if (sharedKey.isBlank()) throw new IllegalStateException("CAMPUS_STREAM_SHARED_KEY is required");
        return client.get().uri(builder -> builder.path("/search/stream").queryParam("keyword", keyword)
                        .queryParam("size", size).build())
                .header("X-Stream-Key", sharedKey).header("X-Tenant-Id", Long.toString(tenantId))
                .accept(MediaType.TEXT_EVENT_STREAM).retrieve()
                .bodyToFlux(new ParameterizedTypeReference<ServerSentEvent<String>>() {})
                .timeout(Duration.ofSeconds(15))
                .onErrorResume(error -> Flux.just(ServerSentEvent.<String>builder(
                        "{\"code\":\"UPSTREAM_UNAVAILABLE\"}").event("error").build()));
    }
}
