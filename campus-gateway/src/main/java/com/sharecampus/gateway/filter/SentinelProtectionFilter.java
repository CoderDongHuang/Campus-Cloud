package com.sharecampus.gateway.filter;

import com.alibaba.csp.sentinel.AsyncEntry;
import com.alibaba.csp.sentinel.EntryType;
import com.alibaba.csp.sentinel.SphU;
import com.alibaba.csp.sentinel.Tracer;
import com.alibaba.csp.sentinel.slots.block.BlockException;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeException;
import java.nio.charset.StandardCharsets;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Component
public class SentinelProtectionFilter implements GlobalFilter, Ordered {
    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        if (route == null) return chain.filter(exchange);
        return Mono.defer(() -> {
            final AsyncEntry entry;
            try {
                entry = SphU.asyncEntry("route:" + route.getId(), EntryType.OUT);
            } catch (BlockException blocked) {
                boolean degraded = blocked instanceof DegradeException;
                exchange.getResponse().setStatusCode(degraded ? HttpStatus.SERVICE_UNAVAILABLE : HttpStatus.TOO_MANY_REQUESTS);
                exchange.getResponse().getHeaders().setContentType(MediaType.APPLICATION_JSON);
                exchange.getResponse().getHeaders().set("Retry-After", "1");
                byte[] body = ("{\"code\":\"" + (degraded ? "CIRCUIT_OPEN" : "RATE_LIMITED") + "\"}")
                        .getBytes(StandardCharsets.UTF_8);
                return exchange.getResponse().writeWith(Mono.just(exchange.getResponse().bufferFactory().wrap(body)));
            }
            return Mono.defer(() -> chain.filter(exchange))
                    .doOnSuccess(ignored -> {
                        if (exchange.getResponse().getStatusCode() != null
                                && exchange.getResponse().getStatusCode().is5xxServerError())
                            Tracer.traceEntry(new IllegalStateException("Downstream server error"), entry);
                    })
                    .doOnError(error -> Tracer.traceEntry(error, entry))
                    .doFinally(signal -> entry.exit());
        });
    }

    @Override
    public int getOrder() { return -10; }
}
