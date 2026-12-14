package com.sharecampus.search.service;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.SortOrder;
import co.elastic.clients.elasticsearch.core.SearchResponse;
import com.sharecampus.common.mq.MqConstants;
import com.sharecampus.common.mq.MqMessage;
import com.sharecampus.search.entity.ProductDoc;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SearchService {

    private final ElasticsearchClient esClient;
    private final StringRedisTemplate redisTemplate;

    /** 商品搜索 */
    public List<ProductDoc> search(String keyword, int page, int size, Long tenantId) throws Exception {
        if (keyword == null || keyword.isBlank() || keyword.length() > 200 || page < 1 || size < 1 || size > 100
                || (long) page * size > 10000) throw new IllegalArgumentException("Invalid search parameters");
        // 记录热词
        redisTemplate.opsForZSet().incrementScore("hot:search:" + tenantId, keyword, 1);

        SearchResponse<ProductDoc> response = esClient.search(s -> s
                .index("campus_product_spu")
                .query(q -> q.bool(b -> b
                        .must(m -> m.term(t -> t.field("tenantId").value(tenantId)))
                        .must(m -> m.term(t -> t.field("status").value(1)))
                        .should(s1 -> s1.match(m -> m.field("name").query(keyword).boost(3.0f)))
                        .should(s2 -> s2.match(m -> m.field("description").query(keyword).boost(1.0f)))
                        .minimumShouldMatch("1")))
                .sort(so -> so.field(f -> f.field("salesCount").order(SortOrder.Desc)))
                .from((page - 1) * size)
                .size(size), ProductDoc.class);

        return response.hits().hits().stream()
                .map(h -> h.source())
                .collect(Collectors.toList());
    }

    /** 热搜词 TOP N */
    public java.util.List<String> hotKeywords(int topN) {
        var set = redisTemplate.opsForZSet().reverseRange("hot:search:" + com.sharecampus.common.security.AccessGuard.tenantId(), 0, topN - 1);
        return set != null ? new java.util.ArrayList<>(set) : java.util.Collections.emptyList();
    }

    private final ObjectMapper objectMapper = new ObjectMapper();

    /** Canal binlog同步消费者 — 处理Canal原生flatMessage格式 */
    @RabbitListener(queues = "canal.data.sync.queue")
    @SuppressWarnings("unchecked")
    public void handleCanalSync(org.springframework.amqp.core.Message message) throws Exception {
        Map<String, Object> event = objectMapper.readValue(message.getBody(), Map.class);
        if (Boolean.TRUE.equals(event.get("isDdl"))) return;
        if (event.get("table") != null && !"product_spu".equals(event.get("table"))) return;
        if (event.get("database") != null && !"campus_product".equals(event.get("database"))) return;
        String type = String.valueOf(event.get("type"));
        if (!List.of("INSERT", "UPDATE", "DELETE").contains(type)) return;
        List<Map<String, Object>> rows = (List<Map<String, Object>>) event.get("data");
        if (rows == null) return;
        for (Map<String, Object> row : rows) project(row, type, true, 0L);
    }

    @RabbitListener(queues = MqConstants.DB_SYNC_PRODUCT_QUEUE)
    @SuppressWarnings("unchecked")
    public void handleProductSync(MqMessage message) throws Exception {
        Map<String, Object> event = objectMapper.readValue(message.getData(), Map.class);
        Map<String, Object> row = (Map<String, Object>) event.get("product");
        if (row == null) throw new IllegalArgumentException("Missing product snapshot");
        project(row, String.valueOf(event.getOrDefault("type", "INSERT")), false, message.getTenantId());
    }

    private void project(Map<String, Object> row, String type, boolean canal, Long defaultTenant) throws Exception {
        ProductDoc doc = new ProductDoc();
        doc.setSpuId(Long.valueOf(row.get("id").toString()));
        Object tenant = row.get(canal ? "tenant_id" : "tenantId");
        doc.setTenantId(tenant == null ? defaultTenant : Long.valueOf(tenant.toString()));
        doc.setName((String) row.get("name"));
        doc.setDescription((String) row.get("description"));
        Object status = row.get("status");
        Object deleted = row.get(canal ? "is_deleted" : "isDeleted");
        boolean tombstone = "DELETE".equals(type) || "1".equals(String.valueOf(deleted));
        doc.setStatus(tombstone ? 0 : status == null ? 1 : Integer.valueOf(status.toString()));
        Object sales = row.get(canal ? "sales_count" : "salesCount");
        doc.setSalesCount(sales == null ? 0 : Integer.valueOf(sales.toString()));
        Object revision = row.get(canal ? "projection_version" : "projectionVersion");
        long version = (revision == null ? 0L : Long.parseLong(revision.toString())) + 1;
        if ("DELETE".equals(type) && canal) version++;
        final long externalVersion = version;
        try {
            esClient.index(i -> i.index("campus_product_spu").id(doc.getSpuId().toString())
                    .version(externalVersion).versionType(co.elastic.clients.elasticsearch._types.VersionType.ExternalGte)
                    .document(doc));
        } catch (co.elastic.clients.elasticsearch._types.ElasticsearchException exception) {
            if (exception.status() != 409) throw exception;
            log.debug("Ignored stale product projection id={}, version={}", doc.getSpuId(), version);
        }
    }
}
