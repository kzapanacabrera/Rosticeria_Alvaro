import { PeriodPicker } from "../../shared/ui/PeriodPicker";
import { presetPeriod } from "../../shared/periods";
import { PdfButton } from "../../shared/ui/PdfButton";
import { reportPdf } from "../../shared/pdf";
import { TicketHistory } from "./TicketHistory";
import "../printing/printing.css";
import { useCallback, useState } from "react";
import { Link, Navigate } from "react-router-dom";
import client from "../../api/client";
import { AppHeader, useAuth } from "../identity";
import { useResource } from "../../shared/hooks/useResource";
import { Pager, Pending } from "../../shared/ui/Feedback";
import { bolivianos, displayQuantity } from "../../shared/exact";
import "./counter.css";
interface Report {
  date: string;
  sales: string;
  total: string;
  products: { id: string; name: string; quantity: string; total: string }[];
  page: number;
  size: number;
  productCount: string;
  recent: { key: string; number: string; issuedAt: string; total: string }[];
}
function SelectedReport({ branch }: { branch: string }) {
  const localName = useAuth().session?.activeBranch?.name ?? "Local";
  const [period, setPeriod] = useState(() => presetPeriod("today"));
  const [page, setPage] = useState(0);
  const load = useCallback(
    async () =>
      (
        await client.get<Report>(`/api/v1/reports/counter/${branch}`, {
          params: { ...period, page },
        })
      ).data,
    [branch, period, page],
  );
  const { data, error, reload } = useResource(
    `${branch}|${period.from}|${period.to}|${page}`,
    load,
  );
  return (
    <>
      <h1>Lo vendido en mostrador</h1>
      <p className="muted">
        Ventas registradas desde la pantalla de pedidos, en horario de Bolivia.
      </p>
      <PeriodPicker
        value={period}
        onChange={(p) => {
          setPeriod(p);
          setPage(0);
        }}
      />
      <div className="print-actions">
        <PdfButton
          download={async () => {
            const d = (
              await client.get<Report>(`/api/v1/reports/counter/${branch}`, {
                params: { ...period, export: true },
              })
            ).data;
            await reportPdf(
              "Lo vendido en mostrador",
              `${d.date} · ${localName}`,
              [
                {
                  title: "Ventas cobradas y no anuladas",
                  rows: [
                    `Ventas: ${d.sales}`,
                    `Total vendido: ${bolivianos(d.total)}`,
                    "Importe original de las ventas que continúan cobradas. Las devoluciones parciales no se restan en este listado; consulta ventas netas y devoluciones en Resumen.",
                  ],
                },
                {
                  title: "Todos los productos vendidos del período",
                  rows: d.products.map(
                    (p) =>
                      `${p.name} · ${displayQuantity(p.quantity)} vendidos · ${bolivianos(p.total)}`,
                  ),
                },
              ],
              `vendido-${period.from}-${period.to}.pdf`,
            );
          }}
        />
      </div>
      {!data ? (
        <Pending error={error} retry={reload} />
      ) : (
        <>
          <section className="counter-report-totals">
            <div className="counter-panel">
              <h2>Ventas confirmadas</h2>
              <strong>{data.sales}</strong>
              <p>{data.date}</p>
            </div>
            <div className="counter-panel">
              <h2>Total vendido</h2>
              <strong>{bolivianos(data.total)}</strong>
              <p>
                Importe original de ventas no anuladas, antes de devoluciones
                parciales. No es ganancia.
              </p>
            </div>
          </section>
          <section className="counter-panel">
            <h2>Productos vendidos</h2>
            {data.products.length === 0 ? (
              <p>No hay ventas de mostrador para esta fecha.</p>
            ) : (
              <ul className="counter-report-products">
                {data.products.map((p) => (
                  <li key={`${p.id}|${p.name}`}>
                    <strong>{p.name}</strong>
                    <span>
                      {p.quantity
                        .replace(/(\.\d*?)0+$/, "$1")
                        .replace(/\.$/, "")}{" "}
                      vendidos
                    </span>
                    <strong>{bolivianos(p.total)}</strong>
                  </li>
                ))}
              </ul>
            )}
            <Pager
              page={page}
              size={24}
              count={data.products.length}
              total={data.productCount}
              change={setPage}
            />
          </section>
        </>
      )}
      <TicketHistory
        key={`${branch}|${period.from}|${period.to}`}
        branch={branch}
        period={period}
      />
    </>
  );
}
export function SalesReportPage() {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content">
        <nav className="catalog-nav" aria-label="Informes de ventas">
          <Link to="/inicio">← Administración</Link>
          <Link to="/resumen">Resumen del negocio</Link>
          <Link to="/ventas">Ventas y devoluciones</Link>
          <Link to="/inventario">Ver inventario</Link>
        </nav>
        <SelectedReport
          key={session.activeBranch.id}
          branch={session.activeBranch.id}
        />
      </main>
    </div>
  );
}
