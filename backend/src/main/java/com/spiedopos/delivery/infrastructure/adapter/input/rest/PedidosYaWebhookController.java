package com.spiedopos.delivery.infrastructure.adapter.input.rest;

import com.spiedopos.delivery.application.port.input.ProcessDeliveryWebhookUseCase;
import com.spiedopos.delivery.domain.model.DeliveryOrderPayload;
import com.spiedopos.delivery.domain.model.DeliveryPartner;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/integrations/delivery/pedidosya")
@Tag(name = "Delivery Webhooks", description = "Adaptadores de entrada para webhooks de pedidos externos")
public class PedidosYaWebhookController {

    private static final Logger log = LoggerFactory.getLogger(PedidosYaWebhookController.class);
    private final ProcessDeliveryWebhookUseCase processWebhookUseCase;

    public PedidosYaWebhookController(ProcessDeliveryWebhookUseCase processWebhookUseCase) {
        this.processWebhookUseCase = processWebhookUseCase;
    }

    @PostMapping("/webhook")
    @Operation(summary = "Webhook receptor de pedidos de PedidosYa", description = "Recibe notificaciones push de nuevos pedidos de delivery")
    public ResponseEntity<Map<String, String>> receiveWebhook(
            @RequestHeader(value = "X-Delivery-Signature", required = false) String signature,
            @RequestBody DeliveryOrderPayload payload
    ) {
        log.info("Received incoming webhook from PedidosYa. Order ID: {}", payload.externalOrderId());
        // Verify signature if configured
        processWebhookUseCase.processIncomingOrder(payload);

        return ResponseEntity.ok(Map.of(
                "status", "RECEIVED",
                "orderId", payload.externalOrderId()
        ));
    }
}
