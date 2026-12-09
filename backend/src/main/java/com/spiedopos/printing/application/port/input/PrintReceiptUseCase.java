package com.spiedopos.printing.application.port.input;

import com.spiedopos.printing.domain.model.OrderReceipt;

public interface PrintReceiptUseCase {
    void execute(OrderReceipt receipt);
}
