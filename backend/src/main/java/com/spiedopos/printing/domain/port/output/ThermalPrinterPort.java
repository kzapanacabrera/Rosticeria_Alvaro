package com.spiedopos.printing.domain.port.output;

import com.spiedopos.printing.domain.model.OrderReceipt;

/**
 * Output port for thermal printer hardware commands and receipt printing.
 */
public interface ThermalPrinterPort {

    void printReceipt(OrderReceipt receipt);

    void openCashDrawer();

    void cutPaper();

    boolean testConnection();
}
