package com.sharecampus.gateway.filter;

import com.alibaba.csp.sentinel.slots.block.flow.*;
import com.alibaba.csp.sentinel.slots.block.degrade.*;
import java.util.List;
import java.time.Duration;
import org.junit.jupiter.api.*;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.http.HttpStatus;
import reactor.core.publisher.Mono;
import static org.junit.jupiter.api.Assertions.*;

class SentinelProtectionFilterTest {
    private final SentinelProtectionFilter filter = new SentinelProtectionFilter();
    private MockServerWebExchange exchange(String id) {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/test").build());
        exchange.getAttributes().put(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR,
                Route.async().id(id).uri("http://localhost").predicate(e -> true).build());
        return exchange;
    }
    @AfterEach void reset() {
        FlowRuleManager.loadRules(List.of());
        DegradeRuleManager.loadRules(List.of());
    }
    @Test void changingRulesChangesRunningFilterWithoutRestart() {
        var rule = new FlowRule("route:dynamic").setCount(0).setGrade(1);
        FlowRuleManager.loadRules(List.of(rule));
        var blocked = exchange("dynamic");
        filter.filter(blocked, e -> { fail("Downstream should be blocked"); return Mono.empty(); }).block();
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, blocked.getResponse().getStatusCode());
        FlowRuleManager.loadRules(List.of());
        var accepted = exchange("dynamic");
        filter.filter(accepted, e -> { e.getResponse().setStatusCode(HttpStatus.OK); return Mono.empty(); }).block();
        assertEquals(HttpStatus.OK, accepted.getResponse().getStatusCode());
    }
    @Test void downstreamFailuresOpenCircuitAndSuccessfulProbeRecovers() throws Exception {
        var rule = new DegradeRule("route:circuit").setGrade(1).setCount(0.5).setTimeWindow(1)
                .setMinRequestAmount(1).setStatIntervalMs(10000);
        DegradeRuleManager.loadRules(List.of(rule));
        filter.filter(exchange("circuit"), e -> {
            e.getResponse().setStatusCode(HttpStatus.INTERNAL_SERVER_ERROR); return Mono.empty();
        }).block();
        var blocked = exchange("circuit");
        filter.filter(blocked, e -> Mono.empty()).block();
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, blocked.getResponse().getStatusCode());
        Thread.sleep(1100);
        var probe = exchange("circuit");
        filter.filter(probe, e -> { e.getResponse().setStatusCode(HttpStatus.OK); return Mono.empty(); }).block();
        assertEquals(HttpStatus.OK, probe.getResponse().getStatusCode());
    }
}
