package com.spiedopos.analytics.infrastructure.dashboard;

import com.spiedopos.analytics.domain.dashboard.DashboardData.*;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.ReportPeriod;
import java.math.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Lectura de hechos V3, sin volver a ejecutar efectos de ventas, producción o kardex. */
@Service
public class DashboardStore {
  private final NamedParameterJdbcTemplate sql;
  private final CurrentAccess access;

  public DashboardStore(JdbcTemplate jdbc, CurrentAccess access) {
    sql = new NamedParameterJdbcTemplate(jdbc);
    this.access = access;
  }

  private Map<String, Object> args(long branch, ReportPeriod period) {
    return Map.of(
        "branch",
        branch,
        "start",
        Timestamp.from(period.start()),
        "end",
        Timestamp.from(period.end()),
        "from",
        java.sql.Date.valueOf(period.from()),
        "to",
        java.sql.Date.valueOf(period.to()));
  }

  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Dashboard read(CurrentAccess.Scope s, ReportPeriod p) {
    access.require(s.userId(), s.branchId(), "VER_MARGENES_UTILIDAD");
    access.require(s.userId(), s.branchId(), "VER_COSTOS_REALES");
    var a = args(s.branchId(), p);
    var previous = p.previous();
    return new Dashboard(
        p.from().toString(),
        p.to().toString(),
        previous.from().toString(),
        previous.to().toString(),
        Instant.now(),
        totals(a),
        totals(args(s.branchId(), previous)),
        days(a),
        products(a, false),
        products(a, true),
        payments(a),
        expenseGroups(a),
        operations(a),
        lowStock(a),
        closes(a),
        moneyFlow(a),
        moneyFlow(args(s.branchId(), previous)),
        moneyDays(a));
  }

  private MoneyFlow moneyFlow(Map<String, Object> a) {
    var values = new HashMap<String, BigDecimal>();
    sql.query(
        "SELECT clase,sum(importe) importe FROM v_flujo_dinero WHERE sucursal_id=:branch AND fecha>=:start AND fecha<:end GROUP BY clase",
        a,
        (org.springframework.jdbc.core.RowCallbackHandler)
            r -> values.put(r.getString(1), money(r.getBigDecimal(2))));
    var zero = BigDecimal.ZERO.setScale(2);
    var sales = values.getOrDefault("VENTAS", zero);
    var purchases = values.getOrDefault("COMPRAS", zero);
    var expenses = values.getOrDefault("GASTOS", zero);
    var advances = values.getOrDefault("ADELANTOS", zero);
    var withdrawals = values.getOrDefault("RETIROS", zero);
    var extra = values.getOrDefault("APORTES", zero);
    return new MoneyFlow(
        sales,
        purchases,
        expenses,
        advances,
        withdrawals,
        extra,
        money(
            sales
                .subtract(purchases)
                .subtract(expenses)
                .subtract(advances)
                .subtract(withdrawals)
                .add(extra)));
  }

  private List<Day> moneyDays(Map<String, Object> a) {
    return sql.query(
        "SELECT d.day::date,coalesce(sum(f.importe) FILTER(WHERE f.clase='VENTAS'),0),coalesce(sum(f.importe) FILTER(WHERE f.clase='COMPRAS'),0),coalesce(sum(f.importe) FILTER(WHERE f.clase IN ('GASTOS','ADELANTOS','RETIROS')),0)-coalesce(sum(f.importe) FILTER(WHERE f.clase='APORTES'),0) FROM generate_series(CAST(:from AS date),CAST(:to AS date),interval '1 day') d(day) LEFT JOIN v_flujo_dinero f ON f.sucursal_id=:branch AND f.fecha>=:start AND f.fecha<:end AND (f.fecha AT TIME ZONE 'America/La_Paz')::date=d.day::date GROUP BY d.day ORDER BY d.day",
        a,
        (r, n) ->
            new Day(
                r.getDate(1).toString(),
                money(r.getBigDecimal(2)),
                money(r.getBigDecimal(3)),
                money(r.getBigDecimal(4))));
  }

  private static final String SALES =
      """
      FROM ordenes o JOIN v_rentabilidad_orden_admin v ON v.orden_id=o.id
      WHERE o.sucursal_id=:branch AND o.created_at>=:start AND o.created_at<:end
      AND o.estado_cuenta IN ('CERRADA','CANCELADA')
      AND EXISTS(SELECT 1 FROM orden_pagos p WHERE p.orden_id=o.id)
      """;

