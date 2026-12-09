package com.spiedopos.sales.infrastructure.adapter.output.persistence;

import com.spiedopos.sales.domain.model.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface SpringDataOrderRepository extends JpaRepository<OrderJpaEntity, UUID> {

    Optional<OrderJpaEntity> findByOrderNumber(String orderNumber);

    List<OrderJpaEntity> findByStatusOrderByCreatedAtDesc(OrderStatus status);

    List<OrderJpaEntity> findTop50ByOrderByCreatedAtDesc();

    @Query("SELECT COUNT(o) FROM OrderJpaEntity o WHERE o.createdAt >= :startOfDay")
    long countOrdersSince(@Param("startOfDay") Instant startOfDay);
}
