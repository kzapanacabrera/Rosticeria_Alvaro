package com.spiedopos.printing.api;

import java.util.UUID;

public interface CounterTickets {
  TicketStyle style(long branchId);

  long queue(long orderId, long branchId, long actorId, String receiptJson);

  String request(long originalJobId, long branchId, long actorId, UUID requestId);
}
