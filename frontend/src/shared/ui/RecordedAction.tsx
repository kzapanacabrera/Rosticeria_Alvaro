import { FormEvent, ReactNode, useRef, useState } from "react";
import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { message as requestMessage } from "../requestMessage";
import { ApiError } from "../../api/client";
export interface RecordedResult {
  key: string;
  kind: string;
  id: string;
}
/** Guarda únicamente la identificación; nunca contraseñas ni importes en el navegador. */
export function RecordedAction({
  storageKey,
  endpoint,
  recovery,
  input,
  children,
  review,
  saved,
  ready = true,
  empty = false,
}: {
  storageKey: string;
  endpoint: string;
  recovery: string;
  input: object;
  children: ReactNode;
  review: ReactNode;
  saved: (result: RecordedResult) => void;
  ready?: boolean;
  empty?: boolean;
}) {
  const [key, setKey] = useState(() => {
    try {
      return sessionStorage.getItem(storageKey) ?? "";
    } catch {
      return "";
    }
  });
  const [unresolved, setUnresolved] = useState(Boolean(key));
  const [draft, setDraft] = useState<{
    input: object;
    endpoint: string;
    review: ReactNode;
  } | null>(null);
  const [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [success, setSuccess] = useState("");
  const latch = useRef(false);
  function complete(result: RecordedResult) {
    try {
      sessionStorage.removeItem(storageKey);
    } catch {
      /* El servidor ya confirmó el documento. */
    }
    setKey("");
    setUnresolved(false);
    setDraft(null);
    setSuccess(`Operación registrada. Referencia ${result.id}.`);
    saved(result);
  }
  async function check() {
    if (latch.current) return;
    latch.current = true;
    setBusy(true);
    setError("");
    try {
      complete((await client.get<RecordedResult>(`${recovery}/${key}`)).data);
    } catch (ex) {
      if (ex instanceof ApiError && ex.status === 404) {
        setUnresolved(false);
        setError(
          "No se encontró registrada. Puedes revisar y enviar con la misma identificación.",
        );
      } else setError(requestMessage(ex));
    } finally {
      latch.current = false;
      setBusy(false);
    }
  }
  function prepare(e: FormEvent) {
    e.preventDefault();
    if (!ready) return;
    setDraft({ input, endpoint, review });
    setError("");
    setSuccess("");
  }
  async function send() {
    if (latch.current || !draft) return;
    latch.current = true;
    setBusy(true);
    setError("");
    const operationId = key || crypto.randomUUID();
    try {
      sessionStorage.setItem(storageKey, operationId);
    } catch {
      setError(
        "Permite el almacenamiento de esta pestaña para recuperar la operación si se corta la conexión.",
      );
      setBusy(false);
      latch.current = false;
      return;
    }
    setKey(operationId);
    setUnresolved(true);
    try {
      complete(
        (
          await client.post<RecordedResult>(
            draft.endpoint,
            { ...draft.input, operationId },
            { headers: await csrfHeaders() },
          )
        ).data,
      );
    } catch (ex) {
      setError(
        requestMessage(ex) +
          " Comprueba el resultado antes de volver a registrar.",
      );
    } finally {
      latch.current = false;
      setBusy(false);
    }
  }
  if (empty && !unresolved && !draft && !success && !error) return null;
  return (
    <section className="counter-panel recorded-action">
      {success && (
        <p role="status" className="notice notice-success">
          {success}
        </p>
      )}
      {error && (
        <p role="alert" className="notice notice-error">
          {error}
        </p>
      )}
      {unresolved ? (
        <div>
          <h2>Comprobar operación</h2>
          <p>
            Una solicitud anterior necesita confirmación. Revisaremos su
            resultado sin repetirla.
          </p>
          <button
            className="button button-primary"
            disabled={busy}
            onClick={() => void check()}
          >
            {busy ? "Comprobando…" : "Comprobar resultado"}
          </button>
        </div>
      ) : draft ? (
        <div>
          <h2>Revisa antes de confirmar</h2>
          {draft.review}
          <div className="purchase-actions">
            <button
              className="button button-primary"
              disabled={busy}
              onClick={() => void send()}
            >
              {busy ? "Registrando…" : "Confirmar y guardar"}
            </button>
            <button
              className="button button-outline"
              disabled={busy}
              onClick={() => setDraft(null)}
            >
              Volver al formulario
            </button>
          </div>
        </div>
      ) : empty ? null : (
        <form onSubmit={prepare}>
          <fieldset disabled={busy}>
            {children}
            <button
              className="button button-primary"
              type="submit"
              disabled={!ready}
            >
              Revisar operación
            </button>
          </fieldset>
        </form>
      )}
    </section>
  );
}
