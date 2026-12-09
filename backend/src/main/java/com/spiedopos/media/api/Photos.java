package com.spiedopos.media.api;

public interface Photos {
  /** Se ejecuta dentro de la transaccion que actualiza el producto o insumo. */
  String save(byte[] upload);

  void discardUnused(String reference);
}
