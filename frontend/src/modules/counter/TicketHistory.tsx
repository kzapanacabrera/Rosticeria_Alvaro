import { OrderSpecifications } from "./OrderSpecifications";
import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import client from "../../api/client";
import { useResource } from "../../shared/hooks/useResource";
import { Pager, Pending } from "../../shared/ui/Feedback";
import { bolivianos } from "../../shared/exact";
import type { Period } from "../../shared/periods";
import type { Receipt } from "./types";
import { TicketView, dailyNumber } from "../printing/TicketView";
interface TicketRow {
  key: string;
  number: string;
  issuedAt: string;
  total: string;
  status: string;
}
interface Tickets {
  items: TicketRow[];
  page: number;
  size: number;
  total: string;
}
const status = (v: string) =>
  v === "CANCELADA" ? "Venta anulada" : v === "CERRADA" ? "Venta cobrada" : v;
function Detail({
  branch,
  id,
  close,
}: {
  branch: string;
  id: string;
  close: () => void;
}) {
  const load = useCallback(
    async () =>
      (
        await client.get<{ ticket: Receipt; status: string }>(
          `/api/v1/reports/counter/${branch}/tickets/${id}`,
        )
      ).data,
    [branch, id],
  );
  const r = useResource(id, load);
  return (
    <section className="ticket-detail-panel" aria-label="Detalle del ticket">
      <button className="button button-outline" onClick={close}>
        Cerrar detalle
      </button>
      {r.data ? (
        <>
          <h3>{status(r.data.status)}</h3>
          <Link className="button button-primary" to={`/ticket/${id}`}>
            Abrir e imprimir ticket
          </Link>
          <Link
            className="button button-quiet"
            to={`/ventas/${r.data.ticket.orderId}`}
          >
            Ver devoluciones y estado de la venta
          </Link>
          <OrderSpecifications lines={r.data.ticket.lines} />
          <TicketView ticket={r.data.ticket} />
        </>
      ) : (
        <Pending error={r.error} retry={r.reload} />
      )}
    </section>
  );
}
export function TicketHistory({
  branch,
  period,
}: {
  branch: string;
  period: Period;
}) {
  const [page, setPage] = useState(0),
    [number, setNumber] = useState(""),
    [selected, setSelected] = useState("");
  const load = useCallback(
    async () =>
      (
        await client.get<Tickets>(`/api/v1/reports/counter/${branch}/tickets`, {
          params: { ...period, number, page },
        })
      ).data,
    [branch, period, number, page],
  );
  const r = useResource(
    `${branch}|${period.from}|${period.to}|${number}|${page}`,
    load,
  );
  return (
    <section className="counter-panel">
      <h2>Todos los tickets del período</h2>
      <p>
        Incluye las ventas anuladas; sus documentos originales se conservan.
      </p>
      <div className="field">
        <label htmlFor="ticket-search">Buscar número de ticket</label>
        <input
          id="ticket-search"
          maxLength={40}
          placeholder="Ej.: 0001 o SP-261206-1"
          value={number}
          onChange={(e) => {
            setNumber(e.target.value);
            setPage(0);
            setSelected("");
          }}
        />
      </div>
      {!r.data ? (
        <Pending error={r.error} retry={r.reload} />
      ) : (
        <>
          {!r.data.items.length ? (
            <p>No hay tickets que coincidan con las fechas y el número.</p>
          ) : (
            <ul className="ticket-history">
              {r.data.items.map((t) => (
                <li key={t.key}>
                  <div>
                    <strong>Ticket N.º {dailyNumber(t.number)}</strong>
                    <p>
                      {new Intl.DateTimeFormat("es-BO", {
                        dateStyle: "short",
                        timeStyle: "short",
                        timeZone: "America/La_Paz",
                      }).format(new Date(t.issuedAt))}{" "}
                      · {bolivianos(t.total)}
                    </p>
                    <small>
                      {t.number} · {status(t.status)}
                    </small>
                  </div>
                  <button
                    className="button button-outline"
                    onClick={() => setSelected(t.key)}
                  >
                    Ver detalle
                  </button>
                </li>
              ))}
            </ul>
          )}
          <Pager
            page={page}
            size={24}
            count={r.data.items.length}
            total={r.data.total}
            change={(p) => {
              setPage(p);
              setSelected("");
            }}
          />
        </>
      )}
      {selected && (
        <Detail
          key={selected}
          branch={branch}
          id={selected}
          close={() => setSelected("")}
        />
      )}
    </section>
  );
}
