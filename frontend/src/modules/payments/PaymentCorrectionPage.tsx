import {
  PaymentEvidence,
  moneyOrigins,
  moneyOriginLabel,
  originMessage,
} from "./PaymentEvidence";
import { loadAllChunks } from "../../shared/loadAllPages";
import { Combobox } from "../../shared/ui/Combobox";
import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import client from "../../api/client";
import { WorkPage } from "../../shared/ui/WorkPage";
import { RecordedAction } from "../../shared/ui/RecordedAction";
import { Pending, ErrorNotice } from "../../shared/ui/Feedback";
import { PeriodPicker } from "../../shared/ui/PeriodPicker";
import { presetPeriod, businessToday, displayDate } from "../../shared/periods";
import { useResource } from "../../shared/hooks/useResource";
import { bolivianos } from "../../shared/exact";
import "./payments.css";
interface Payment {
  id: string;
  kind: string;
  targetId: string;
  name: string;
  amount: string;
  mode: string;
  origin?: string | null;
  reference: string | null;
  date: string;
  reversed: boolean;
}
interface Credit {
  id: string;
  purchaseLabel: string;
  credit: string;
}
interface Recovery {
  id: string;
  kind: string;
  targetId: string;
  amount: string;
  mode: string;
  reason: string;
  reference: string | null;
  date: string;
}
function Corrections({ branch, user }: { branch: string; user: string }) {
  const base = `/api/v1/payments/administration/${branch}/corrections`;
  const [period, setPeriod] = useState(() => presetPeriod("today")),
    [page, setPage] = useState(0),
    [historyPage, setHistoryPage] = useState(0),
    [kind, setKind] = useState("REVERSE"),
    [target, setTarget] = useState(""),
    [amount, setAmount] = useState(""),
    [mode, setMode] = useState("CASH_BOX"),
    [reason, setReason] = useState(""),
    [reference, setReference] = useState("");
  const load = useCallback(
    async () =>
      Promise.all([
        loadAllChunks(
          async (page) =>
            (
              await client.get<Payment[]>(`${base}/payments`, {
                params: { ...period, page },
              })
            ).data,
          24,
        ),
        (await client.get<Credit[]>(`${base}/credits`)).data,
        (
          await client.get<Recovery[]>(`${base}/history`, {
            params: { ...period, page: historyPage },
          })
        ).data,
      ]),
    [base, period, historyPage],
  );
  const [uploading, setUploading] = useState(false);
  const [receiptId, setReceiptId] = useState(""),
    [receiptName, setReceiptName] = useState("");
  const r = useResource(
    `${branch}|${period.from}|${period.to}|${historyPage}`,
    load,
    true,
  );
  if (!r.data) return <Pending error={r.error} retry={r.reload} />;
  const [allPayments, credits, history] = r.data;
  const payments = allPayments.slice(page * 24, (page + 1) * 24);
  const selected = allPayments.find((x) => x.id === target),
    credit = credits.find((x) => x.id === target);
  return (
    <>
      <ErrorNotice error={r.error ?? ""} />
      {r.error && (
        <button className="button button-outline" onClick={r.reload}>
          Actualizar datos
        </button>
      )}
      <Link to="/pagos">← Pagos y caja</Link>
      <PeriodPicker
        value={period}
        onChange={(p) => {
          setPeriod(p);
          setPage(0);
          setHistoryPage(0);
          setTarget("");
        }}
      />
      <p>
        Conserva el pago original y registra por qué se corrige. Para cambiar un
        importe o medio, anula el pago equivocado y registra uno nuevo en Pagos
        y caja. No se hacen transferencias bancarias desde aquí.
      </p>
      <RecordedAction
        storageKey={`spiedo:pago-correccion:${user}:${branch}`}
        endpoint={base}
        recovery={`${base}/operations`}
        ready={
          !uploading &&
          (kind === "REVERSE" ? !!selected && !selected.reversed : !!credit)
        }
        input={{
          kind,
          targetId: target,
          amount: kind === "REFUND" ? amount.trim().replace(",", ".") : null,
          mode,
          reason,
          reference: reference.trim() || null,
          ...(receiptId ? { receiptId } : {}),
        }}
        saved={() => {
          r.reload();
          setTarget("");
          setAmount("");
          setReason("");
          setReference("");
          setReceiptId("");
          setReceiptName("");
        }}
        review={
          <>
            <p>
              <strong>
                {kind === "REVERSE"
                  ? "Anular pago administrativo"
                  : "Registrar dinero recuperado de una compra"}
              </strong>
            </p>
            <p>
              {kind === "REVERSE" ? selected?.name : credit?.purchaseLabel} ·{" "}
              {kind === "REVERSE"
                ? bolivianos(selected?.amount ?? "0")
                : bolivianos(amount.replace(",", "."))}
            </p>
            <p>
              {mode.startsWith("CASH_") || mode.startsWith("BANK_")
                ? originMessage(mode)
                : mode === "CAJA"
                  ? "Este efectivo entra ahora en la caja abierta."
                  : mode === "BANCO"
                    ? "El dinero ya se recuperó fuera de caja; queda registrada su referencia."
                    : "Solo se corrige el registro. No se agregará dinero al turno actual ni se reabrirá un cierre anterior."}
            </p>
            <p>
              {reason} · {reference}
            </p>
          </>
        }
      >
        <legend>
          <h2>Corrección de pagos</h2>
        </legend>
        <div className="field">
          <label htmlFor="payment-correction-kind">¿Qué vas a registrar?</label>
          <select
            id="payment-correction-kind"
            value={kind}
            onChange={(e) => {
              setKind(e.target.value);
              setTarget("");
            }}
          >
            <option value="REVERSE">
              Anular un pago de compra o gasto pendiente
            </option>
            <option value="REFUND">
              Recibimos dinero de una compra con saldo a favor
            </option>
          </select>
        </div>
        <div className="field">
          <label htmlFor="payment-correction-target">
            {kind === "REVERSE"
              ? "Pago registrado en el período"
              : "Compra con saldo a favor"}
          </label>
          <Combobox
            id="payment-correction-target"
            required
            value={target}
            onChange={setTarget}
            placeholder="Elige un documento"
            options={
              kind === "REVERSE"
                ? allPayments
                    .filter((item) => !item.reversed)
                    .map((item) => ({
                      value: item.id,
                      label: `Pago #${item.id} · ${item.name} · ${bolivianos(item.amount)} · ${item.mode} · ${displayDate(businessToday(new Date(item.date)))}`,
                    }))
                : credits.map((item) => ({
                    value: item.id,
                    label: `${item.purchaseLabel} · a favor ${bolivianos(item.credit)}`,
                  }))
            }
          />
        </div>
        {kind === "REVERSE" && (
          <div className="form-actions">
            <button
              type="button"
              className="button button-outline"
              disabled={page === 0}
              onClick={() => {
                setPage(page - 1);
              }}
            >
              Pagos anteriores
            </button>
            <span>Página {page + 1}</span>
            <button
              type="button"
              className="button button-outline"
              disabled={(page + 1) * 24 >= allPayments.length}
              onClick={() => {
                setPage(page + 1);
              }}
            >
              Más pagos
            </button>
          </div>
        )}
        {kind === "REFUND" && (
          <div className="field">
            <label htmlFor="purchase-refund-amount">
              Importe que realmente recibiste (Bs)
            </label>
            <input
              id="purchase-refund-amount"
              required
              inputMode="decimal"
              maxLength={13}
              value={amount}
              onChange={(e) => setAmount(e.target.value)}
            />
          </div>
        )}
        <div className="field">
          <label htmlFor="payment-correction-mode">
            ¿Cómo se refleja el dinero?
          </label>
          <select
            id="payment-correction-mode"
            value={mode}
            onChange={(e) => setMode(e.target.value)}
          >
            {Object.entries(moneyOrigins).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
            <option value="REGISTRO">
              Solo corregir registro ya contabilizado
            </option>
          </select>
          <p>
            Usa «Solo corregir registro» cuando el pago nunca ocurrió o cuando
            el efectivo recuperado ya estaba incluido en el conteo de apertura
            de hoy. No lo vuelvas a sumar. Los cierres anteriores se conservan.
          </p>
        </div>
        <div className="field">
          <label htmlFor="payment-correction-reason">
            Motivo y comprobación de la corrección
          </label>
          <textarea
            id="payment-correction-reason"
            required
            maxLength={500}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="payment-correction-reference">
            Referencia {mode === "CAJA" ? "(opcional)" : "obligatoria"}
          </label>
          <input
            id="payment-correction-reference"
            required={
              mode !== "CAJA" && !mode.startsWith("CASH_") && !receiptId
            }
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
      <section>
        <h2>Pagos originales del período</h2>
        {payments.length === 0 ? (
          <p>No hay pagos en esta página.</p>
        ) : (
          payments.map((x) => (
            <article key={x.id} className="counter-panel">
              <h3>
                Pago #{x.id} · {x.name}
              </h3>
              <p>
                {bolivianos(x.amount)} ·{" "}
                {moneyOriginLabel(
                  x.mode,
                  "origin" in x ? (x.origin as string | null) : null,
                )}{" "}
                · {displayDate(businessToday(new Date(x.date)))} ·{" "}
                {x.reversed ? "Anulado con historial" : "Vigente"}
              </p>
              {x.kind === "PURCHASE" && (
                <Link to={`/compras/${x.targetId}/corregir`}>
                  Ver compra y correcciones
                </Link>
              )}
            </article>
          ))
        )}
      </section>
      <section>
        <h2>Historial de anulaciones y reintegros</h2>
        {history.length === 0 ? (
          <p>No hay recuperaciones en esta página.</p>
        ) : (
          history.map((x) => (
            <article className="counter-panel" key={`${x.kind}:${x.id}`}>
              <h3>
                {x.kind === "REVERSE" ? "Pago anulado" : "Reintegro de compra"}{" "}
                #{x.targetId}
              </h3>
              <p>
                {bolivianos(x.amount)} ·{" "}
                {moneyOriginLabel(
                  x.mode,
                  "origin" in x ? (x.origin as string | null) : null,
                )}{" "}
                · {displayDate(businessToday(new Date(x.date)))}
              </p>
              <p>
                {x.reason} {x.reference ? `· ${x.reference}` : ""}
              </p>
            </article>
          ))
        )}
        <div className="form-actions">
          <button
            className="button button-outline"
            disabled={historyPage === 0}
            onClick={() => setHistoryPage(historyPage - 1)}
          >
            Historial anterior
          </button>
          <span>Página {historyPage + 1}</span>
          <button
            className="button button-outline"
            disabled={history.length < 24}
            onClick={() => setHistoryPage(historyPage + 1)}
          >
            Más historial
          </button>
        </div>
      </section>
    </>
  );
}
export function PaymentCorrectionPage() {
  return (
    <WorkPage
      title="Corregir pagos y registrar reintegros"
      permissions={[
        "VER_COSTOS_REALES",
        "VER_MARGENES_UTILIDAD",
        "AUTORIZAR_RETIRO",
      ]}
    >
      {(branch, user) => (
        <Corrections key={branch} branch={branch} user={user} />
      )}
    </WorkPage>
  );
}
