package com.spiedopos.printing.application.service;

import com.spiedopos.printing.application.port.input.OpenCashDrawerUseCase;
import com.spiedopos.printing.application.port.input.PrintReceiptUseCase;
import com.spiedopos.printing.domain.model.OrderReceipt;
import com.spiedopos.printing.domain.port.output.ThermalPrinterPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PrintApplicationService implements PrintReceiptUseCase, OpenCashDrawerUseCase {

    private static final Logger log = LoggerFactory.getLogger(PrintApplicationService.class);

    private final ThermalPrinterPort printerPort;

    public PrintApplicationService(ThermalPrinterPort printerPort) {
        this.printerPort = printerPort;
    }

    @Override
    public void execute(OrderReceipt receipt) {
        log.info("Executing print job for order: {}", receipt.orderNumber());
        printerPort.printReceipt(receipt);
        printerPort.openCashDrawer();
        printerPort.cutPaper();
    }

    @Override
    public void execute() {
        log.info("Sending manual drawer kick pulse");
        printerPort.openCashDrawer();
    }

    public boolean testConnection() {
        return printerPort.testConnection();
    }
}
