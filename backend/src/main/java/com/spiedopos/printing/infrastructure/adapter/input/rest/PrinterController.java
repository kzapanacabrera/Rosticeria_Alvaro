package com.spiedopos.printing.infrastructure.adapter.input.rest;

import com.spiedopos.printing.application.port.input.OpenCashDrawerUseCase;
import com.spiedopos.printing.application.port.input.PrintReceiptUseCase;
import com.spiedopos.printing.application.service.PrintApplicationService;
import com.spiedopos.printing.domain.model.OrderReceipt;
import com.spiedopos.printing.domain.model.ReceiptItem;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/hardware/printer")
@Tag(name = "Hardware Printing", description = "Operaciones directas con impresoras térmicas ESC/POS y gaveta de dinero")
@CrossOrigin(origins = "*")
public class PrinterController {

    private final PrintReceiptUseCase printReceiptUseCase;
    private final OpenCashDrawerUseCase openCashDrawerUseCase;
    private final PrintApplicationService printService;

    public PrinterController(
            PrintReceiptUseCase printReceiptUseCase,
            OpenCashDrawerUseCase openCashDrawerUseCase,
            PrintApplicationService printService
    ) {
        this.printReceiptUseCase = printReceiptUseCase;
        this.openCashDrawerUseCase = openCashDrawerUseCase;
        this.printService = printService;
    }

    @PostMapping("/drawer/open")
    @Operation(summary = "Abrir gaveta de dinero", description = "Envía pulso eléctrico ESC/POS al conector RJ11/12 de la impresora")
    public ResponseEntity<Map<String, String>> openDrawer() {
        openCashDrawerUseCase.execute();
        return ResponseEntity.ok(Map.of("status", "SUCCESS", "message", "Drawer pulse command sent"));
    }

    @PostMapping("/test-receipt")
    @Operation(summary = "Imprimir ticket de prueba", description = "Envía un ticket de calibración con corte de papel automático")
    public ResponseEntity<Map<String, String>> printTest() {
        OrderReceipt testReceipt = OrderReceipt.create(
                "TEST-0001",
                "DINE_IN",
                "Prueba de Impresión",
                "1234567",
                List.of(
                        new ReceiptItem("1/2 Pollo al Spiedo + Papas", 1, BigDecimal.valueOf(45.00), BigDecimal.valueOf(45.00), "Papas crocantes"),
                        new ReceiptItem("Porción Arroz con Queso", 1, BigDecimal.valueOf(15.00), BigDecimal.valueOf(15.00), null),
                        new ReceiptItem("Refresco Mocochinchi Jarra", 1, BigDecimal.valueOf(12.00), BigDecimal.valueOf(12.00), null)
                ),
                BigDecimal.valueOf(72.00),
                BigDecimal.ZERO,
                BigDecimal.valueOf(72.00)
        );

        printReceiptUseCase.execute(testReceipt);
        return ResponseEntity.ok(Map.of("status", "SUCCESS", "message", "Test receipt transmitted to printer"));
    }

    @GetMapping("/status")
    @Operation(summary = "Verificar estado de conexión con impresora térmica")
    public ResponseEntity<Map<String, Object>> checkStatus() {
        boolean reachable = printService.testConnection();
        return ResponseEntity.ok(Map.of(
                "reachable", reachable,
                "protocol", "ESC/POS over TCP Socket"
        ));
    }
}
