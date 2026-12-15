package com.sharecampus.order.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.AccessGuard;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.feign.WorkerProfileClient;
import com.sharecampus.order.service.OrderService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequiredArgsConstructor
public class RecommendationController {
    private final OrderService orders;
    private final WorkerProfileClient profiles;
    private static final Map<String, String> SKILLS = Map.ofEntries(
            Map.entry("BICYCLE_REPAIR", "自行车|单车"), Map.entry("CAMPUS_PICKUP", "代取|取件|代拿"),
            Map.entry("CUSTOM_SERVICE", "自定义服务"), Map.entry("ROOM_CLEANING", "保洁|宿舍清洁"),
            Map.entry("DEEP_CLEANING", "深度清洁|深度保洁"), Map.entry("AIRCON_CLEANING", "空调清洗"),
            Map.entry("APPLIANCE_CLEANING", "家电清洗"), Map.entry("LAUNDRY", "洗衣服务|日常洗衣|衣物洗护"),
            Map.entry("BEDDING", "床品|被褥"), Map.entry("SHOE_CLEANING", "洗鞋|鞋靴"),
            Map.entry("DRY_CLEANING", "干洗"), Map.entry("AIRCON_REPAIR", "空调维修"),
            Map.entry("WASHER_REPAIR", "洗衣机维修"), Map.entry("FRIDGE_REPAIR", "冰箱维修"),
            Map.entry("HEATER_REPAIR", "热水器维修"), Map.entry("SMALL_APPLIANCE", "小家电"),
            Map.entry("ELECTRICAL", "电路|电气"), Map.entry("PLUMBING", "水管|卫浴"),
            Map.entry("LOCK", "门窗|锁具"), Map.entry("FURNITURE", "家具"), Map.entry("NETWORK", "网络调试"));

    public record Suggestion(Order order, boolean matched) {}

    @GetMapping("/api/v1/order/worker/recommendations")
    public Result<List<Suggestion>> recommendations() {
        AccessGuard.requireRole("WORKER");
        Long workerId = AccessGuard.userId();
        var profile = profiles.profile();
        if (profile.getCode() != 200 || profile.getData() == null
                || !workerId.toString().equals(String.valueOf(profile.getData().get("id"))))
            return Result.fail(503, "服务技能加载失败");
        var skills = profile.getData().get("serviceSkills") instanceof List<?> list ? list : List.of();
        var keywords = skills.stream().map(SKILLS::get).filter(Objects::nonNull)
                .flatMap(words -> Arrays.stream(words.split("[|]"))).toList();
        var now = LocalDateTime.now();
        var best = new TreeSet<>(Comparator.comparing(Suggestion::matched).reversed()
                .thenComparing(item -> item.order().getAppointmentTime()).thenComparing(item -> item.order().getOrderNo()));
        for (int page = 1; ; page++) {
            var rows = orders.workOrders(true, null, page, 100, workerId);
            for (Order order : rows) {
                if (order.getAppointmentTime() == null || !order.getAppointmentTime().isAfter(now)) continue;
                String service = order.getServiceName() + " " + order.getSkuName();
                best.add(new Suggestion(order, keywords.stream().anyMatch(service::contains)));
                if (best.size() > 10) best.pollLast();
            }
            if (rows.size() < 100) break;
        }
        return Result.success(List.copyOf(best));
    }
}
