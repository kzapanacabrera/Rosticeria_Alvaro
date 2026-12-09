package com.spiedopos.sales.application.port.input;

import com.spiedopos.sales.application.dto.OrderResponseDto;
import com.spiedopos.sales.application.dto.UpdateOrderStatusCommand;

import java.util.UUID;

public interface UpdateOrderStatusUseCase {
    OrderResponseDto execute(UUID orderId, UpdateOrderStatusCommand command);
}
