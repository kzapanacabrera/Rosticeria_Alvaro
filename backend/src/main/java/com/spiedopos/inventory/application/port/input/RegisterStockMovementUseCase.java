package com.spiedopos.inventory.application.port.input;

import com.spiedopos.inventory.application.dto.RegisterMovementCommand;

public interface RegisterStockMovementUseCase {
    void execute(RegisterMovementCommand command);
}
