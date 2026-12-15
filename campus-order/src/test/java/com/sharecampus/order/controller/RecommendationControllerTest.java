package com.sharecampus.order.controller;

import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.order.entity.Order;
import com.sharecampus.order.feign.WorkerProfileClient;
import com.sharecampus.order.service.OrderService;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RecommendationControllerTest {
    @Test void ranksAcrossPagesAndSkipsExpiredAppointments() {
        var identity = new UserContext();
        identity.setUserType("WORKER");
        identity.setUserId(7L);
        identity.setTenantId(3L);
        UserContext.set(identity);
        try {
            var orders = mock(OrderService.class);
            var profiles = mock(WorkerProfileClient.class);
            when(profiles.profile()).thenReturn(Result.success(Map.of("id", "7", "serviceSkills", List.of("CAMPUS_PICKUP"))));
            var first = new ArrayList<Order>();
            for (int i = 100; i > 0; i--) first.add(order("B" + i, "自行车维修", i));
            when(orders.workOrders(true, null, 1, 100, 7L)).thenReturn(first);
            when(orders.workOrders(true, null, 2, 100, 7L)).thenReturn(List.of(
                    order("old", "校园代取", -1), order("new", "校园代取", 120)));
            var result = new RecommendationController(orders, profiles).recommendations().getData();
            assertEquals(10, result.size());
            assertEquals("new", result.get(0).order().getOrderNo());
            assertTrue(result.get(0).matched());
            assertEquals("B1", result.get(1).order().getOrderNo());
            assertFalse(result.get(1).matched());
        } finally {
            UserContext.clear();
        }
    }

    private Order order(String id, String name, int minutes) {
        var order = new Order();
        order.setOrderNo(id);
        order.setServiceName(name);
        order.setAppointmentTime(LocalDateTime.now().plusMinutes(minutes));
        return order;
    }
}
