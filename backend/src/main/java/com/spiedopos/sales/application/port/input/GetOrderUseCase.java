package com.spiedopos.sales.application.port.input;

import com.spiedopos.sales.application.dto.OrderResponseDto;
import com.spiedopos.sales.domain.model.OrderStatus;

import java.util.List;
import java.util.UUID;

public interface GetOrderUseCase {
    OrderResponseDto getById(UUID orderId);
    OrderResponseDto getByOrderNumber(String orderNumber);
    List<OrderResponseDto> getByStatus(OrderStatus status);
    List<OrderResponseDto> getRecentOrders(int limit);
}
