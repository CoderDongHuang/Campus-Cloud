package com.sharecampus.search.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.IndexRequest;
import co.elastic.clients.util.ObjectBuilder;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.search.entity.ProductDoc;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

class SearchTenantSyncTest {
    @Test
    void productMessagesPreserveTenantAndPublicationStatusIncludingOlderPayloads() throws Exception {
        List<ProductDoc> indexed = new ArrayList<>();
        SearchService service = service(indexed);
        MqMessage current = MqMessage.builder().tenantId(31L).messageId("current")
                .data("{\"product\":{\"id\":101,\"tenantId\":31,\"name\":\"repair\",\"status\":0}}")
                .build();
        service.handleProductSync(current);
        MqMessage older = MqMessage.builder().tenantId(32L).messageId("older")
                .data("{\"product\":{\"id\":102,\"name\":\"repair\",\"status\":1}}")
                .build();
        service.handleProductSync(older);
        assertEquals(2, indexed.size());
        assertEquals(31L, indexed.get(0).getTenantId());
        assertEquals(0, indexed.get(0).getStatus());
        assertEquals(32L, indexed.get(1).getTenantId());
        assertEquals(1, indexed.get(1).getStatus());
    }

    @Test
    void canalMessagesPreservePhysicalTenantColumnAndLegacyDefault() throws Exception {
        List<ProductDoc> indexed = new ArrayList<>();
        SearchService service = service(indexed);
        String payload = "{\"type\":\"INSERT\",\"data\":[{\"id\":\"101\",\"tenant_id\":\"31\",\"name\":\"repair\"},{\"id\":\"102\",\"name\":\"legacy\"}]}";
        service.handleCanalSync(new Message(payload.getBytes(StandardCharsets.UTF_8), new MessageProperties()));
        assertEquals(2, indexed.size());
        assertEquals(31L, indexed.get(0).getTenantId());
        assertEquals(0L, indexed.get(1).getTenantId());
    }

    @Test
    void databaseDeletionCreatesTombstoneAndSkipsOtherTables() throws Exception {
        List<ProductDoc> indexed = new ArrayList<>();
        SearchService service = service(indexed);
        String payload = "{\"table\":\"product_spu\",\"type\":\"DELETE\",\"data\":[{\"id\":\"103\",\"projection_version\":\"8\"}]}";
        service.handleCanalSync(new Message(payload.getBytes(StandardCharsets.UTF_8), new MessageProperties()));
        assertEquals(0, indexed.get(0).getStatus());
        service.handleCanalSync(new Message(payload.replace("product_spu", "product_sku").getBytes(StandardCharsets.UTF_8), new MessageProperties()));
        assertEquals(1, indexed.size());
    }

    @Test
    void projectionFailurePropagatesForBrokerRetry() throws Exception {
        ElasticsearchClient client = mock(ElasticsearchClient.class);
        org.mockito.Mockito.doThrow(new java.io.IOException("ES unavailable")).when(client).index(any(Function.class));
        SearchService service = new SearchService(client, mock(StringRedisTemplate.class));
        MqMessage message = MqMessage.builder().tenantId(1L).data("{\"product\":{\"id\":1}}").build();
        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class, () -> service.handleProductSync(message));
    }

    private SearchService service(List<ProductDoc> indexed) throws Exception {
        ElasticsearchClient client = mock(ElasticsearchClient.class);
        doAnswer(invocation -> {
            Function<IndexRequest.Builder<ProductDoc>, ObjectBuilder<IndexRequest<ProductDoc>>> configure = invocation.getArgument(0);
            indexed.add(configure.apply(new IndexRequest.Builder<>()).build().document());
            return null;
        }).when(client).index(any(Function.class));
        return new SearchService(client, mock(StringRedisTemplate.class));
    }
}
