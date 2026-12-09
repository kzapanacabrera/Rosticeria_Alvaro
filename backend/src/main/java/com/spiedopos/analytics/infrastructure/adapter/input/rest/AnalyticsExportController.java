package com.spiedopos.analytics.infrastructure.adapter.input.rest;

import com.spiedopos.analytics.domain.model.SalesEventRecord;
import com.spiedopos.analytics.domain.port.output.SalesEventStorePort;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/analytics/events")
@Tag(name = "Analytics & IA Dataset", description = "Event Store y dataset temporal para auditoría y entrenamiento de modelos")
public class AnalyticsExportController {

    private final SalesEventStorePort eventStorePort;

    public AnalyticsExportController(SalesEventStorePort eventStorePort) {
        this.eventStorePort = eventStorePort;
    }

    @GetMapping("/recent")
    @Operation(summary = "Obtener eventos recientes de ventas para analítica")
    public ResponseEntity<List<SalesEventRecord>> getRecentEvents(@RequestParam(name = "limit", defaultValue = "100") int limit) {
        return ResponseEntity.ok(eventStorePort.findRecent(limit));
    }

    @GetMapping("/order/{orderId}")
    @Operation(summary = "Obtener historial de eventos de una orden")
    public ResponseEntity<List<SalesEventRecord>> getOrderEvents(@PathVariable("orderId") UUID orderId) {
        return ResponseEntity.ok(eventStorePort.findByOrderId(orderId));
    }

    @GetMapping("/range")
    @Operation(summary = "Exportar dataset temporal entre dos fechas ISO-8601")
    public ResponseEntity<List<SalesEventRecord>> getEventsBetween(
            @RequestParam("from") String fromIso,
            @RequestParam("to") String toIso
    ) {
        Instant from = Instant.parse(fromIso);
        Instant to = Instant.parse(toIso);
        return ResponseEntity.ok(eventStorePort.findBetween(from, to));
    }
}
