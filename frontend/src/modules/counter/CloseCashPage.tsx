import { FormEvent, useCallback, useEffect, useRef, useState } from "react";
import { Link, Navigate, useSearchParams } from "react-router-dom";
import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { AppHeader, useAuth } from "../identity";
import { Pending, ErrorNotice } from "../../shared/ui/Feedback";
import { useResource } from "../../shared/hooks/useResource";
import { message } from "../../shared/requestMessage";
import "./counter.css";

interface TurnStatus {
  open: boolean;
  id?: string;
  openedAt?: string;
}
interface Closed {
  id: string;
  closedAt: string;
  closedBy: string;
}
function CloseForm({
  turn,
  branchName,
  done,
}: {
  turn: TurnStatus;
  branchName: string;
  done: (value: Closed) => void;
}) {
  const [counts, setCounts] = useState({
    cash: "",
    qr: "",
    card: "",
    other: "",
  });
  const [notes, setNotes] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const lock = useRef(false);
  async function close(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      const values = Object.fromEntries(
        Object.entries(counts).map(([key, value]) => [
          key,
          value.trim().replace(",", "."),
        ]),
      );
      done(
        (
          await client.post<Closed>(
            `/api/v1/cash/counter/${turn.id}/close`,
            { ...values, notes },
            { headers: await csrfHeaders() },
          )
        ).data,
      );
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <form className="counter-panel" onSubmit={(e) => void close(e)}>
      <h2>Cuenta lo que hay en {branchName}</h2>
      <p>
        Incluye el dinero inicial en el efectivo contado. Escribe 0 en los
        medios que no se usaron. Para QR, anota las entradas menos los pagos y
        devoluciones de este turno; puede ser negativo si salió más de lo que
        entró. No anotes el saldo total de tu cuenta bancaria.
      </p>
      <p className="muted">
        Caja abierta el{" "}
        {new Intl.DateTimeFormat("es-BO", {
          dateStyle: "short",
          timeStyle: "short",
          timeZone: "America/La_Paz",
        }).format(new Date(turn.openedAt!))}
        .
      </p>
      <fieldset disabled={busy} className="counter-fields">
        <legend className="sr-only">Conteo del cierre</legend>
        {(
          [
            { key: "cash", label: "Efectivo contado (Bs)" },
            { key: "qr", label: "Total QR confirmado (Bs)" },
            { key: "card", label: "Total tarjeta confirmado (Bs)" },
            { key: "other", label: "Otros medios confirmados (Bs)" },
          ] as const
        ).map((field) => (
          <div className="field" key={field.key}>
            <label htmlFor={`close-${field.key}`}>{field.label}</label>
            <input
              id={`close-${field.key}`}
              required
              inputMode="decimal"
              maxLength={13}
              autoComplete="off"
              value={counts[field.key]}
              onChange={(e) =>
                setCounts({ ...counts, [field.key]: e.target.value })
              }
            />
          </div>
        ))}
        <div className="field">
          <label htmlFor="close-notes">Observaciones (opcional)</label>
          <input
            id="close-notes"
            value={notes}
            maxLength={2000}
            onChange={(e) => setNotes(e.target.value)}
          />
        </div>
        <ErrorNotice error={error} />
        <div className="counter-actions">
          <button className="button button-primary">
            {busy ? "Cerrando caja…" : "Confirmar cierre de caja"}
          </button>
          <Link className="button button-quiet" to="/">
            Volver a pedidos
          </Link>
        </div>
      </fieldset>
    </form>
  );
}
function SelectedClose({
  branchId,
  branchName,
}: {
  branchId: string;
  branchName: string;
}) {
  const load = useCallback(
    async () => (await client.get<TurnStatus>("/api/v1/cash/counter")).data,
    [],
  );
  const { data, error, reload } = useResource(branchId, load);
  const [closed, setClosed] = useState<Closed | null>(null);
  const auth = useAuth();
  const [logoutError, setLogoutError] = useState("");
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content counter-close">
        <Link className="back-link" to={`/?sucursal=${branchId}`}>
          ← Volver al mostrador
        </Link>
        <h1>Cerrar caja</h1>
        <p className="muted">El cierre quedará registrado a tu nombre.</p>
        {closed ? (
          <section className="counter-panel">
            <h2>Caja cerrada</h2>
            <p role="status">
              {closed.closedBy} confirmó el cierre. Las ventas de este turno ya
              no admiten nuevos cobros.
            </p>
            <Link
              className="button button-primary"
              to={`/?sucursal=${branchId}`}
              onClick={(e) => {
                e.preventDefault();
                void auth
                  .logout()
                  .then(() => window.location.assign(`/?sucursal=${branchId}`))
                  .catch(() =>
                    setLogoutError(
                      "La caja cerró, pero no pudimos salir de tu usuario. Usa Salir para intentarlo de nuevo.",
                    ),
                  );
              }}
            >
              Salir de mi usuario y volver al mostrador
            </Link>
            <ErrorNotice error={logoutError} />
          </section>
        ) : !data ? (
          <Pending error={error} retry={reload} />
        ) : data.open ? (
          <CloseForm turn={data} branchName={branchName} done={setClosed} />
        ) : (
          <section className="counter-panel">
            <h2>No hay caja abierta</h2>
            <p>
              La apertura se hace desde el mostrador al comenzar la atención.
            </p>
            <Link
              className="button button-outline"
              to={`/?sucursal=${branchId}`}
            >
              Volver al mostrador
            </Link>
          </section>
        )}
      </main>
    </div>
  );
}
export function CloseCashPage() {
  const auth = useAuth();
  const [params] = useSearchParams();
  const [selectError, setSelectError] = useState("");
  const target =
    params.get("sucursal") ??
    auth.session?.activeBranch?.id ??
    auth.session?.branches[0]?.id;
  const allowed = auth.session?.branches.find(
    (b) => b.id === target && b.permissions.includes("CERRAR_TURNO_CAJA"),
  );
  useEffect(() => {
    if (allowed && auth.session?.activeBranch?.id !== allowed.id)
      void auth
        .selectBranch(allowed.id)
        .catch(() =>
          setSelectError("No pudimos abrir esa sucursal. Vuelve a intentarlo."),
        );
  }, [allowed, auth]);
  if (!auth.session)
    return (
      <Navigate
        to={`/entrar?volver=cerrar-caja${target ? `&sucursal=${target}` : ""}`}
        replace
      />
    );
  if (!allowed)
    return (
      <main className="content">
        <h1>No tienes permiso para cerrar esta caja</h1>
        <p>Entra con una cuenta autorizada para este local.</p>
        <Link className="button button-outline" to="/">
          Volver al mostrador
        </Link>
      </main>
    );
  if (auth.session.activeBranch?.id !== allowed.id)
    return (
      <main className="content">
        <Pending
          error={selectError || undefined}
          retry={() => {
            setSelectError("");
            void auth
              .selectBranch(allowed.id)
              .catch(() => setSelectError("No pudimos abrir esa sucursal."));
          }}
        />
      </main>
    );
  return (
    <SelectedClose
      key={allowed.id}
      branchId={allowed.id}
      branchName={allowed.name}
    />
  );
}
