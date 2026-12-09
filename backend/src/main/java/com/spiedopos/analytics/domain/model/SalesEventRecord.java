package com.spiedopos.analytics.domain.model;

import java.time.Instant;
import java.util.UUID;

public record SalesEventRecord(
        UUID id,
        UUID orderId,
        String eventType,
        String payloadJson,
        Instant occurredAt,
        Instant createdAt
) {
    public static SalesEventRecord create(UUID orderId, String eventType, String payloadJson, Instant occurredAt) {
        return new SalesEventRecord(
                UUID.randomUUID(),
                orderId,
                eventType,
                payloadJson,
                occurredAt != null ? occurredAt : Instant.now(),
                Instant.now()
        );
    }
}
