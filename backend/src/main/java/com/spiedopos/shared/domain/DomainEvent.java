package com.spiedopos.shared.domain;

import java.time.Instant;

/**
 * Marker interface for all domain events across bounded contexts.
 */
public interface DomainEvent {
    Instant occurredAt();
}
