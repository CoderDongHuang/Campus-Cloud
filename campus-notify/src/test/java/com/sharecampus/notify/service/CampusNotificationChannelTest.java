package com.sharecampus.notify.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sharecampus.common.security.SchoolAdapterClient;
import com.sharecampus.notify.entity.MessageRecord;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class CampusNotificationChannelTest {
    @Test void channelRequiresConfirmedDeliveryAndSendsStableEventKey() throws Exception {
        ObjectMapper json=new ObjectMapper();
        try (var construction=mockConstruction(SchoolAdapterClient.class,(mock,context)-> {
            when(mock.post(eq("/messages"),eq("message:send:3"),any()))
                    .thenReturn(json.readTree("{\"status\":\"ACCEPTED\",\"receiptId\":\"R-1\"}"))
                    .thenReturn(json.readTree("{\"status\":\"DELIVERED\",\"receiptId\":\"R-1\"}"));
        })) {
            var channel=new CampusNotificationChannel(json,"https://school.example","01234567890123456789012345678901");
            MessageRecord record=new MessageRecord();
            record.setTenantId(3L); record.setUserId(7L); record.setEventKey("EVENT-1:SMS");
            record.setTitle("Order"); record.setContent("ORD-1");
            assertThrows(IllegalStateException.class,()->channel.send(record));
            assertEquals("R-1",channel.send(record));
            verify(construction.constructed().get(0),times(2)).post(eq("/messages"),eq("message:send:3"),
                    argThat(payload->"EVENT-1:SMS".equals(((Map<?,?>)payload).get("eventKey"))));
        }
    }
}
