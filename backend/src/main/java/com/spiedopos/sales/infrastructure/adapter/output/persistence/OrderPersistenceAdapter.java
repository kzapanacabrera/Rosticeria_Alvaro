package com.spiedopos.sales.infrastructure.adapter.output.persistence;

import com.spiedopos.sales.domain.model.Order;
import com.spiedopos.sales.domain.model.OrderStatus;
import com.spiedopos.sales.domain.port.output.OrderRepositoryPort;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Component
public class OrderPersistenceAdapter implements OrderRepositoryPort {

    private final SpringDataOrderRepository repository;
    private final OrderMapper mapper;

    public OrderPersistenceAdapter(SpringDataOrderRepository repository, OrderMapper mapper) {
        this.repository = repository;
        this.mapper = mapper;
    }

    @Override
    public Order save(Order order) {
        OrderJpaEntity entity = mapper.toJpaEntity(order);
        OrderJpaEntity savedEntity = repository.save(entity);
        return mapper.toDomain(savedEntity);
    }

    @Override
    public Optional<Order> findById(UUID id) {
        return repository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Optional<Order> findByOrderNumber(String orderNumber) {
        return repository.findByOrderNumber(orderNumber).map(mapper::toDomain);
    }

    @Override
    public List<Order> findByStatus(OrderStatus status) {
        return repository.findByStatusOrderByCreatedAtDesc(status).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public List<Order> findAllRecent(int limit) {
        return repository.findTop50ByOrderByCreatedAtDesc().stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public long countTodayOrders() {
        return repository.countOrdersSince(
                LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant()
        );
    }
}
