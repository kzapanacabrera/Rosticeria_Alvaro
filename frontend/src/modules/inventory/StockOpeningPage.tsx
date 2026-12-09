import { FormEvent, useCallback, useRef, useState } from "react";
import { Link, Navigate, useParams } from "react-router-dom";
import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { useAuth, AppHeader } from "../identity";
import { useResource } from "../../shared/hooks/useResource";
import { ErrorNotice, Pending } from "../../shared/ui/Feedback";
import { message } from "../../shared/requestMessage";
import "./stock.css";
import { CostFields } from "./CostFields";

function Opening({ branch, id }: { branch: string; id: string }) {
  const load = useCallback(
    async () =>
      (
        await client.get<{ name: string; unit: string }>(
          `/api/v1/ingredients/${branch}/${id}`,
        )
      ).data,
    [branch, id],
  );
  const { data, error, reload } = useResource(`${branch}|${id}`, load);
  const [quantity, setQuantity] = useState("");
  const [known, setKnown] = useState(true);
  const [cost, setCost] = useState("");
  const [reason, setReason] = useState("Conteo de existencias iniciales");
  const [busy, setBusy] = useState(false);
  const [failure, setFailure] = useState("");
  const [saved, setSaved] = useState(false);
  const lock = useRef(false);
  const key = useRef(crypto.randomUUID());
  const [submitted, setSubmitted] = useState<{
    operationId: string;
    ingredientId: string;
    quantity: string;
    unitCost: string;
    costKnown: boolean;
    reason: string;
  } | null>(null);
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setFailure("");
    const body = submitted ?? {
      operationId: key.current,
      ingredientId: id,
      quantity: quantity.trim().replace(",", "."),
      unitCost: known ? cost.trim().replace(",", ".") : "0",
      costKnown: known,
      reason,
    };
    setSubmitted(body);
    try {
      await client.post(`/api/v1/stock/${branch}/opening`, body, {
        headers: await csrfHeaders(),
      });
      setSaved(true);
    } catch (e) {
      setFailure(message(e));
      if (
        e instanceof Error &&
        "status" in e &&
        (e.status === 400 || e.status === 409)
      ) {
        setSubmitted(null);
        key.current = crypto.randomUUID();
      }
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  if (!data) return <Pending error={error} retry={reload} />;
  return saved ? (
    <section className="panel">
      <h2>Existencias iniciales guardadas</h2>
      <p role="status">La cantidad ya está disponible en este local.</p>
      <Link className="button button-primary" to="/inventario">
        Ver existencias
      </Link>
    </section>
  ) : (
    <form className="panel editor-form" onSubmit={(e) => void submit(e)}>
      <h2>{data.name}</h2>
      <p className="notice">
        Cuenta lo que ya tienes. Esta carga inicial se permite una sola vez por
        ingrediente y local; no sustituye una compra.
      </p>
      <fieldset disabled={busy || submitted !== null}>
        <legend className="sr-only">Existencias iniciales</legend>
        <div className="field">
          <label htmlFor="opening-qty">Cantidad inicial ({data.unit})</label>
          <input
            id="opening-qty"
            required
            inputMode="decimal"
            maxLength={23}
            value={quantity}
            onChange={(e) => setQuantity(e.target.value)}
          />
        </div>
        <CostFields
          id="opening-cost"
          known={known}
          cost={cost}
          unit={data.unit}
          change={(k, c) => {
            setKnown(k);
            setCost(c);
          }}
        />
        <div className="field">
          <label htmlFor="opening-reason">Motivo o referencia del conteo</label>
          <input
            id="opening-reason"
            required
            value={reason}
            maxLength={500}
            onChange={(e) => setReason(e.target.value)}
          />
        </div>
      </fieldset>
      <ErrorNotice error={failure} />
      <div className="form-actions">
        <button className="button button-primary" disabled={busy}>
          {busy
            ? "Guardando…"
            : submitted
              ? "Reintentar misma carga"
              : "Guardar existencias iniciales"}
        </button>
        <Link className="button button-quiet" to="/inventario">
          Volver a existencias
        </Link>
      </div>
    </form>
  );
}
export function StockOpeningPage() {
  const { session } = useAuth();
  const { id = "" } = useParams();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content">
        <Link className="back-link" to="/inventario">
          ← Inventario
        </Link>
        <h1>Cargar existencias iniciales</h1>
        <Opening branch={session.activeBranch.id} id={id} />
      </main>
    </div>
  );
}
