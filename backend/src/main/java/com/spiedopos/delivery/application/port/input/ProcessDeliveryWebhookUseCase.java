package com.spiedopos.delivery.application.port.input;

import com.spiedopos.delivery.domain.model.DeliveryOrderPayload;

public interface ProcessDeliveryWebhookUseCase {
    void processIncomingOrder(DeliveryOrderPayload payload);
}
