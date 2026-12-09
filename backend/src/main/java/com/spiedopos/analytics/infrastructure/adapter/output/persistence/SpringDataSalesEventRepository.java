package com.spiedopos.analytics.infrastructure.adapter.output.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Repository
public interface SpringDataSalesEventRepository extends JpaRepository<SalesEventJpaEntity, UUID> {

    List<SalesEventJpaEntity> findByOrderIdOrderByOccurredAtAsc(UUID orderId);

    List<SalesEventJpaEntity> findByOccurredAtBetweenOrderByOccurredAtAsc(Instant from, Instant to);

    List<SalesEventJpaEntity> findTop100ByOrderByOccurredAtDesc();
}
