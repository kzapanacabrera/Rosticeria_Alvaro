package com.spiedopos.inventory.api;

public interface CounterConsumption {
  /** V3 calcula cantidades/costos y descuenta una sola vez. */
  void consume(long detailId, long actorId);
}
