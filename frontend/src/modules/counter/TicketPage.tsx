import { useCallback, useEffect, useRef, useState } from "react";
import { Link, useParams, useSearchParams } from "react-router-dom";
import { ArrowLeft, Plus, Printer } from "lucide-react";
import { TicketView } from "../printing/TicketView";
import { useResource } from "../../shared/hooks/useResource";
import { ErrorNotice, Pending } from "../../shared/ui/Feedback";
import { message } from "../../shared/requestMessage";
import { counterApi } from "./api";
import { Receipt } from "./types";
import "./counter.css";
import "./ticket.css";

export function TicketPage() {
  const { id = "" } = useParams();
  const [params] = useSearchParams();
  const load = useCallback(() => counterApi.operation(id), [id]);
  const { data, error, reload } = useResource(id, load);
  const [content, setContent] = useState<Receipt | null>(null);
  const [busy, setBusy] = useState(false);
  const [printError, setPrintError] = useState("");
  const [ready, setReady] = useState(false);
  const [paper, setPaper] = useState("");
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
            {busy ? "Preparando ticket…" : "Imprimir ticket"}
          </button>
          <Link className="button button-quiet" to="/">
            <ArrowLeft aria-hidden="true" />
            Volver al mostrador
          </Link>
        </div>
        <div className="ticket-paper">
          <label htmlFor="ticket-paper">Ancho de la boleta</label>
          <select
            id="ticket-paper"
            value={paper || ticket?.style?.paper || "80"}
            onChange={(e) => setPaper(e.target.value)}
          >
            <option value="80">80 mm</option>
            <option value="58">58 mm</option>
          </select>
        </div>
        <p className="muted">
          Elige tu impresora en la ventana de impresión. Si no salió papel, usa
          «Imprimir ticket».
        </p>
        <ErrorNotice error={printError} />
      </div>
      {!ticket ? (
        <Pending error={error} retry={reload} />
      ) : (
        <TicketView
          ticket={ticket}
          paper={paper || ticket.style?.paper || "80"}
        />
      )}
    </main>
  );
}
