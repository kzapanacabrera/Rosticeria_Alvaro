package com.spiedopos.sales.domain.port.output;

import com.spiedopos.sales.domain.model.Order;
import com.spiedopos.sales.domain.model.OrderStatus;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Output port for Order persistence. Implemented by infrastructure adapters.
 */
public interface OrderRepositoryPort {

    Order save(Order order);

    Optional<Order> findById(UUID id);

    Optional<Order> findByOrderNumber(String orderNumber);

    List<Order> findByStatus(OrderStatus status);

    List<Order> findAllRecent(int limit);

    long countTodayOrders();
}
