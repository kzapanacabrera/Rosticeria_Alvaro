import { Link } from "react-router-dom";
import { ReceiptText, ShoppingBasket, Wallet, TrendingUp } from "lucide-react";
import { bolivianos } from "../../shared/exact";
import { displayDate } from "../../shared/periods";
import { difference, quantity, signedCents } from "./presentation";
import { reportPdf, pdfMoney } from "../../shared/pdf";
import type { Dashboard } from "./types";

export function MoneyResults({ data }: { data: Dashboard }) {
  const flow = data.moneyFlow!,
    old = data.previousMoneyFlow ?? flow;
  const metrics = [
    {
      name: "Ventas cobradas netas",
      value: flow.sales,
      old: old.sales,
      icon: ReceiptText,
      note: "Cobros menos devoluciones, por la fecha en que ocurrió el dinero.",
    },
    {
      name: "Compras pagadas",
      value: flow.purchasesPaid,
      old: old.purchasesPaid,
      icon: ShoppingBasket,
      note: "Pagos de compras menos recuperaciones. Recibir una compra pendiente no resta dinero.",
    },
    {
      name: "Otros gastos pagados",
      value: flow.expensesPaid,
      old: old.expensesPaid,
      icon: Wallet,
      note: "Alquiler, servicios, sueldos y otros gastos que ya pagaste.",
    },
    {
      name: "Resultado de dinero",
      value: flow.result,
      old: old.result,
      icon: TrendingUp,
      note: "Entradas menos salidas, incluidos adelantos, retiros y aportes identificados abajo.",
    },
  ];
  const breakdown: [[string, string], ...[string, string][]] = [
    ["Ventas cobradas netas", flow.sales],
    ["− Compras pagadas", flow.purchasesPaid],
    ["− Otros gastos pagados", flow.expensesPaid],
    ["− Adelantos entregados", flow.advances],
    ["− Retiros del dueño", flow.withdrawals],
    ["+ Entradas adicionales / aportes", flow.extraIncome],
    ["Resultado de dinero", flow.result],
  ];
  return (
    <>
      <div className="dashboard-period-title">
        <h2>
          {displayDate(data.from)} al {displayDate(data.to)}
        </h2>
        <p className="muted">
          Comparado con {displayDate(data.previousFrom)} al{" "}
          {displayDate(data.previousTo)} · Hora de Bolivia
        </p>
      </div>
      <section className="dashboard-metrics" aria-label="Resumen del período">
        {metrics.map((m) => (
          <article
            key={m.name}
            className={`dashboard-metric${m.name === "Resultado de dinero" ? ` dashboard-result${signedCents(m.value) < 0n ? " dashboard-result-negative" : ""}` : ""}`}
          >
            <div>
              <span>{m.name}</span>
              <m.icon aria-hidden="true" />
            </div>
            <strong>{bolivianos(m.value)}</strong>
            <p>{difference(m.value, m.old)}</p>
            <small>{m.note}</small>
          </article>
        ))}
      </section>
      <div className="dashboard-two-columns">
        <section className="dashboard-section">
          <h2>Entradas y salidas del período</h2>
          <dl className="dashboard-breakdown">
            {breakdown.map(([name, value]) => (
              <div key={name}>
                <dt>{name}</dt>
                <dd>{bolivianos(value)}</dd>
              </div>
            ))}
          </dl>
          <p className="muted">
            La apertura de caja no es una venta. Una compra y su pago se cuentan
            una sola vez. Este resultado describe el movimiento de dinero del
            período, no el saldo total de tus cuentas ni una ganancia calculada
            por receta.
          </p>
          <Link className="button button-outline" to="/pagos">
            Revisar pagos y movimientos
          </Link>
        </section>
        <section className="dashboard-section">
          <h2>Productos más vendidos</h2>
          {!data.bestSellers.length ? (
            <p>Todavía no hay productos vendidos en este período.</p>
          ) : (
            <ol className="dashboard-products">
              {data.bestSellers.map((p, i) => (
                <li key={p.id}>
                  <span className="dashboard-rank">{i + 1}</span>
                  <div>
                    <strong>{p.name}</strong>
                    <p>
                      {quantity(p.quantity)} vendidos · {bolivianos(p.sales)} en
                      ventas
                    </p>
                  </div>
                </li>
              ))}
            </ol>
          )}
          <Link className="button button-outline" to="/vendido">
            Ver ventas y tickets
          </Link>
        </section>
      </div>
      <section className="dashboard-section">
        <h2>Cómo pagaron los clientes</h2>
        <dl className="dashboard-breakdown">
          {data.payments.map((p) => (
            <div key={p.method}>
              <dt>
                {{
                  EFECTIVO: "Efectivo",
                  QR: "QR",
                  TARJETA: "Tarjeta",
                  OTRO: "Otros",
                }[p.method] ?? p.method}
              </dt>
              <dd>{bolivianos(p.net)}</dd>
            </div>
          ))}
        </dl>
      </section>
      <section className="dashboard-section">
        <h2>Ventas, compras pagadas y otras salidas por día</h2>
        <div
          className="dashboard-table-wrap"
          role="region"
          aria-label="Movimientos de dinero por día"
          tabIndex={0}
        >
          <table>
            <thead>
              <tr>
                <th>Día</th>
                <th>Ventas netas</th>
                <th>Compras pagadas</th>
                <th>Otras salidas netas</th>
              </tr>
            </thead>
            <tbody>
              {(data.moneyDays ?? []).map((d) => (
                <tr key={d.date}>
                  <th>{displayDate(d.date)}</th>
                  <td>{bolivianos(d.sales)}</td>
                  <td>{bolivianos(d.purchases)}</td>
                  <td>{bolivianos(d.expenses)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </section>
      <section className="dashboard-section">
        <h2>Inventario y cierres</h2>
        <p>
          {data.operations.lowStockCount} ingredientes automáticos requieren
          reposición. Los de control manual se revisan mediante conteo.
        </p>
        <Link className="button button-outline" to="/inventario">
          Ver inventario
        </Link>
        <h3>Últimas cajas cerradas del período</h3>
        {!data.closedCash.length ? (
          <p>No hay cierres en estas fechas.</p>
        ) : (
          <div
            className="dashboard-table-wrap"
            role="region"
            aria-label="Últimas cajas cerradas"
            tabIndex={0}
          >
            <table>
              <thead>
                <tr>
                  <th>Cierre</th>
                  <th>Medio</th>
                  <th>Declarado</th>
                  <th>Diferencia</th>
                </tr>
              </thead>
              <tbody>
                {data.closedCash.map((c) => (
                  <tr key={`${c.id}-${c.method}`}>
                    <th>
                      {new Intl.DateTimeFormat("es-BO", {
                        timeZone: "America/La_Paz",
                        dateStyle: "short",
                        timeStyle: "short",
                      }).format(new Date(c.closedAt))}
                    </th>
                    <td>{c.method}</td>
                    <td>{bolivianos(c.declared)}</td>
                    <td>{bolivianos(c.difference)}</td>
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
          Si recibes una compra el lunes y la pagas el martes, el dinero se
          resta el martes. Compras pendientes y gastos pendientes permanecen en
          Pagos y movimientos de caja hasta registrar su pago.
        </p>
        <p>
          El control automático, manual o sin existencias no cambia el importe
          pagado. No necesitas estimar cuánto arroz lleva cada plato para
          consultar este resumen.
        </p>
        <p>
          Adelantos, retiros y aportes se muestran separados. Al pagar el saldo
          de un sueldo, registra únicamente lo que entregas en ese momento, sin
          volver a pagar el adelanto. Las recuperaciones aparecen en la fecha en
          que el dinero volvió.
        </p>
      </details>
    </>
  );
}
export async function moneyReport(data: Dashboard) {
  const f = data.moneyFlow!;
  const report = {
    title: "Resumen de entradas y salidas",
    subtitle: `${displayDate(data.from)} al ${displayDate(data.to)} · Bolivia`,
    sections: [
      {
        title: "Dinero del período",
        rows: [
          `Ventas cobradas netas: ${pdfMoney(f.sales)}`,
          `Compras pagadas: ${pdfMoney(f.purchasesPaid)}`,
          `Otros gastos pagados: ${pdfMoney(f.expensesPaid)}`,
          `Adelantos: ${pdfMoney(f.advances)}`,
          `Retiros del dueño: ${pdfMoney(f.withdrawals)}`,
          `Aportes / entradas adicionales: ${pdfMoney(f.extraIncome)}`,
          `Resultado de dinero: ${pdfMoney(f.result)}`,
          "Las compras se restan cuando se pagan. Una llegada pendiente no se resta ni se cuenta dos veces al pagar.",
        ],
      },
      {
        title: "Productos más vendidos",
        rows: data.bestSellers.map(
          (p) =>
            `${p.name}: ${quantity(p.quantity)} vendidos · ${pdfMoney(p.sales)}`,
        ),
      },
      {
        title: "Movimientos por día",
        rows: (data.moneyDays ?? []).map(
          (d) =>
            `${d.date} · Ventas ${pdfMoney(d.sales)} · Compras pagadas ${pdfMoney(d.purchases)} · Otras salidas netas ${pdfMoney(d.expenses)}`,
        ),
      },
    ],
  };
  await reportPdf(
    report.title,
    report.subtitle,
    report.sections,
    `resumen-dinero-${data.from}-${data.to}.pdf`,
  );
}
