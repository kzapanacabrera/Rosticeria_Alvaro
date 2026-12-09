package com.spiedopos.printing.domain.model;

public record ReceiptHeader(
        String businessName,
        String businessSubtitle,
        String taxId,
        String address,
        String phone
) {
    public static ReceiptHeader defaultBettyHeader() {
        return new ReceiptHeader(
                "ROSTICERIA BETTY",
                "El auténtico sabor del pollo al spiedo",
                "NIT: 1029384021",
                "Av. Principal #450",
                "Tel: 77123456"
        );
    }
}
