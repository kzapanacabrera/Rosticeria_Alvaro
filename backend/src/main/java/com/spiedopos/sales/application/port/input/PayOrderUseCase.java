package com.spiedopos.sales.application.port.input;

import com.spiedopos.sales.application.dto.OrderResponseDto;

import java.util.UUID;

public interface PayOrderUseCase {
    OrderResponseDto execute(UUID orderId);
}
