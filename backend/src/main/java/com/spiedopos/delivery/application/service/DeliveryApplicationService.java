package com.spiedopos.delivery.application.service;

import com.spiedopos.delivery.application.port.input.ProcessDeliveryWebhookUseCase;
import com.spiedopos.delivery.domain.model.DeliveryOrderPayload;
import com.spiedopos.sales.application.dto.CreateOrderCommand;
import com.spiedopos.sales.application.dto.CreateOrderItemCommand;
import com.spiedopos.sales.application.port.input.CreateOrderUseCase;
import com.spiedopos.sales.domain.model.OrderChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class DeliveryApplicationService implements ProcessDeliveryWebhookUseCase {

    private static final Logger log = LoggerFactory.getLogger(DeliveryApplicationService.class);

    private final CreateOrderUseCase createOrderUseCase;

    public DeliveryApplicationService(CreateOrderUseCase createOrderUseCase) {
        this.createOrderUseCase = createOrderUseCase;
    }

    @Override
    public void processIncomingOrder(DeliveryOrderPayload payload) {
        log.info("Processing webhook order {} from partner: {}", payload.externalOrderId(), payload.partner());

        List<CreateOrderItemCommand> items = payload.items().stream()
                .map(i -> new CreateOrderItemCommand(
                        UUID.randomUUID(), // mapped or fallback product ID
                        i.name(),
                        i.unitPrice(),
                        i.quantity(),
                        i.notes()
                ))
                .toList();

        CreateOrderCommand command = new CreateOrderCommand(
                OrderChannel.PEDIDOSYA,
                payload.customerName(),
                payload.customerPhone(),
                "0",
                "Delivery Address: " + payload.deliveryAddress() + " | Ref: " + payload.externalOrderId() + " | Notes: " + payload.specialInstructions(),
                BigDecimal.ZERO,
                items
        );

        createOrderUseCase.execute(command);
        log.info("Delivery order {} successfully ingested into SpiedoPOS", payload.externalOrderId());
    }
}
