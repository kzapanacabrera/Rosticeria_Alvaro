package com.spiedopos.sales.application.port.input;

import com.spiedopos.sales.application.dto.CreateOrderCommand;
import com.spiedopos.sales.application.dto.OrderResponseDto;

public interface CreateOrderUseCase {
    OrderResponseDto execute(CreateOrderCommand command);
}
