package com.spiedopos.analytics.infrastructure.adapter.output.persistence;

import com.spiedopos.analytics.domain.model.SalesEventRecord;
import com.spiedopos.analytics.domain.port.output.SalesEventStorePort;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Component
public class SalesEventStoreAdapter implements SalesEventStorePort {

    private final SpringDataSalesEventRepository repository;

    public SalesEventStoreAdapter(SpringDataSalesEventRepository repository) {
        this.repository = repository;
    }

    @Override
    public void append(SalesEventRecord record) {
        SalesEventJpaEntity entity = new SalesEventJpaEntity(
                record.id(),
                record.orderId(),
                record.eventType(),
                record.payloadJson(),
                record.occurredAt(),
                record.createdAt()
        );
        repository.save(entity);
    }

    @Override
    public List<SalesEventRecord> findByOrderId(UUID orderId) {
        return repository.findByOrderIdOrderByOccurredAtAsc(orderId).stream()
                .map(this::toRecord)
                .toList();
    }

    @Override
    public List<SalesEventRecord> findBetween(Instant from, Instant to) {
        return repository.findByOccurredAtBetweenOrderByOccurredAtAsc(from, to).stream()
                .map(this::toRecord)
                .toList();
    }

    @Override
    public List<SalesEventRecord> findRecent(int limit) {
        return repository.findTop100ByOrderByOccurredAtDesc().stream()
                .limit(limit)
                .map(this::toRecord)
                .toList();
    }

    private SalesEventRecord toRecord(SalesEventJpaEntity entity) {
        return new SalesEventRecord(
                entity.getId(),
                entity.getOrderId(),
                entity.getEventType(),
                entity.getPayload(),
                entity.getOccurredAt(),
                entity.getCreatedAt()
        );
    }
}
