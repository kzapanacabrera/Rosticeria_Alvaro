import { MoneyResults, moneyReport } from "./MoneyResults";
import { PdfButton } from "../../shared/ui/PdfButton";
import { reportPdf, pdfMoney } from "../../shared/pdf";
import { useCallback, useState } from "react";
import { Link, Navigate } from "react-router-dom";
import {
  ArrowRight,
  BarChart3,
  RefreshCw,
  ReceiptText,
  ShoppingBasket,
  Wallet,
  TrendingUp,
  Package,
  AlertTriangle,
} from "lucide-react";
import { AppHeader, useAuth } from "../identity";
import { useResource } from "../../shared/hooks/useResource";
import { Pending } from "../../shared/ui/Feedback";
import { PeriodPicker } from "../../shared/ui/PeriodPicker";
import { displayDate, presetPeriod } from "../../shared/periods";
import { amount, bolivianos } from "../../shared/exact";
import { dashboardApi } from "./api";
import { Dashboard, Product } from "./types";
import {
  barPercent,
  chartDays,
  difference,
  quantity,
  signedCents,
} from "./presentation";
import "./dashboard.css";
import { TreasurySummary } from "../payments/AdministrativePaymentsPage";

const methodName: Record<string, string> = {
  EFECTIVO: "Efectivo",
  QR: "QR",
  TARJETA: "Tarjeta",
  OTRO: "Otros",
};
function ProductList({
  products,
  profit = false,
}: {
  products: Product[];
  profit?: boolean;
}) {
  return products.length === 0 ? (
    <p className="muted">Todavía no hay productos vendidos en este período.</p>
  ) : (
    <ol className="dashboard-products">
      {products.map((p, i) => (
        <li key={`${p.id}|${p.name}`}>
          <span className="dashboard-rank">{i + 1}</span>
          <div>
            <strong>{p.name}</strong>
            <p className="muted">
              {quantity(p.quantity)} vendidos · {bolivianos(p.sales)} en ventas
            </p>
          </div>
          <strong>
            {profit
              ? p.contribution === null
                ? "Costo pendiente"
                : bolivianos(p.contribution)
              : quantity(p.quantity)}
          </strong>
        </li>
      ))}
    </ol>
  );
}
function Results({ data }: { data: Dashboard }) {
  if (data.moneyFlow) return <MoneyResults data={data} />;
  const t = data.totals,
    previous = data.previous,
    chart = chartDays(data.days),
    max = chart.reduce((m, d) => {
      const a = d.value < 0n ? -d.value : d.value;
      return a > m ? a : m;
    }, 0n);
  const metrics = [
    {
      label: "Ventas netas",
      value: t.netSales,
      old: previous.netSales,
      icon: ReceiptText,
      note: "Ventas menos devoluciones del período.",
    },
    {
      label: "Compras de insumos",
      value: t.purchases,
      old: previous.purchases,
      icon: ShoppingBasket,
      note: `${t.purchaseCount} ${t.purchaseCount === "1" ? "compra recibida" : "compras recibidas"}. Incluye devoluciones y correcciones en su fecha; no confirma su pago.`,
    },
    {
      label: "Gastos del negocio",
      value: t.expenses,
      old: previous.expenses,
      icon: Wallet,
      note: "Alquiler, servicios, sueldos y otros gastos registrados.",
    },
    {
      label: "Resultado estimado",
      value: t.result,
      old: previous.result,
      icon: TrendingUp,
      note: "Después de consumos, comisiones, gastos y pérdidas adicionales.",
    },
  ];
  return (
    <>
      <div className="dashboard-period-title">
        <h2>
          {displayDate(data.from)} al {displayDate(data.to)}
        </h2>
        <p className="muted">
          Comparado con {displayDate(data.previousFrom)} al{" "}
          {displayDate(data.previousTo)}
        </p>
        <p className="muted">
          Actualizado{" "}
          {new Intl.DateTimeFormat("es-BO", {
            timeZone: "America/La_Paz",
            dateStyle: "short",
            timeStyle: "short",
          }).format(new Date(data.generatedAt))}{" "}
          · Hora de Bolivia
        </p>
      </div>
      {t.pendingCosts !== "0" && (
        <p className="notice notice-error" role="status">
          <AlertTriangle aria-hidden="true" />
          Hay {t.pendingCosts} ventas o pérdidas con costos pendientes. La
          ganancia no se calcula hasta completarlos. Los costos mostrados
          mientras tanto son parciales.
        </p>
      )}
      {t.estimatedCommissions !== "0" && (
        <p className="notice">
          Hay {t.estimatedCommissions} ventas con comisión estimada pendiente de
          liquidación.
        </p>
      )}
      <section className="dashboard-metrics" aria-label="Resumen del período">
        {metrics.map((m) => (
          <article
            className={`dashboard-metric${m.label === "Resultado estimado" ? ` dashboard-result${m.value !== null && signedCents(m.value) < 0n ? " dashboard-result-negative" : ""}` : ""}`}
            key={m.label}
          >
            <div>
              <span>{m.label}</span>
              <m.icon aria-hidden="true" />
            </div>
            <strong>
              {m.value === null ? "Por completar" : bolivianos(m.value)}
            </strong>
            <p>{difference(m.value, m.old)}</p>
            <small>{m.note}</small>
          </article>
        ))}
      </section>
      <section className="dashboard-section dashboard-sales-section">
        <div className="dashboard-section-title">
          <div>
            <span className="eyebrow">RITMO DEL NEGOCIO</span>
            <h2>Cómo fueron las ventas</h2>
          </div>
          <span>
            {t.orders} ventas · Promedio {bolivianos(t.averageTicket)}
          </span>
        </div>
        {t.orders === "0" && signedCents(t.refunds) === 0n ? (
          <p className="dashboard-empty">
            No hay ventas registradas en estas fechas. Puedes elegir otro
            período.
          </p>
        ) : (
          <>
            <div
              className="dashboard-chart"
              role="region"
              tabIndex={0}
              aria-label="Evolución de ventas netas"
            >
              <div className="dashboard-chart-bars">
                {chart.map((d) => (
                  <div className="dashboard-chart-column" key={d.from}>
                    <span>{bolivianos(amount(d.value))}</span>
                    <div className="dashboard-chart-track">
                      <div
                        className={
                          d.value < 0n
                            ? "dashboard-bar negative"
                            : "dashboard-bar"
                        }
                        style={{ height: `${barPercent(d.value, max)}%` }}
                      />
                    </div>
                    <small>
                      {displayDate(d.from).slice(0, 5)}
                      {d.from !== d.to
                        ? ` – ${displayDate(d.to).slice(0, 5)}`
                        : ""}
                    </small>
                  </div>
                ))}
              </div>
            </div>
            <p className="muted dashboard-note">
              {data.days.length > 14
                ? "Las barras agrupan días consecutivos. "
                : ""}
              Las devoluciones se restan en la fecha en que se registran.
            </p>
          </>
        )}
        <div className="dashboard-inline-stats">
          <span>
            Vendido antes de devoluciones <strong>{bolivianos(t.sales)}</strong>
          </span>
          <span>
            Devuelto <strong>{bolivianos(t.refunds)}</strong>
          </span>
          <span>
            Cobros netos recibidos <strong>{bolivianos(t.collected)}</strong>
          </span>
        </div>
      </section>
      <div className="dashboard-two-columns">
        <section className="dashboard-section">
          <div className="dashboard-section-title">
            <h2>Lo que más se vendió</h2>
            <BarChart3 aria-hidden="true" />
          </div>
          <ProductList products={data.bestSellers} />
          <p className="muted dashboard-note">
            Hasta 10 productos, por cantidad. Precios históricos; antes de
            devoluciones.
          </p>
        </section>
        <section className="dashboard-section">
          <h2>Productos que más aportan</h2>
          <ProductList products={data.bestContributors} profit />
          <p className="muted dashboard-note">
            Venta del producto menos sus insumos consumidos. Aporte antes de
            devoluciones, comisiones y gastos generales; no es su ganancia neta.
          </p>
        </section>
      </div>
      <div className="dashboard-two-columns">
        <section className="dashboard-section">
          <h2>De las ventas al resultado</h2>
          <Link className="button button-outline" to="/inventario/costos">
            Completar costos pendientes
          </Link>
          <dl className="dashboard-breakdown">
            {[
              ["Ventas netas", t.netSales],
              ["− Insumos consumidos", t.supplyCost],
              ["− Comisiones de venta", t.commissions],
              ["Margen después de insumos y comisiones", t.grossProfit],
              ["− Gastos del negocio", t.expenses],
              ["− Pérdidas y correcciones de costos", t.losses],
              ["Resultado estimado", t.result],
            ].map(([label, value]) => (
              <div key={label}>
                <dt>{label}</dt>
                <dd>{value === null ? "Por completar" : bolivianos(value)}</dd>
              </div>
            ))}
          </dl>
          <p className="muted dashboard-note">
            Las compras abastecen el inventario. Su costo se descuenta al
            consumir el insumo; no se vuelve a restar la compra completa. El
            resultado depende de que todos los gastos y consumos estén
            registrados.
          </p>
          <Link className="button button-outline" to="/gastos">
            Registrar o revisar gastos <ArrowRight aria-hidden="true" />
          </Link>
        </section>
        <section className="dashboard-section">
          <h2>Cómo pagaron los clientes</h2>
          {data.payments.length === 0 ? (
            <p className="muted">No hubo cobros ni devoluciones.</p>
          ) : (
            <dl className="dashboard-breakdown">
              {data.payments.map((p) => (
                <div key={p.method}>
                  <dt>
                    {methodName[p.method] ?? p.method}
                    <small>
                      Cobrado {bolivianos(p.collected)} · Devuelto{" "}
                      {bolivianos(p.refunded)}
                    </small>
                  </dt>
                  <dd>{bolivianos(p.net)}</dd>
                </div>
              ))}
            </dl>
          )}
          <p className="muted dashboard-note">
            Se cuenta el importe aplicado al pago, sin sumar el efectivo
            recibido y el vuelto como otra venta.
          </p>
          <h3>En qué se gastó</h3>
          {data.expenseGroups.length === 0 ? (
            <p className="muted">
              No se registraron gastos en estas fechas. Completa los gastos para
              interpretar el resultado.
            </p>
          ) : (
            <dl className="dashboard-breakdown">
              {data.expenseGroups.map((g) => (
                <div key={g.category}>
                  <dt>{g.category}</dt>
                  <dd>{bolivianos(g.total)}</dd>
                </div>
              ))}
            </dl>
          )}
        </section>
      </div>
      <section className="dashboard-section">
        <div className="dashboard-section-title">
          <div>
            <span className="eyebrow">INVENTARIO</span>
            <h2>Lo que necesita tu atención</h2>
          </div>
          <Package aria-hidden="true" />
        </div>

        <div className="dashboard-operational">
          <div>
            <strong>
              {data.operations.stockValueNow === null
                ? "Costo pendiente"
                : bolivianos(data.operations.stockValueNow)}
            </strong>
            <span>Valor del inventario actual</span>
          </div>
        </div>
        <p className="muted dashboard-note">
          Estos indicadores muestran el estado actual, aunque consultes fechas
          pasadas. No representan el inventario de cierre de ese período.
        </p>
        <h3>Insumos por reponer ahora · {data.operations.lowStockCount}</h3>
        {data.lowStock.length === 0 ? (
          <p className="muted">
            No hay insumos registrados por debajo de su mínimo.
          </p>
        ) : (
          <ul className="dashboard-low-stock">
            {data.lowStock.map((i) => (
              <li key={i.id}>
                <strong>{i.name}</strong>
                <span>
                  {quantity(i.available)} {i.unit} disponibles · Mínimo{" "}
                  {quantity(i.minimum)} {i.unit}
                </span>
                <Link to={`/inventario/${i.id}/movimientos`}>
                  Ver movimientos
                </Link>
              </li>
            ))}
          </ul>
        )}
        <div className="dashboard-links">
          <Link className="button button-outline" to="/inventario">
            Inventario
          </Link>
          <Link className="button button-outline" to="/compras">
            Compras
          </Link>
        </div>
      </section>
      <section className="dashboard-section">
        <h2>Cómo quedaron las cajas cerradas</h2>
        <p className="muted">
          Últimos diez cierres del período. Las diferencias de efectivo y QR se
          revisan por separado.
        </p>
        {data.closedCash.length === 0 ? (
          <p>No hay cierres registrados en estas fechas.</p>
        ) : (
          <div
            className="dashboard-table-wrap"
            role="region"
            aria-label="Cierres de caja por medio"
            tabIndex={0}
          >
            <table>
              <thead>
                <tr>
                  <th>Cierre</th>
                  <th>Medio</th>
                  <th>Declarado</th>
                  <th>Esperado</th>
                  <th>Diferencia</th>
                </tr>
              </thead>
              <tbody>
                {data.closedCash.map((c) => (
                  <tr key={`${c.id}|${c.method}`}>
                    <td>
                      {new Intl.DateTimeFormat("es-BO", {
                        timeZone: "America/La_Paz",
                        dateStyle: "short",
                        timeStyle: "short",
                      }).format(new Date(c.closedAt))}
                    </td>
                    <td>{methodName[c.method] ?? c.method}</td>
                    <td>{bolivianos(c.declared)}</td>
                    <td>{bolivianos(c.expected)}</td>
                    <td>
                      {c.difference === "0.00"
                        ? "Cuadró"
                        : bolivianos(c.difference)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
      <details className="dashboard-section dashboard-method">
        <summary>Cómo leer este resumen</summary>
        <p>
          Los días se calculan en horario de Bolivia. Las ventas corresponden a
          órdenes cobradas creadas en el período; las devoluciones y los cobros
          usan su propia fecha. Los costos corresponden a insumos consumidos en
          estas fechas y los gastos a la fecha indicada al registrarlos, incluso
          si están pendientes de pago.
        </p>
        <p>
          Las compras recibidas no equivalen a dinero ya pagado. Los retiros del
          dueño y el dinero inicial de caja no son ganancias ni gastos del
          negocio. Las pérdidas de alimentos ya consumidos no se descuentan dos
          veces.
        </p>
        <p>
          El resultado es una estimación según los registros disponibles.
          Completa gastos, costos y comisiones pendientes para tomar decisiones.
          Los importes se suman con precisión antes de mostrarse en bolivianos.
        </p>
        <details>
          <summary>Ver cifras de cada día</summary>
          <div
            className="dashboard-table-wrap"
            role="region"
            aria-label="Cifras diarias"
            tabIndex={0}
          >
            <table>
              <thead>
                <tr>
                  <th>Día</th>
                  <th>Ventas netas</th>
                  <th>Compras recibidas</th>
                  <th>Gastos</th>
                </tr>
              </thead>
              <tbody>
                {data.days.map((d) => (
                  <tr key={d.date}>
                    <td>{displayDate(d.date)}</td>
                    <td>{bolivianos(d.sales)}</td>
                    <td>{bolivianos(d.purchases)}</td>
                    <td>{bolivianos(d.expenses)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </details>
      </details>
    </>
  );
}
function SelectedDashboard({ branch }: { branch: string }) {
  const localName = useAuth().session?.activeBranch?.name ?? "Local";
  const [period, setPeriod] = useState(() => presetPeriod("today"));
  const load = useCallback(
    () => dashboardApi.read(branch, period),
    [branch, period],
  );
  const resource = useResource(`${branch}|${period.from}|${period.to}`, load);
  return (
    <>
      <div className="dashboard-heading">
        <div>
          <span className="eyebrow">TU NEGOCIO EN NÚMEROS</span>
          <h1>Resumen del negocio</h1>
          <p className="muted">
            Elige las fechas y revisa qué cobraste, qué pagaste y cuánto dinero
            quedó de esas entradas y salidas.
          </p>
        </div>
        <button className="button button-outline" onClick={resource.reload}>
          <RefreshCw aria-hidden="true" />
          Actualizar
        </button>
      </div>
      <PeriodPicker value={period} onChange={setPeriod} />
      {resource.data && (
        <div className="print-actions">
          <PdfButton
            download={async () => {
              const d = resource.data!;
              if (d.moneyFlow) {
                await moneyReport(d);
                return;
              }
              const t = d.totals;
              await reportPdf(
                "Resumen del negocio",
                `${d.from} al ${d.to} · ${localName}`,
                [
                  {
                    title: "Resultados del período",
                    rows: [
                      `Ventas: ${pdfMoney(t.sales)}`,
                      `Devoluciones: ${pdfMoney(t.refunds)}`,
                      `Ventas netas: ${pdfMoney(t.netSales)}`,
                      `Insumos consumidos: ${pdfMoney(t.supplyCost)}`,
                      `Comisiones: ${pdfMoney(t.commissions)}`,
                      `Compras de insumos: ${pdfMoney(t.purchases)}`,
                      `Gastos: ${pdfMoney(t.expenses)}`,
                      `Pérdidas y correcciones: ${pdfMoney(t.losses)}`,
                      `Margen después de insumos y comisiones: ${pdfMoney(t.grossProfit)}`,
                      `Resultado estimado: ${pdfMoney(t.result)}`,
                      `Costos pendientes: ${t.pendingCosts}`,
                      "Las compras abastecen inventario: no se restan otra vez como gasto al calcular el resultado.",
                    ],
                  },
                  {
                    title: "Productos más vendidos",
                    rows: d.bestSellers.map(
                      (p) =>
                        `${p.name} · ${quantity(p.quantity)} unidades · ${pdfMoney(p.sales)}`,
                    ),
                  },
                  {
                    title:
                      "Productos que más aportan (antes de gastos generales)",
                    rows: d.bestContributors.map(
                      (p) => `${p.name}: ${pdfMoney(p.contribution)}`,
                    ),
                  },
                  {
                    title: "Medios de pago",
                    rows: d.payments.map(
                      (p) =>
                        `${methodName[p.method] ?? p.method}: cobrado ${pdfMoney(p.collected)}, devuelto ${pdfMoney(p.refunded)}, neto ${pdfMoney(p.net)}`,
                    ),
                  },
                  {
                    title: "Gastos por categoría",
                    rows: d.expenseGroups.map(
                      (g) => `${g.category}: ${pdfMoney(g.total)}`,
                    ),
                  },
                  {
                    title: "Ventas, compras y gastos por día",
                    rows: d.days.map(
                      (day) =>
                        `${day.date} · Ventas ${pdfMoney(day.sales)} · Compras ${pdfMoney(day.purchases)} · Gastos ${pdfMoney(day.expenses)}`,
                    ),
                  },
                  {
                    title:
                      "Últimas cajas cerradas del período (hasta diez cierres)",
                    rows: d.closedCash.map(
                      (c) =>
                        `${new Intl.DateTimeFormat("es-BO", { dateStyle: "short", timeStyle: "short", timeZone: "America/La_Paz" }).format(new Date(c.closedAt))} · ${c.method}: declarado ${pdfMoney(c.declared)}, esperado ${pdfMoney(c.expected)}, diferencia ${pdfMoney(c.difference)}`,
                    ),
                  },
                  {
                    title: "Estado actual del inventario",
                    rows: [
                      `Valor actual: ${pdfMoney(d.operations.stockValueNow)}`,
                      `Insumos por reponer ahora: ${d.operations.lowStockCount}`,
                      "Estos valores son actuales; no representan el inventario de cierre del período.",
                      `Actualizado: ${new Intl.DateTimeFormat("es-BO", { dateStyle: "short", timeStyle: "short", timeZone: "America/La_Paz" }).format(new Date(d.generatedAt))}`,
                    ],
                  },
                ],
                `resumen-${d.from}-${d.to}.pdf`,
              );
            }}
          />
        </div>
      )}

      {resource.data ? (
        <>
          <Results data={resource.data} />
          <TreasurySummary
            key={resource.data.generatedAt}
            branch={branch}
            period={period}
          />
        </>
      ) : (
        <Pending error={resource.error} retry={resource.reload} />
      )}
    </>
  );
}
export function DashboardPage() {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  const allowed = ["VER_MARGENES_UTILIDAD", "VER_COSTOS_REALES"].every((p) =>
    session.activeBranch!.permissions.includes(p),
  );
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content dashboard-content">
        <nav className="dashboard-links" aria-label="Administración y reportes">
          <Link to="/inicio">← Administración</Link>
          <Link to="/vendido">Ventas y tickets</Link>
          {allowed && <Link to="/gastos">Gastos del negocio</Link>}
        </nav>
        {allowed ? (
          <SelectedDashboard
            key={session.activeBranch.id}
            branch={session.activeBranch.id}
          />
        ) : (
          <div className="notice notice-error" role="alert">
            Tu usuario no tiene permiso para consultar costos y resultados de
            esta sucursal.
          </div>
        )}
      </main>
    </div>
  );
}
