import { useCallback, useEffect, useState } from "react";
import { Link, Navigate, useSearchParams } from "react-router-dom";
import client from "../../api/client";
import { useResource } from "../../shared/hooks/useResource";
import { ErrorNotice, Pager, Pending } from "../../shared/ui/Feedback";
import { Brand } from "../../shared/ui/Brand";
import { dailyNumber } from "../printing/TicketView";
import { displayQuantity } from "../../shared/exact";
import "./counter.css";
interface DailyOrders {
  items: {
    id: string;
    number: string;
    issuedAt: string;
    modality: string;
    status: string;
    lines: {
      id: string;
      name: string;
      quantity: string;
      options: { name: string; groupName: string | null }[];
    }[];
  }[];
  page: number;
  size: number;
  total: string;
}
function Orders({ branch }: { branch: string }) {
  const [page, setPage] = useState(0),
    [number, setNumber] = useState("");
  const load = useCallback(
    async () =>
      (
        await client.get<DailyOrders>(`/api/v1/counter/${branch}/orders`, {
          params: { page, number },
        })
      ).data,
    [branch, page, number],
  );
  const r = useResource(`${branch}|${page}|${number}`, load, true);
  useEffect(() => {
    const t = setInterval(r.reload, 15000);
    return () => clearInterval(t);
  }, [r.reload]);
  return (
    <div className="counter-shell">
      <header className="counter-header">
        <Brand />
        <div className="counter-header-actions">
          <Link className="button button-outline" to={`/?sucursal=${branch}`}>
            Volver a tomar pedidos
          </Link>
        </div>
      </header>
      <main id="main" className="counter-main">
        <h1>Pedidos de hoy</h1>
        <p>
          Productos y especificaciones del día, según la hora de Bolivia. Se
          actualiza cada 15 segundos.
        </p>
        <button className="button button-outline" onClick={r.reload}>
          Actualizar pedidos
        </button>
        <div className="field">
          <label htmlFor="daily-order-search">Buscar número de pedido</label>
          <input
            id="daily-order-search"
            value={number}
            maxLength={40}
            placeholder="Ej.: 0001"
            onChange={(e) => {
              setNumber(e.target.value);
              setPage(0);
            }}
          />
        </div>
        {!r.data ? (
          <Pending error={r.error} retry={r.reload} />
        ) : (
          <>
            {r.error && (
              <ErrorNotice
                error={`No se pudo actualizar. Conservamos la última consulta: ${r.error}`}
              />
            )}
            <p>{r.data.total} pedidos de hoy</p>
            {r.data.items.length === 0 && <p>No hay pedidos que coincidan.</p>}
            {r.data.items.map((o) => (
              <article
                className="counter-panel order-specifications"
                key={o.id}
              >
                <h2>Pedido N.º {dailyNumber(o.number)}</h2>
                <p>
                  {new Intl.DateTimeFormat("es-BO", {
                    timeZone: "America/La_Paz",
                    hour: "2-digit",
                    minute: "2-digit",
                  }).format(new Date(o.issuedAt))}{" "}
                  · {o.modality === "SALON" ? "En el local" : "Para llevar"} ·{" "}
                  {o.status === "CANCELADA" ? "Venta anulada" : "Registrado"}
                </p>
                <ul>
                  {o.lines.map((l) => (
                    <li key={l.id}>
                      <strong>
                        {displayQuantity(l.quantity)} × {l.name}
                      </strong>
                      <p>
                        {l.options.length
                          ? l.options
                              .map((s) =>
                                s.groupName
                                  ? `${s.groupName}: ${s.name}`
                                  : s.name,
                              )
                              .join(" · ")
                          : "Sin indicaciones adicionales"}
                      </p>
                    </li>
                  ))}
                </ul>
              </article>
            ))}
            <Pager
              page={page}
              size={24}
              count={r.data.items.length}
              total={r.data.total}
              change={setPage}
            />
          </>
        )}
      </main>
    </div>
  );
}
export function CounterOrdersPage() {
  const [params] = useSearchParams();
  const branch = params.get("sucursal");
  return branch ? (
    <Orders key={branch} branch={branch} />
  ) : (
    <Navigate to="/" replace />
  );
}
