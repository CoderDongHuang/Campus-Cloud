package com.sharecampus.common.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharecampus.common.core.exception.BizException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import java.time.Instant;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class SchoolAdapterClientTest {
    private static final String SECRET="01234567890123456789012345678901";

    @Test void adapterSignsRawRequestWithTenantAndOperation() {
        var builder=RestClient.builder();
        var server=MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("https://school.example/adapter/payments")).andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(request-> {
                    var headers=request.getHeaders();
                    String body=((org.springframework.mock.http.client.MockClientHttpRequest)request).getBodyAsString();
                    IntegrationSignature.verify(SECRET,"payment:create:3",headers.getFirst("X-School-Timestamp"),
                            headers.getFirst("X-School-Nonce"),body,headers.getFirst("X-School-Signature"));
                    assertEquals("payment:create:3",headers.getFirst("X-School-Scope"));
                }).andRespond(withSuccess("{\"tradeNo\":\"CP-1\"}",MediaType.APPLICATION_JSON));
        var client=new SchoolAdapterClient("https://school.example/adapter",SECRET,new ObjectMapper(),builder);
        assertEquals("CP-1",client.post("/payments","payment:create:3",Map.of("amount","12.50")).path("tradeNo").asText());
        server.verify();
    }

    @Test void signatureRejectsBodyTenantTimestampAndMalformedHeader() {
        String timestamp=Long.toString(Instant.now().getEpochSecond());
        String nonce="batch000000000001";
        String signature=IntegrationSignature.sign(SECRET,"roster:3",timestamp,nonce,"[]");
        assertDoesNotThrow(()->IntegrationSignature.verify(SECRET,"roster:3",timestamp,nonce,"[]",signature.toUpperCase()));
        assertThrows(BizException.class,()->IntegrationSignature.verify(SECRET,"roster:4",timestamp,nonce,"[]",signature));
        assertThrows(BizException.class,()->IntegrationSignature.verify(SECRET,"roster:3",timestamp,nonce,"[{}]",signature));
        assertThrows(BizException.class,()->IntegrationSignature.verify(SECRET,"roster:3","0",nonce,"[]",signature));
        assertThrows(BizException.class,()->IntegrationSignature.verify(SECRET,"roster:3",timestamp,null,"[]",signature));
        assertThrows(BizException.class,()->IntegrationSignature.verify(SECRET,"roster:3",timestamp,nonce,"[]","invalid"));
    }

    @Test void adapterRejectsInsecureUrlAndShortSecret() {
        assertThrows(IllegalArgumentException.class,()->new SchoolAdapterClient("http://school.example","x",new ObjectMapper()));
        assertThrows(IllegalStateException.class,()->IntegrationSignature.sign("short","scope","1","nonce","{}"));
    }
}
