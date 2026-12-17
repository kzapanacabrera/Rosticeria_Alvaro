import { useCallback, useEffect, useRef, useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { ArrowLeft, Plus, Printer } from "lucide-react";
import { dailyNumber, TicketView } from "../printing/TicketView";
import { useResource } from "../../shared/hooks/useResource";
import { ErrorNotice, Pending } from "../../shared/ui/Feedback";
import { message } from "../../shared/requestMessage";
import { counterApi } from "./api";
import { OrderSpecifications } from "./OrderSpecifications";
import { Receipt } from "./types";
import "./counter.css";
import "./ticket.css";

const ticketPaper = "80";

export function TicketPage() {
  const { id = "" } = useParams();
  const [params] = useSearchParams();
  const load = useCallback(() => counterApi.operation(id), [id]);
  const { data, error, reload } = useResource(id, load);
  const [content, setContent] = useState<Receipt | null>(null);
  const [busy, setBusy] = useState(false);
  const [printError, setPrintError] = useState("");
  const [ready, setReady] = useState(false);
  const lock = useRef(false);
  const auto = useRef(false);
  const requestId = useRef<string | null>(null);
  const print = useCallback(async () => {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setPrintError("");
    requestId.current ??= crypto.randomUUID();
    try {
      setContent(await counterApi.print(id, requestId.current));
      requestId.current = null;
      setReady(true);
    } catch (e) {
      setPrintError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }, [id]);
  useEffect(() => {
    if (data && params.get("imprimir") === "1" && !auto.current) {
      auto.current = true;
      void print();
    }
  }, [data, params, print]);
  useEffect(() => {
    if (!ready) return;
    const frame = requestAnimationFrame(() => {
      window.print();
      setReady(false);
    });
    return () => cancelAnimationFrame(frame);
  }, [ready]);
  const ticket = content ?? data;
  return (
    <main id="main" className="ticket-screen">
      <div className="ticket-toolbar">
        <div>
          <span className="eyebrow">VENTA CONFIRMADA</span>
          <h1>Venta registrada</h1>
          <p>
            El ticket está guardado. Volver a imprimirlo no repite el cobro.
          </p>
        </div>
        <div className="counter-actions">
          <Link
            className="button button-primary"
            to={ticket ? `/?sucursal=${ticket.branchId}` : "/"}
          >
            <Plus aria-hidden="true" />
            Siguiente pedido
          </Link>
          <button
            className="button button-outline"
            disabled={busy || !ticket}
            onClick={() => void print()}
          >
            <Printer aria-hidden="true" />
            {busy ? "Preparando tickets…" : "Imprimir ticket"}
          </button>
          <Link className="button button-quiet" to="/">
            <ArrowLeft aria-hidden="true" />
            Volver al mostrador
          </Link>
        </div>
        <p className="muted">
          Las dos copias se imprimen en papel de {ticketPaper} mm.
        </p>
        <ErrorNotice error={printError} />
      </div>
      {!ticket ? (
        <Pending error={error} retry={reload} />
      ) : (
        <>
          <TicketView ticket={ticket} paper={ticketPaper} />
          <article
            className="order-slip"
            style={{ width: `${ticketPaper}mm` }}
            aria-label="Pedido para la mesera"
          >
            <header>
              <p className="ticket-number">N.º {dailyNumber(ticket.number)}</p>
            </header>
            <OrderSpecifications lines={ticket.lines} compact />
          </article>
        </>
      )}
    </main>
  );
}