  private Totals totals(Map<String, Object> a) {
    return sql.query(
            """
        WITH sales AS (SELECT count(*) orders, coalesce(sum(v.total_cliente),0) sales,
          coalesce(sum(v.comision_para_margen),0) commissions,
          count(*) FILTER(WHERE v.costo_pendiente) pending,
          count(*) FILTER(WHERE v.comision_estimada AND o.porcentaje_comision_aplicado>0) estimated
        """
                + SALES
                + """
        ), purchases AS (SELECT count(*) count,coalesce(sum(d.total),0) amount
          FROM compras c JOIN LATERAL(SELECT sum(total_linea) total FROM compra_detalles WHERE compra_id=c.id) d ON true
          WHERE c.sucursal_id=:branch AND c.estado='RECIBIDA' AND c.fecha_recepcion>=:start AND c.fecha_recepcion<:end)
        SELECT s.*,p.count,p.amount+(SELECT coalesce(sum(variacion_documento),0) FROM correcciones_compra WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end) amount,
          (SELECT coalesce(sum(monto),0) FROM devoluciones_pago WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end) refunds,
          (SELECT coalesce(sum(monto_pagado),0) FROM orden_pagos WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end) collected,
          (SELECT coalesce(sum(total_efectivo),0) FROM v_consumos_costeados WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end) cost,
          ((SELECT coalesce(sum(monto),0) FROM gastos_operativos WHERE sucursal_id=:branch AND fecha_devengo BETWEEN :from AND :to)
           -(SELECT coalesce(sum(g.monto),0) FROM reversiones_gasto r JOIN gastos_operativos g ON g.id=r.gasto_id WHERE r.sucursal_id=:branch AND r.created_at>=:start AND r.created_at<:end)) expenses,
          ((SELECT coalesce(sum(total_efectivo),0) FROM v_mermas_costeadas WHERE sucursal_id=:branch AND tratamiento_stock='DESCONTAR' AND created_at>=:start AND created_at<:end)
           +(SELECT coalesce(sum(total_efectivo),0) FROM v_movimientos_costeados WHERE sucursal_id=:branch AND tipo_movimiento='AJUSTE_NEGATIVO' AND created_at>=:start AND created_at<:end)
           +(SELECT coalesce(sum(total_efectivo),0) FROM v_perdidas_produccion_costeadas WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end)
           +(SELECT coalesce(sum(impacto_efectivo),0) FROM v_correcciones_compra_costeadas WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end)) losses,
          ((SELECT count(*) FROM v_mermas_costeadas WHERE sucursal_id=:branch AND tratamiento_stock='DESCONTAR' AND NOT conocido AND created_at>=:start AND created_at<:end)
           +(SELECT count(*) FROM v_movimientos_costeados WHERE sucursal_id=:branch AND tipo_movimiento='AJUSTE_NEGATIVO' AND NOT conocido AND created_at>=:start AND created_at<:end)
           +(SELECT count(*) FROM v_perdidas_produccion_costeadas WHERE sucursal_id=:branch AND NOT conocido AND created_at>=:start AND created_at<:end)
           +(SELECT count(*) FROM v_correcciones_compra_costeadas WHERE sucursal_id=:branch AND NOT conocido AND created_at>=:start AND created_at<:end)) pending_losses
        FROM sales s CROSS JOIN purchases p
        """,
            a,
            (rs, n) -> {
              BigDecimal sales = rs.getBigDecimal("sales"),
                  refunds = rs.getBigDecimal("refunds"),
                  net = sales.subtract(refunds),
                  cost = rs.getBigDecimal("cost"),
                  commissions = rs.getBigDecimal("commissions"),
                  expenses = rs.getBigDecimal("expenses"),
                  losses = rs.getBigDecimal("losses");
              long count = rs.getLong("orders"),
                  pending = rs.getLong("pending") + rs.getLong("pending_losses");
              BigDecimal gross = pending > 0 ? null : net.subtract(cost).subtract(commissions);
              return new Totals(
                  count,
                  money(sales),
                  money(refunds),
                  money(net),
                  money(rs.getBigDecimal("collected").subtract(refunds)),
                  money(cost),
                  money(commissions),
                  money(rs.getBigDecimal("amount")),
                  rs.getLong("count"),
                  money(expenses),
                  money(losses),
                  pending,
                  rs.getLong("estimated"),
                  money(gross),
                  gross == null ? null : money(gross.subtract(expenses).subtract(losses)),
                  count == 0
                      ? BigDecimal.ZERO.setScale(2)
                      : sales.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP));
            })
        .getFirst();
  }

  private List<Day> days(Map<String, Object> a) {
    return sql.query(
        """
        WITH sales AS (SELECT (o.created_at AT TIME ZONE 'America/La_Paz')::date AS report_day,sum(v.total_cliente) total
        """
            + SALES
            + """
        GROUP BY 1), refunds AS (SELECT (created_at AT TIME ZONE 'America/La_Paz')::date AS report_day,sum(monto) total
          FROM devoluciones_pago WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end GROUP BY 1),
        purchase_facts AS (SELECT (c.fecha_recepcion AT TIME ZONE 'America/La_Paz')::date AS report_day,sum(d.total_linea) total
          FROM compras c JOIN compra_detalles d ON d.compra_id=c.id WHERE c.sucursal_id=:branch AND c.estado='RECIBIDA'
          AND c.fecha_recepcion>=:start AND c.fecha_recepcion<:end GROUP BY 1
          UNION ALL SELECT (created_at AT TIME ZONE 'America/La_Paz')::date,variacion_documento FROM correcciones_compra WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end),
        purchases AS (SELECT report_day,sum(total) total FROM purchase_facts GROUP BY 1),
        expense_facts AS (SELECT fecha_devengo AS report_day,monto FROM gastos_operativos WHERE sucursal_id=:branch AND fecha_devengo BETWEEN :from AND :to
          UNION ALL SELECT (r.created_at AT TIME ZONE 'America/La_Paz')::date,-g.monto FROM reversiones_gasto r JOIN gastos_operativos g ON g.id=r.gasto_id WHERE r.sucursal_id=:branch AND r.created_at>=:start AND r.created_at<:end),
        expenses AS (SELECT report_day,sum(monto) total FROM expense_facts GROUP BY 1)
        SELECT x.report_day::date,coalesce(s.total,0)-coalesce(r.total,0),coalesce(p.total,0),coalesce(e.total,0)
        FROM generate_series(CAST(:from AS date),CAST(:to AS date),interval '1 day') x(report_day)
        LEFT JOIN sales s ON s.report_day=x.report_day::date LEFT JOIN refunds r ON r.report_day=x.report_day::date
        LEFT JOIN purchases p ON p.report_day=x.report_day::date LEFT JOIN expenses e ON e.report_day=x.report_day::date ORDER BY 1
        """,
        a,
        (rs, n) ->
            new Day(
                rs.getDate(1).toString(),
                money(rs.getBigDecimal(2)),
                money(rs.getBigDecimal(3)),
                money(rs.getBigDecimal(4))));
  }

  private List<Product> products(Map<String, Object> a, boolean byContribution) {
    return sql.query(
        """
        WITH lines AS (SELECT d.producto_id id,d.producto_nombre_aplicado name,d.cantidad quantity,
          CASE WHEN v.subtotal-v.descuentos_lineas=0 THEN 0
          ELSE d.total_linea*v.venta_productos/(v.subtotal-v.descuentos_lineas) END sales,
          c.cost,c.count,c.known,d.id line_id
          FROM ordenes o JOIN v_totales_orden v ON v.orden_id=o.id JOIN orden_detalles d ON d.orden_id=o.id
          LEFT JOIN LATERAL(SELECT sum(total_efectivo) cost,count(*) count,bool_and(conocido) known FROM v_consumos_costeados WHERE orden_detalle_id=d.id) c ON true
          WHERE o.sucursal_id=:branch AND o.created_at>=:start AND o.created_at<:end
          AND o.estado_cuenta='CERRADA' AND EXISTS(SELECT 1 FROM orden_pagos p WHERE p.orden_id=o.id)),
        products AS (SELECT id,sum(quantity) quantity,sum(sales) sales,sum(coalesce(cost,0)) cost,
          CASE WHEN bool_and(count>0 AND known) THEN sum(sales)-sum(cost) ELSE NULL END contribution
          FROM lines GROUP BY id),
        names AS (SELECT DISTINCT ON(id) id,name FROM lines ORDER BY id,line_id DESC)
        SELECT p.*,n.name FROM products p JOIN names n USING(id) ORDER BY
        """
            + (byContribution ? "contribution DESC NULLS LAST" : "quantity DESC")
            + ",sales DESC,id,name LIMIT 10",
        a,
        (rs, n) ->
            new Product(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getBigDecimal("quantity"),
                money(rs.getBigDecimal("sales")),
                money(rs.getBigDecimal("cost")),
                money(rs.getBigDecimal("contribution"))));
  }

  private List<Payment> payments(Map<String, Object> a) {
    return sql.query(
        """
        WITH entries AS (SELECT tipo_agrupacion method,monto_pagado amount,0::numeric refunded FROM orden_pagos
          WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end
          UNION ALL SELECT tipo_agrupacion,0,monto FROM devoluciones_pago
          WHERE sucursal_id=:branch AND created_at>=:start AND created_at<:end)
        SELECT method,sum(amount),sum(refunded),sum(amount-refunded) FROM entries GROUP BY method ORDER BY method
        """,
        a,
        (rs, n) ->
            new Payment(
                rs.getString(1),
                money(rs.getBigDecimal(2)),
                money(rs.getBigDecimal(3)),
                money(rs.getBigDecimal(4))));
  }

  private List<ExpenseGroup> expenseGroups(Map<String, Object> a) {
    return sql.query(
        """
        WITH facts AS (SELECT categoria_id,monto FROM gastos_operativos WHERE sucursal_id=:branch AND fecha_devengo BETWEEN :from AND :to
          UNION ALL SELECT g.categoria_id,-g.monto FROM reversiones_gasto r JOIN gastos_operativos g ON g.id=r.gasto_id WHERE r.sucursal_id=:branch AND r.created_at>=:start AND r.created_at<:end)
        SELECT c.nombre,sum(f.monto) total FROM facts f JOIN categorias_gasto c ON c.id=f.categoria_id GROUP BY c.id,c.nombre ORDER BY total DESC,c.id
        """,
        a,
        (rs, n) -> new ExpenseGroup(rs.getString(1), money(rs.getBigDecimal(2))));
  }

  private Operations operations(Map<String, Object> a) {
    return sql.query(
            """
        SELECT
          (SELECT count(*) FROM ordenes WHERE sucursal_id=:branch AND estado_comanda IN ('PENDIENTE','EN_PREPARACION','LISTO_PARA_ENTREGA')),
          (SELECT count(*) FROM inventario_sucursal inv JOIN insumos i ON i.id=inv.insumo_id WHERE inv.sucursal_id=:branch AND i.activo AND i.control_stock='AUTOMATICO' AND inv.stock_actual<=inv.stock_minimo_alerta),
          (SELECT CASE WHEN bool_or(stock_actual>0 AND NOT coalesce(costo_confirmado,costo_unitario_promedio>0)) THEN NULL ELSE coalesce(sum(stock_actual*costo_unitario_promedio),0) END FROM inventario_sucursal WHERE sucursal_id=:branch)
        """,
            a,
            (rs, n) -> new Operations(rs.getLong(1), rs.getLong(2), money(rs.getBigDecimal(3))))
        .getFirst();
  }

  private List<Stock> lowStock(Map<String, Object> a) {
    return sql.query(
        """
        SELECT i.id,i.nombre,u.simbolo,inv.stock_actual,inv.stock_minimo_alerta FROM inventario_sucursal inv
        JOIN insumos i ON i.id=inv.insumo_id JOIN unidades_medida u ON u.id=i.unidad_medida_id
        WHERE inv.sucursal_id=:branch AND i.activo AND i.control_stock='AUTOMATICO' AND inv.stock_actual<=inv.stock_minimo_alerta
        ORDER BY inv.stock_actual-inv.stock_minimo_alerta,i.nombre,i.id LIMIT 10
        """,
        a,
        (rs, n) ->
            new Stock(
                rs.getLong(1),
                rs.getString(2),
                rs.getString(3),
                rs.getBigDecimal(4),
                rs.getBigDecimal(5)));
  }

  private List<CashClose> closes(Map<String, Object> a) {
    return sql.query(
        """
        WITH closed AS (SELECT id,fecha_cierre FROM turnos_caja WHERE sucursal_id=:branch
          AND estado IN ('CERRADO','AUDITADO') AND fecha_cierre>=:start AND fecha_cierre<:end
          ORDER BY fecha_cierre DESC,id DESC LIMIT 10)
        SELECT t.id,t.fecha_cierre,a.tipo_agrupacion,a.monto_declarado,a.monto_esperado,a.diferencia
        FROM closed t JOIN arqueos_medios_pago a ON a.turno_caja_id=t.id ORDER BY t.fecha_cierre DESC,t.id DESC,a.tipo_agrupacion
        """,
        a,
        (rs, n) ->
            new CashClose(
                rs.getLong(1),
                rs.getTimestamp(2).toInstant(),
                rs.getString(3),
                money(rs.getBigDecimal(4)),
                money(rs.getBigDecimal(5)),
                money(rs.getBigDecimal(6))));
  }

  private static BigDecimal money(BigDecimal value) {
    return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
  }
}
