package com.spiedopos.analytics.application.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.analytics.domain.model.SalesEventRecord;
import com.spiedopos.analytics.domain.port.output.SalesEventStorePort;
import com.spiedopos.sales.domain.event.OrderCreatedEvent;
import com.spiedopos.sales.domain.event.OrderPaidEvent;
import com.spiedopos.sales.domain.event.OrderStatusChangedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.Map;

@Service
public class SalesAnalyticsEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(SalesAnalyticsEventConsumer.class);

    private final SalesEventStorePort eventStorePort;
    private final ObjectMapper objectMapper;

    public SalesAnalyticsEventConsumer(SalesEventStorePort eventStorePort, ObjectMapper objectMapper) {
        this.eventStorePort = eventStorePort;
        this.objectMapper = objectMapper;
    }

    @Async
    @EventListener
    public void onOrderCreated(OrderCreatedEvent event) {
        try {
            String payloadJson = objectMapper.writeValueAsString(Map.of(
                    "orderNumber", event.orderNumber(),
                    "channel", event.order().getChannel().name(),
                    "total", event.order().getTotal().getAmount(),
                    "itemCount", event.order().getItems().size(),
                    "customer", event.order().getCustomerInfo().name()
            ));

            SalesEventRecord record = SalesEventRecord.create(
                    event.orderId(),
                    "ORDER_CREATED",
                    payloadJson,
                    event.occurredAt()
            );
            eventStorePort.append(record);
            log.debug("Analytics event recorded: ORDER_CREATED for order {}", event.orderNumber());
        } catch (Exception e) {
            log.error("Failed persisting ORDER_CREATED analytics event: {}", e.getMessage());
        }
    }

    @Async
    @EventListener
    public void onOrderPaid(OrderPaidEvent event) {
        try {
            String payloadJson = objectMapper.writeValueAsString(Map.of(
                    "orderNumber", event.orderNumber(),
                    "totalPaid", event.order().getTotal().getAmount(),
                    "channel", event.order().getChannel().name(),
                    "paidAt", event.occurredAt().toString()
            ));

            SalesEventRecord record = SalesEventRecord.create(
                    event.orderId(),
                    "ORDER_PAID",
                    payloadJson,
                    event.occurredAt()
            );
            eventStorePort.append(record);
            log.debug("Analytics event recorded: ORDER_PAID for order {}", event.orderNumber());
        } catch (Exception e) {
            log.error("Failed persisting ORDER_PAID analytics event: {}", e.getMessage());
        }
    }

    @Async
    @EventListener
    public void onOrderStatusChanged(OrderStatusChangedEvent event) {
        try {
            String payloadJson = objectMapper.writeValueAsString(Map.of(
                    "orderNumber", event.orderNumber(),
                    "previousStatus", event.previousStatus().name(),
                    "newStatus", event.newStatus().name()
            ));

            SalesEventRecord record = SalesEventRecord.create(
                    event.orderId(),
                    "ORDER_STATUS_CHANGED",
                    payloadJson,
                    event.occurredAt()
            );
            eventStorePort.append(record);
            log.debug("Analytics event recorded: ORDER_STATUS_CHANGED for order {}", event.orderNumber());
        } catch (Exception e) {
            log.error("Failed persisting ORDER_STATUS_CHANGED analytics event: {}", e.getMessage());
        }
    }
}
