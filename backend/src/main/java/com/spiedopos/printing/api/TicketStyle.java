package com.spiedopos.printing.api;

/** Presentación congelada en cada venta; sin HTML ni destinos externos. */
public record TicketStyle(
    String title,
    String welcome,
    String footer,
    String extra,
    String paper,
    boolean showLogo,
    boolean showAddress,
    boolean showPhone,
    boolean longDate,
    String phone,
    String logo) {
  public static TicketStyle defaults() {
    return new TicketStyle(
        "Ticket de venta",
        "",
        "Gracias por tu compra\nConserva tu ticket",
        "",
        "80",
        true,
        true,
        true,
        false,
        null,
        "ALVARO_V1");
  }
}
