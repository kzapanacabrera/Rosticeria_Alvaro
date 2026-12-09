package com.spiedopos.sales.infrastructure.adapter.input.rest;

import com.spiedopos.sales.application.dto.CreateOrderCommand;
import com.spiedopos.sales.application.dto.OrderResponseDto;
import com.spiedopos.sales.application.dto.UpdateOrderStatusCommand;
import com.spiedopos.sales.application.port.input.CreateOrderUseCase;
import com.spiedopos.sales.application.port.input.GetOrderUseCase;
import com.spiedopos.sales.application.port.input.PayOrderUseCase;
import com.spiedopos.sales.application.port.input.UpdateOrderStatusUseCase;
import com.spiedopos.sales.domain.model.OrderStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/orders")
@Tag(name = "Sales Orders", description = "Operaciones de comanda, ventas y estados de órdenes POS")
@CrossOrigin(origins = "*")
public class SalesRestController {

    private final CreateOrderUseCase createOrderUseCase;
    private final PayOrderUseCase payOrderUseCase;
    private final GetOrderUseCase getOrderUseCase;
    private final UpdateOrderStatusUseCase updateOrderStatusUseCase;

    public SalesRestController(
            CreateOrderUseCase createOrderUseCase,
            PayOrderUseCase payOrderUseCase,
            GetOrderUseCase getOrderUseCase,
            UpdateOrderStatusUseCase updateOrderStatusUseCase
    ) {
        this.createOrderUseCase = createOrderUseCase;
        this.payOrderUseCase = payOrderUseCase;
        this.getOrderUseCase = getOrderUseCase;
        this.updateOrderStatusUseCase = updateOrderStatusUseCase;
    }

    @PostMapping
    @Operation(summary = "Crear nueva orden / comanda", description = "Registra una comanda con sus productos y canal de venta")
    public ResponseEntity<OrderResponseDto> createOrder(@Valid @RequestBody CreateOrderCommand command) {
        OrderResponseDto response = createOrderUseCase.execute(command);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/{id}/pay")
    @Operation(summary = "Registrar cobro de orden", description = "Marca la orden como pagada y dispara eventos de impresión y kardex")
    public ResponseEntity<OrderResponseDto> payOrder(@PathVariable("id") UUID id) {
        OrderResponseDto response = payOrderUseCase.execute(id);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Actualizar estado de comanda", description = "Transiciona el estado (ej. de PENDING a IN_PREPARATION o READY)")
    public ResponseEntity<OrderResponseDto> updateStatus(
            @PathVariable("id") UUID id,
            @Valid @RequestBody UpdateOrderStatusCommand command
    ) {
        OrderResponseDto response = updateOrderStatusUseCase.execute(id, command);
        return ResponseEntity.ok(response);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Obtener orden por UUID")
    public ResponseEntity<OrderResponseDto> getById(@PathVariable("id") UUID id) {
        return ResponseEntity.ok(getOrderUseCase.getById(id));
    }

    @GetMapping("/number/{orderNumber}")
    @Operation(summary = "Obtener orden por número correlativo (ej. SP-260914-0001)")
    public ResponseEntity<OrderResponseDto> getByOrderNumber(@PathVariable("orderNumber") String orderNumber) {
        return ResponseEntity.ok(getOrderUseCase.getByOrderNumber(orderNumber));
    }

    @GetMapping
    @Operation(summary = "Listar órdenes filtradas por estado o recientes")
    public ResponseEntity<List<OrderResponseDto>> getOrders(
            @RequestParam(name = "status", required = false) OrderStatus status,
            @RequestParam(name = "limit", defaultValue = "50") int limit
    ) {
        if (status != null) {
            return ResponseEntity.ok(getOrderUseCase.getByStatus(status));
        }
        return ResponseEntity.ok(getOrderUseCase.getRecentOrders(limit));
    }
}
