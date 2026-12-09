import { Combobox } from "../../shared/ui/Combobox";
import { FormEvent, useCallback, useRef, useState } from "react";
import { Link, Navigate } from "react-router-dom";
import { Check, Plus, RefreshCw } from "lucide-react";
import { AppHeader, useAuth } from "../identity";
import { ApiError } from "../../api/client";
import { amount, bolivianos, cents } from "../../shared/exact";
import { businessToday, displayDate, presetPeriod } from "../../shared/periods";
import { PeriodPicker } from "../../shared/ui/PeriodPicker";
import { ErrorNotice, Pager, Pending } from "../../shared/ui/Feedback";
import { useResource } from "../../shared/hooks/useResource";
import { message } from "../../shared/requestMessage";
import { Expense, ExpenseInput, expenseApi } from "./api";
import "./expenses.css";

const modeName: Record<string, string> = {
  CAJA: "Efectivo de la caja del mostrador",
  BANCO: "Pagado por banco o QR",
  PENDIENTE: "Pendiente de pago",
};
function remembered(key: string) {
  try {
    const value = sessionStorage.getItem(key);
    return value &&
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(
        value,
      )
      ? value
      : null;
  } catch {
    return null;
  }
}
function ExpenseForm({
  branch,
  user,
  categories,
  onSaved,
}: {
  branch: string;
  user: string;
  categories: { id: string; name: string }[];
  onSaved: () => void;
}) {
  const storage = `spiedo:gasto:${user}:${branch}`;
  const operation = useRef(remembered(storage) ?? crypto.randomUUID());
  const [recover, setRecover] = useState(Boolean(remembered(storage))),
    [checked, setChecked] = useState(!remembered(storage));
  const [category, setCategory] = useState(""),
    [date, setDate] = useState(businessToday),
    [concept, setConcept] = useState(""),
    [value, setValue] = useState(""),
    [mode, setMode] = useState("BANCO"),
    [receipt, setReceipt] = useState("");
  const [preview, setPreview] = useState<ExpenseInput | null>(null),
    [saved, setSaved] = useState<Expense | null>(null),
    [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  const lock = useRef(false);
  function success(result: Expense) {
    try {
      sessionStorage.removeItem(storage);
    } catch {
      /* La confirmación del servidor ya es definitiva. */
    }
    setSaved(result);
    setPreview(null);
    setRecover(false);
    setError("");
    onSaved();
  }
  function review(e: FormEvent) {
    e.preventDefault();
    setError("");
    try {
      const normalized = value.trim().replace(",", ".");
      if (cents(normalized) <= 0n) throw new Error();
      if (!category || !concept.trim() || date > businessToday())
        throw new Error();
      setPreview({
        operationId: operation.current,
        categoryId: category,
        date,
        concept: concept.trim(),
        amount: amount(cents(normalized)),
        disbursement: mode,
        receipt: receipt.trim() || null,
      });
    } catch {
      setError(
        "Elige categoría y fecha, escribe el concepto y un importe mayor que cero con hasta dos decimales.",
      );
    }
  }
  async function save() {
    if (lock.current || !preview) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      // Solo se guarda el UUID; el contenido financiero permanece en memoria.
      sessionStorage.setItem(storage, operation.current);
      setRecover(true);
      setChecked(false);
      success(await expenseApi.create(branch, preview));
    } catch (e) {
      setError(message(e));
      if (e instanceof ApiError && [400, 403].includes(e.status)) {
        sessionStorage.removeItem(storage);
        setRecover(false);
        setChecked(true);
      }
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function check() {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      success(await expenseApi.operation(branch, operation.current));
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) {
        setChecked(true);
        setError(
          "El gasto aún no aparece confirmado. Conserva esta misma identificación al volver a guardarlo.",
        );
      } else setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  function another() {
    operation.current = crypto.randomUUID();
    setSaved(null);
    setConcept("");
    setValue("");
    setReceipt("");
    setChecked(true);
  }
  if (saved)
    return (
      <section className="expense-confirmed" role="status">
        <Check aria-hidden="true" />
        <div>
          <h2>Gasto registrado</h2>
          <p>
            {saved.concept} · <strong>{bolivianos(saved.amount)}</strong>
          </p>
          <p>
            {displayDate(saved.date)} · {modeName[saved.disbursement]}
          </p>
        </div>
        <button className="button button-outline" onClick={another}>
          Registrar otro gasto
        </button>
      </section>
    );
  return (
    <section
      className="expense-form-section"
      aria-labelledby="expense-form-title"
    >
      <h2 id="expense-form-title">Registrar un gasto</h2>
      <p className="muted">
        Solo gastos del negocio. Los insumos van en Compras; un retiro del dueño
        no es un gasto.
      </p>
      {recover && (
        <div className="notice" role="status">
          <p>
            Hay un gasto pendiente de comprobar. Verifícalo antes de registrar
            otro.
          </p>
          <button
            type="button"
            className="button button-outline"
            disabled={busy}
            onClick={() => void check()}
          >
            Comprobar gasto
          </button>
        </div>
      )}
      <ErrorNotice error={error} />
      {preview ? (
        <div className="expense-review">
          <h3>Revisa antes de guardar</h3>
          <dl>
            <div>
              <dt>Concepto</dt>
              <dd>{preview.concept}</dd>
            </div>
            <div>
              <dt>Categoría</dt>
              <dd>
                {categories.find((c) => c.id === preview.categoryId)?.name}
              </dd>
            </div>
            <div>
              <dt>Fecha del gasto</dt>
              <dd>{displayDate(preview.date)}</dd>
            </div>
            <div>
              <dt>Importe</dt>
              <dd>{bolivianos(preview.amount)}</dd>
            </div>
            <div>
              <dt>Pago</dt>
              <dd>{modeName[preview.disbursement]}</dd>
            </div>
            {preview.receipt && (
              <div>
                <dt>Comprobante</dt>
                <dd>{preview.receipt}</dd>
              </div>
            )}
          </dl>
          <p>
            {preview.disbursement === "CAJA"
              ? "Se registrará el gasto y se descontará el efectivo de la caja abierta. Si no alcanza el efectivo, no se guardará ninguno de los dos movimientos."
              : preview.disbursement === "PENDIENTE"
                ? "Se incluirá en el resultado del día indicado. No se descontará dinero de la caja."
                : "Se registrará como pagado fuera de la caja. El sistema no realiza una transferencia bancaria."}
          </p>
          <div className="expense-actions">
            <button
              className="button button-outline"
              disabled={busy || recover}
              onClick={() => setPreview(null)}
            >
              Corregir datos
            </button>
            <button
              className="button button-primary"
              disabled={busy || (recover && !checked)}
              onClick={() => void save()}
            >
              {busy
                ? "Comprobando…"
                : recover
                  ? "Reintentar el mismo gasto"
                  : "Confirmar gasto"}
            </button>
          </div>
        </div>
      ) : (
        <form onSubmit={review} className="expense-form">
          <fieldset disabled={busy || (recover && !checked)}>
            <div className="field">
              <label htmlFor="expense-category">Tipo de gasto</label>
              <Combobox
                id="expense-category"
                required
                value={category}
                onChange={setCategory}
                placeholder="Selecciona una categoría"
                options={categories.map((item) => ({
                  value: item.id,
                  label: item.name,
                }))}
              />
            </div>
            <div className="field">
              <label htmlFor="expense-date">Fecha del gasto</label>
              <input
                id="expense-date"
                type="date"
                min="2000-01-01"
                max={businessToday()}
                required
                value={date}
                onChange={(e) => setDate(e.target.value)}
              />
            </div>
            <div className="field expense-wide">
              <label htmlFor="expense-concept">¿En qué se gastó?</label>
              <input
                id="expense-concept"
                required
                maxLength={500}
                value={concept}
                placeholder="Ej. Servicio de luz de noviembre"
                onChange={(e) => setConcept(e.target.value)}
              />
            </div>
            <div className="field">
              <label htmlFor="expense-amount">Importe del gasto (Bs)</label>
              <input
                id="expense-amount"
                inputMode="decimal"
                required
                maxLength={13}
                value={value}
                onChange={(e) => setValue(e.target.value)}
              />
            </div>
            <div className="field">
              <label htmlFor="expense-mode">¿Cómo se pagó?</label>
              <select
                id="expense-mode"
                value={mode}
                onChange={(e) => setMode(e.target.value)}
              >
                {Object.entries(modeName).map(([id, label]) => (
                  <option key={id} value={id}>
                    {label}
                  </option>
                ))}
              </select>
            </div>
            <div className="field expense-wide">
              <label htmlFor="expense-receipt">
                Número de comprobante o referencia (opcional)
              </label>
              <input
                id="expense-receipt"
                maxLength={250}
                value={receipt}
                onChange={(e) => setReceipt(e.target.value)}
              />
            </div>
            <button className="button button-primary" type="submit">
              Revisar gasto
            </button>
          </fieldset>
        </form>
      )}
    </section>
  );
}
function SelectedExpenses({ branch, user }: { branch: string; user: string }) {
  const [period, setPeriod] = useState(() => presetPeriod("month")),
    [page, setPage] = useState(0),
    [open, setOpen] = useState(() =>
      Boolean(remembered(`spiedo:gasto:${user}:${branch}`)),
    );
  const metadataLoad = useCallback(() => expenseApi.metadata(branch), [branch]);
  const metadata = useResource(branch, metadataLoad);
  const load = useCallback(
    () => expenseApi.list(branch, period, page),
    [branch, period, page],
  );
  const list = useResource(
    `${branch}|${period.from}|${period.to}|${page}`,
    load,
  );
  return (
    <>
      <div className="expense-heading">
        <div>
          <span className="eyebrow">COSTOS DEL DÍA A DÍA</span>
          <h1>Gastos del negocio</h1>
          <p className="muted">
            Registra los gastos para que el resumen refleje mejor el resultado.
          </p>
        </div>
        {metadata.data?.canRecord && (
          <button
            className="button button-primary"
            onClick={() => setOpen(true)}
          >
            <Plus aria-hidden="true" />
            Registrar gasto
          </button>
        )}
      </div>
      {!metadata.data ? (
        <Pending error={metadata.error} retry={metadata.reload} />
      ) : open && metadata.data.canRecord ? (
        <ExpenseForm
          branch={branch}
          user={user}
          categories={metadata.data.categories}
          onSaved={list.reload}
        />
      ) : null}
      <PeriodPicker
        value={period}
        onChange={(p) => {
          setPeriod(p);
          setPage(0);
        }}
      />
      <section className="expense-list">
        <div className="expense-heading">
          <h2>Gastos registrados</h2>
          <Link className="button button-outline" to="/pagos">
            Pagar gastos pendientes
          </Link>
          <button className="button button-outline" onClick={list.reload}>
            <RefreshCw aria-hidden="true" />
            Actualizar
          </button>
        </div>
        {!list.data ? (
          <Pending error={list.error} retry={list.reload} />
        ) : (
          <>
            {list.data.items.length === 0 ? (
              <p className="expense-empty">
                No hay gastos registrados entre {displayDate(period.from)} y{" "}
                {displayDate(period.to)}.
              </p>
            ) : (
              <ul>
                {list.data.items.map((g) => (
                  <li key={g.id}>
                    <div>
                      <strong>{g.concept}</strong>
                      <p>
                        {g.voided
                          ? "Anulado"
                          : g.outstanding && g.outstanding !== "0.00"
                            ? `Pendiente: ${bolivianos(g.outstanding)}`
                            : "Pagado"}
                      </p>
                      <p>
                        {g.category} · {displayDate(g.date)}
                      </p>
                      <small>
                        {modeName[g.disbursement]}
                        {g.receipt ? ` · Ref. ${g.receipt}` : ""}
                      </small>
                    </div>
                    <strong>{bolivianos(g.amount)}</strong>
                    {metadata.data?.canRecord && !g.voided && (
                      <Link
                        className="button button-outline"
                        to={`/gastos/${g.id}/corregir`}
                      >
                        Corregir gasto
                      </Link>
                    )}
                  </li>
                ))}
              </ul>
            )}
            <Pager
              page={page}
              size={24}
              count={list.data.items.length}
              total={list.data.total}
              change={setPage}
            />
          </>
        )}
        <p className="muted expense-note">
          El gasto cuenta en su fecha aunque esté pendiente de pago. Los
          registros se conservan para mantener el historial.
        </p>
      </section>
    </>
  );
}
export function ExpensesPage() {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  const allowed = ["VER_MARGENES_UTILIDAD", "VER_COSTOS_REALES"].every((p) =>
    session.activeBranch!.permissions.includes(p),
  );
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content expense-content">
        <nav aria-label="Administración y gastos">
          <Link to="/inicio">← Administración</Link>
          <Link to="/resumen">Resumen del negocio</Link>
          <Link to="/compras">Compras de insumos</Link>
        </nav>
        {allowed ? (
          <SelectedExpenses
            key={`${session.user.id}|${session.activeBranch.id}`}
            branch={session.activeBranch.id}
            user={session.user.id}
          />
        ) : (
          <p className="notice notice-error" role="alert">
            Tu usuario no tiene permiso para consultar los gastos de esta
            sucursal.
          </p>
        )}
      </main>
    </div>
  );
}
