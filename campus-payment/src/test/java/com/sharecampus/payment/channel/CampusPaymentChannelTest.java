package com.sharecampus.payment.channel;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.security.*;
import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CampusPaymentChannelTest {
    private static final String SECRET="01234567890123456789012345678901";
    private final ObjectMapper json=new ObjectMapper();
    @AfterEach void clear() { UserContext.clear(); }

    @Test void rawCallbackCannotBeAlteredAfterVerification() {
        var channel=new CampusPaymentChannel(json,"https://school.example",SECRET);
        String body="{\"tenantId\":\"3\",\"tradeNo\":\"CP-1\",\"payOrderNo\":\"PAY3-1\",\"amount\":\"12.50\",\"currency\":\"CNY\",\"status\":\"SUCCESS\"}";
        String timestamp=Long.toString(Instant.now().getEpochSecond());
        String nonce="callback0000000001";
        String signature=IntegrationSignature.sign(SECRET,"payment:notify",timestamp,nonce,body);
        var params=channel.parseCallback(body,timestamp,nonce,signature);
        assertTrue(channel.verifyCallback(params));
        params.put("amount","0.01");
        assertFalse(channel.verifyCallback(params));
        assertThrows(BizException.class,()->channel.parseCallback(body.replace("12.50","0.01"),timestamp,nonce,signature));
    }

    @Test void adapterUsesStablePaymentAndRefundKeysAndProvidesCheckout() throws Exception {
        UserContext identity=new UserContext(); identity.setTenantId(3L); identity.setUserId(7L); UserContext.set(identity);
        try (var construction=mockConstruction(SchoolAdapterClient.class,(mock,context)-> {
            when(mock.post(eq("/payments"),eq("payment:create:3"),any()))
                    .thenReturn(json.readTree("{\"tradeNo\":\"CP-1\"}"));
            when(mock.post(eq("/payments/query"),eq("payment:query:3"),any()))
                    .thenReturn(json.readTree("{\"status\":\"PAYING\",\"checkoutUrl\":\"https://school.example/pay/CP-1\"}"));
            when(mock.post(eq("/refunds"),eq("payment:refund:3"),any()))
                    .thenReturn(json.readTree("{\"refundNo\":\"REF-1\"}"));
            when(mock.post(eq("/refunds/query"),eq("payment:refund-query:3"),any()))
                    .thenReturn(json.readTree("{\"status\":\"PROCESSING\"}"));
        })) {
            var channel=new CampusPaymentChannel(json,"https://school.example",SECRET);
            assertEquals("CP-1",channel.pay("PAY3-1",new BigDecimal("12.50"),"order"));
            assertEquals("https://school.example/pay/CP-1",channel.launch("CP-1").get("checkoutUrl"));
            assertEquals("REF-1",channel.refundWithId("REF-1","CP-1",new BigDecimal("12.50"),new BigDecimal("12.50"),"cancel"));
            assertEquals("PROCESSING",channel.queryRefund("REF-1"));
            verify(construction.constructed().get(0)).post(eq("/refunds"),eq("payment:refund:3"),argThat(payload->
                    "REF-1".equals(((Map<?,?>)payload).get("refundNo"))));
        }
    }
}
