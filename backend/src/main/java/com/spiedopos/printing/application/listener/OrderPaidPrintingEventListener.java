package com.spiedopos.printing.application.listener;

import com.spiedopos.printing.application.port.input.PrintReceiptUseCase;
import com.spiedopos.printing.domain.model.OrderReceipt;
import com.spiedopos.printing.domain.model.ReceiptItem;
import com.spiedopos.sales.domain.event.OrderPaidEvent;
import com.spiedopos.sales.domain.model.Order;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OrderPaidPrintingEventListener {

    private static final Logger log = LoggerFactory.getLogger(OrderPaidPrintingEventListener.class);

    private final PrintReceiptUseCase printReceiptUseCase;

    public OrderPaidPrintingEventListener(PrintReceiptUseCase printReceiptUseCase) {
        this.printReceiptUseCase = printReceiptUseCase;
    }

    @Async
    @EventListener
    public void handleOrderPaid(OrderPaidEvent event) {
        Order order = event.order();
        log.info("Received OrderPaidEvent for order {}. Initiating automatic receipt print...", order.getOrderNumber());

        try {
            List<ReceiptItem> receiptItems = order.getItems().stream()
                    .map(item -> new ReceiptItem(
                            item.getProductName(),
                            item.getQuantity(),
                            item.getUnitPrice().getAmount(),
                            item.getSubtotal().getAmount(),
                            item.getNotes()
                    ))
                    .toList();

            OrderReceipt receipt = OrderReceipt.create(
                    order.getOrderNumber(),
                    order.getChannel().name(),
                    order.getCustomerInfo().name(),
                    order.getCustomerInfo().taxId(),
                    receiptItems,
                    order.getSubtotal().getAmount(),
                    order.getDiscount().getAmount(),
                    order.getTotal().getAmount()
            );

            printReceiptUseCase.execute(receipt);
            log.info("Successfully dispatched print job for paid order {}", order.getOrderNumber());
        } catch (Exception ex) {
            log.error("Failed to automatically print receipt for order {}: {}", order.getOrderNumber(), ex.getMessage());
            // In a POS system, printing failures are non-blocking to financial transactions,
            // but can be re-triggered manually from cashier UI.
        }
    }
}
