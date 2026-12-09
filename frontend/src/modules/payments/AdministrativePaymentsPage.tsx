import {
  PaymentEvidence,
  ReceiptDownload,
  moneyOrigins,
  originMessage,
} from "./PaymentEvidence";
import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import client from "../../api/client";
import { WorkPage } from "../../shared/ui/WorkPage";
import { RecordedAction } from "../../shared/ui/RecordedAction";
import { Pending, Pager } from "../../shared/ui/Feedback";
import { PeriodPicker } from "../../shared/ui/PeriodPicker";
import { displayDate, presetPeriod, Period } from "../../shared/periods";
import { useResource } from "../../shared/hooks/useResource";
import { bolivianos } from "../../shared/exact";
import "../counter/counter.css";
import "./payments.css";
interface Payable {
  kind: string;
  id: string;
  name: string;
  date: string;
  total: string;
  paid: string;
  pending: string;
}
interface PaymentPage {
  items: Payable[];
  total: string;
}
interface History {
  items: {
    id: string;
    type: string;
    amount: string;
    concept: string;
    beneficiary: string | null;
    date: string;
    origin: string | null;
    receiptId: string | null;
    awaitingOpening: boolean;
  }[];
  total: string;
}
interface Summary {
  purchasePaid: string;
  expensePaid: string;
  withdrawals: string;
  advances: string;
  extraIncome: string;
  purchasesWithoutPayments: string;
  pendingExpenses: string;
}
const base = (branch: string) => `/api/v1/payments/administration/${branch}`;
const names: Record<string, string> = {
  PURCHASE: "Pago de compra",
  EXPENSE: "Pago de gasto pendiente",
  WITHDRAWAL: "Retiro del dueño",
  ADVANCE: "Adelanto de dinero",
  EXTRA: "Entrada adicional a caja",
};
const movements: Record<string, string> = {
  REVERSION_PAGO_CAJA: "Pago anulado: recuperación o corrección de efectivo",
  REVERSION_PAGO_BANCO: "Pago anulado: recuperación fuera de caja",
  REVERSION_PAGO_REGISTRO: "Pago anulado: corrección del registro",
  REINTEGRO_PROVEEDOR_CAJA: "Efectivo recuperado de una compra",
  REINTEGRO_PROVEEDOR_BANCO: "Dinero de compra recuperado fuera de caja",
  REINTEGRO_PROVEEDOR_REGISTRO: "Reintegro de compra ya contabilizado",
  RECUPERACION_CAJA: "Efectivo recuperado de gasto anulado",
  PAGO_PROVEEDOR_BANCO: "Pago externo de compra",
  GASTO_BANCO: "Gasto pagado fuera de caja",
  RECUPERACION_BANCO: "Dinero de gasto recuperado fuera de caja",
  INGRESO_EXTRA: "Entrada adicional",
  EGRESO_GASTO_MENOR: "Gasto pagado",
  EGRESO_ADELANTO: "Adelanto",
  RETIRO_PROPIETARIO: "Retiro del dueño",
  PAGO_PROVEEDOR: "Pago de compra",
};
export function TreasurySummary({
  branch,
  period,
}: {
  branch: string;
  period: Period;
}) {
  const load = useCallback(
    async () =>
      (await client.get<Summary>(`${base(branch)}/summary`, { params: period }))
        .data,
    [branch, period],
  );
  const { data, error, reload } = useResource(
    `${branch}|${period.from}|${period.to}`,
    load,
  );
  if (!data) return <Pending error={error} retry={reload} />;
  return (
    <section className="counter-panel">
      <h2>Dinero pagado y retirado</h2>
      <Link className="button button-outline" to="/pagos/correcciones">
        Corregir pagos y registrar reintegros
      </Link>
      <div className="payment-summary">
        {[
          ["Pagos de compras", data.purchasePaid],
          ["Pagos de gastos pendientes", data.expensePaid],
          ["Retiros del dueño", data.withdrawals],
          ["Adelantos", data.advances],
          ["Entradas adicionales", data.extraIncome],
        ].map(([label, value]) => (
          <div key={label}>
            <span>{label}</span>
            <strong>{bolivianos(value)}</strong>
          </div>
        ))}
      </div>
      <p>
        Pagos y retiros del período elegido. Los retiros, adelantos y entradas
        adicionales no se cuentan como ventas ni como ganancia.
      </p>
      <p>
        Ahora: {bolivianos(data.purchasesWithoutPayments)} pendientes de compras
        y {bolivianos(data.pendingExpenses)} en gastos pendientes.
      </p>
      <Link className="button button-outline" to="/pagos">
        Administrar pagos y caja
      </Link>
    </section>
  );
}
function SelectedPayments({
  branch,
  user,
  canWrite,
}: {
  branch: string;
  user: string;
  canWrite: boolean;
}) {
  const [uploading, setUploading] = useState(false);
  const [page, setPage] = useState(0),
    [historyPage, setHistoryPage] = useState(0),
    [period, setPeriod] = useState(() => presetPeriod("month")),
    [kind, setKind] = useState("PURCHASE"),
    [target, setTarget] = useState<Payable | null>(null),
    [mode, setMode] = useState("CASH_BOX"),
    [amount, setAmount] = useState(""),
    [reason, setReason] = useState(""),
    [reference, setReference] = useState("Efectivo"),
    [receiptId, setReceiptId] = useState(""),
    [receiptName, setReceiptName] = useState(""),
    [beneficiary, setBeneficiary] = useState("");
  const load = useCallback(
    async () =>
      (
        await client.get<PaymentPage>(`${base(branch)}/pending`, {
          params: { page },
        })
      ).data,
    [branch, page],
  );
  const pending = useResource(`${branch}|${page}`, load);
  const historyLoad = useCallback(
    async () =>
      (
        await client.get<History>(`${base(branch)}/history`, {
          params: { ...period, page: historyPage },
        })
      ).data,
    [branch, period, historyPage],
  );
  const history = useResource(
    `${branch}|${period.from}|${period.to}|${historyPage}`,
    historyLoad,
  );
  const [revision, setRevision] = useState(0);
  const payment = kind === "PURCHASE" || kind === "EXPENSE";
  return (
    <>
      <p>
        Registra dinero entregado o recibido. Para pagos bancarios, primero
        realiza el pago en tu banco y luego registra aquí su referencia.
      </p>
      <section className="counter-panel">
        <h2>Compras y gastos por pagar o registrar</h2>
        <p className="notice">
          Una compra recibida suma inventario. No descuenta efectivo hasta
          registrar su pago. Si ya pagaste fuera del sistema, registra ese pago
          con su referencia y evita volver a entregar dinero.
        </p>
        {!pending.data ? (
          <Pending error={pending.error} retry={pending.reload} />
        ) : (
          <>
            {pending.data.items.length === 0 ? (
              <p>No hay importes pendientes de registrar.</p>
            ) : (
              <ul className="admin-records">
                {pending.data.items.map((p) => (
                  <li key={`${p.kind}|${p.id}`}>
                    <div>
                      <strong>{p.name}</strong>
                      <p>
                        {p.kind === "PURCHASE" ? "Compra" : "Gasto"} #{p.id} ·{" "}
                        {displayDate(p.date)} · Falta registrar{" "}
                        {bolivianos(p.pending)}
                      </p>
                      <small>
                        Total {bolivianos(p.total)} · Pagos registrados{" "}
                        {bolivianos(p.paid)}
                      </small>
                    </div>
                    {canWrite && (
                      <button
                        className="button button-outline"
                        onClick={() => {
                          setTarget(p);
                          setKind(p.kind);
                          setAmount(p.pending);
                          setReason(
                            `${p.kind === "PURCHASE" ? "Pago de compra" : "Pago de gasto"} #${p.id}: ${p.name}`,
                          );
                          document
                            .getElementById("payment-form")
                            ?.scrollIntoView({
                              behavior: "smooth",
                              block: "start",
                            });
                        }}
                      >
                        Registrar pago
                      </button>
                    )}
                  </li>
                ))}
              </ul>
            )}
            <Pager
              page={page}
              size={24}
              count={pending.data.items.length}
              total={pending.data.total}
              change={setPage}
            />
          </>
        )}
      </section>
      {canWrite && (
        <div id="payment-form">
          <RecordedAction
            ready={!uploading && (!payment || Boolean(target))}
            storageKey={`spiedo:tesoreria:${user}:${branch}`}
            endpoint={base(branch)}
            recovery={`${base(branch)}/operations`}
            input={{
              kind,
              targetId: payment ? (target?.id ?? null) : null,
              amount: amount.trim().replace(",", "."),
              mode: payment ? mode : "CAJA",
              reason,
              reference: reference || null,
              ...(receiptId ? { receiptId } : {}),
              beneficiary: beneficiary || null,
            }}
            saved={() => {
              pending.reload();
              history.reload();
              setRevision((x) => x + 1);
              setAmount("");
              setReference(mode.startsWith("CASH_") ? "Efectivo" : "");
              setReceiptId("");
              setReceiptName("");
            }}
            review={
              <>
                <p>
                  <strong>
                    {names[kind]} ·{" "}
                    {bolivianos(amount.trim().replace(",", "."))}
                  </strong>
                </p>
                <p>{reason}</p>
                <p>
                  {payment
                    ? originMessage(mode)
                    : "Se registrará el movimiento en la caja abierta."}
                </p>
                {beneficiary && <p>Recibe: {beneficiary}</p>}
              </>
            }
          >
            <legend>
              <h2>Registrar dinero</h2>
            </legend>
            <div className="field">
              <label htmlFor="payment-kind">Tipo de movimiento</label>
              <select
                id="payment-kind"
                value={kind}
                onChange={(e) => {
                  setKind(e.target.value);
                  setTarget(null);
                }}
              >
                {Object.entries(names).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </div>
            {payment && (
              <>
                <p>
                  {target
                    ? `${target.name} · Documento #${target.id}`
                    : "Selecciona primero un documento de la lista de arriba."}
                </p>
                <div className="field">
                  <label htmlFor="payment-mode">
                    ¿De dónde salió el dinero?
                  </label>
                  <select
                    id="payment-mode"
                    value={mode}
                    onChange={(e) => {
                      setMode(e.target.value);
                      if (!reference || reference === "Efectivo")
                        setReference(
                          e.target.value.startsWith("CASH_") ? "Efectivo" : "",
                        );
                    }}
                  >
                    {Object.entries(moneyOrigins).map(([value, label]) => (
                      <option key={value} value={value}>
                        {label}
                      </option>
                    ))}
                  </select>
                </div>
              </>
            )}
            <div className="field">
              <label htmlFor="payment-amount">Importe (Bs)</label>
              <input
                id="payment-amount"
                required
                inputMode="decimal"
                maxLength={13}
                value={amount}
                onChange={(e) => setAmount(e.target.value)}
              />
            </div>
            <div className="field">
              <label htmlFor="payment-reason">Concepto o motivo</label>
              <textarea
                id="payment-reason"
                required
                maxLength={500}
                value={reason}
                onChange={(e) => setReason(e.target.value)}
              />
            </div>
            {(kind === "ADVANCE" || kind === "WITHDRAWAL") && (
              <div className="field">
                <label htmlFor="payment-person">¿Quién recibe el dinero?</label>
                <input
                  id="payment-person"
                  required
                  maxLength={150}
                  value={beneficiary}
                  onChange={(e) => setBeneficiary(e.target.value)}
                />
              </div>
            )}
            <div className="field">
              <label htmlFor="payment-reference">
                Referencia o comprobante{" "}
                {payment && mode.startsWith("BANK_") && !receiptId
                  ? "(obligatorio si no adjuntas comprobante)"
                  : "(opcional)"}
              </label>
              <input
                id="payment-reference"
                required={payment && mode.startsWith("BANK_") && !receiptId}
                maxLength={250}
                value={reference}
                onChange={(e) => setReference(e.target.value)}
              />
            </div>
            <PaymentEvidence
              onBusy={setUploading}
              branch={branch}
              id={receiptId}
              name={receiptName}
              change={(id, name) => {
                setReceiptId(id);
                setReceiptName(name);
              }}
            />
          </RecordedAction>
        </div>
      )}
      <PeriodPicker
        value={period}
        onChange={(p) => {
          setPeriod(p);
          setHistoryPage(0);
        }}
      />
      <TreasurySummary key={revision} branch={branch} period={period} />
      <section className="counter-panel">
        <h2>Historial de dinero registrado</h2>
        {!history.data ? (
          <Pending error={history.error} retry={history.reload} />
        ) : (
          <>
            {history.data.items.length === 0 ? (
              <p>No hay movimientos registrados en estas fechas.</p>
            ) : (
              <ul className="admin-records">
                {history.data.items.map((m) => (
                  <li key={`${m.type}|${m.id}`}>
                    <div>
                      <strong>
                        {m.origin && m.type === "PAGO_PROVEEDOR_BANCO"
                          ? "Pago de compra"
                          : m.origin && m.type === "GASTO_BANCO"
                            ? "Pago de gasto"
                            : (movements[m.type] ?? m.type)}{" "}
                        · {bolivianos(m.amount)}
                      </strong>
                      <p>
                        {m.concept}
                        {m.beneficiary ? ` · Recibe: ${m.beneficiary}` : ""}
                      </p>
                      {m.origin && (
                        <p>Origen: {moneyOrigins[m.origin] ?? m.origin}</p>
                      )}
                      {m.awaitingOpening && (
                        <p className="notice">
                          Pendiente de vincular a la caja de su día. No se
                          aplicará a otro día automáticamente.
                        </p>
                      )}
                      {m.receiptId && (
                        <ReceiptDownload branch={branch} id={m.receiptId} />
                      )}
                    </div>
                  </li>
                ))}
              </ul>
            )}
            <Pager
              page={historyPage}
              size={24}
              count={history.data.items.length}
              total={history.data.total}
              change={setHistoryPage}
            />
          </>
        )}
      </section>
    </>
  );
}
export function AdministrativePaymentsPage() {
  return (
    <WorkPage
      title="Pagos y movimientos de caja"
      permissions={["VER_COSTOS_REALES", "VER_MARGENES_UTILIDAD"]}
    >
      {(branch, user) => (
        <PaymentAccess key={branch} branch={branch} user={user} />
      )}
    </WorkPage>
  );
}
import { useAuth } from "../identity";
function PaymentAccess(props: { branch: string; user: string }) {
  const { session } = useAuth();
  return (
    <SelectedPayments
      {...props}
      canWrite={Boolean(
        session?.activeBranch?.permissions.includes("AUTORIZAR_RETIRO"),
      )}
    />
  );
}
