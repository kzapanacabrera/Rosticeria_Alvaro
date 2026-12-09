import { Combobox } from "../../shared/ui/Combobox";
import { useCallback, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import client from "../../api/client";
import { useResource } from "../../shared/hooks/useResource";
import { WorkPage } from "../../shared/ui/WorkPage";
import { RecordedAction } from "../../shared/ui/RecordedAction";
import { Pager, Pending } from "../../shared/ui/Feedback";
import { PeriodPicker } from "../../shared/ui/PeriodPicker";
import { presetPeriod } from "../../shared/periods";
import { bolivianos, displayQuantity } from "../../shared/exact";
import "./counter.css";
interface Sale {
  id: string;
  number: string;
  state: string;
  date: string;
  total: string;
  refunded: string;
}
interface Payment {
  id: string;
  method: string;
  group: string;
  paid: string;
  refunded: string;
}
interface Detail {
  sale: Sale;
  payments: Payment[];
  lines: { name: string; quantity: string }[];
  refunds: {
    id: string;
    amount: string;
    method: string;
    reason: string;
    reference: string | null;
    date: string;
  }[];
  canCancel: boolean;
}
const base = (branch: string) => `/api/v1/sales/management/${branch}`;
function SaleList({ branch }: { branch: string }) {
  const [period, setPeriod] = useState(() => presetPeriod("today")),
    [page, setPage] = useState(0);
  const load = useCallback(
    async () =>
      (
        await client.get<{ items: Sale[]; total: string }>(base(branch), {
          params: { ...period, page },
        })
      ).data,
    [branch, period, page],
  );
  const { data, error, reload } = useResource(
    `${branch}|${period.from}|${period.to}|${page}`,
    load,
  );
  return (
    <>
      <p>
        Abre una venta para revisar sus cobros, registrar una devolución o
        anularla.
      </p>
      <PeriodPicker
        value={period}
        onChange={(p) => {
          setPeriod(p);
          setPage(0);
        }}
      />
      {!data ? (
        <Pending error={error} retry={reload} />
      ) : (
        <section className="counter-panel">
          <h2>Ventas del período</h2>
          {data.items.length === 0 ? (
            <p>No hay ventas en estas fechas.</p>
          ) : (
            <ul className="admin-records">
              {data.items.map((s) => (
                <li key={s.id}>
                  <div>
                    <strong>{s.number}</strong>
                    <p>
                      {s.state === "CANCELADA" ? "Anulada" : "Registrada"} ·{" "}
                      {bolivianos(s.total)} · Devuelto: {bolivianos(s.refunded)}
                    </p>
                  </div>
                  <Link
                    className="button button-outline"
                    to={`/ventas/${s.id}`}
                  >
                    Revisar venta
                  </Link>
                </li>
              ))}
            </ul>
          )}
          <Pager
            page={page}
            size={24}
            count={data.items.length}
            total={data.total}
            change={setPage}
          />
        </section>
      )}
    </>
  );
}
function SaleDetail({
  branch,
  user,
  id,
}: {
  branch: string;
  user: string;
  id: string;
}) {
  const navigate = useNavigate();
  const load = useCallback(
    async () => (await client.get<Detail>(`${base(branch)}/${id}`)).data,
    [branch, id],
  );
  const { data, error, reload } = useResource(`${branch}|${id}`, load);
  const [action, setAction] = useState("REFUND"),
    [payment, setPayment] = useState(""),
    [amount, setAmount] = useState(""),
    [reason, setReason] = useState(""),
    [references, setReferences] = useState<Record<string, string>>({});
  const normalized = amount.trim().replace(",", ".");
  return (
    <>
      <Link to="/ventas">← Buscar otra venta</Link>
      {!data ? (
        <Pending error={error} retry={reload} />
      ) : (
        <>
          <section className="counter-panel">
            <h2>{data.sale.number}</h2>
            <p>
              {data.sale.state === "CANCELADA"
                ? "Venta anulada"
                : "Venta registrada"}{" "}
              · Total {bolivianos(data.sale.total)} · Devuelto{" "}
              {bolivianos(data.sale.refunded)}
            </p>
            <ul>
              {data.lines.map((l, n) => (
                <li key={n}>
                  {displayQuantity(l.quantity)} × {l.name}
                </li>
              ))}
            </ul>
            <h3>Devoluciones registradas</h3>
            {data.refunds.length === 0 ? (
              <p>No tiene devoluciones.</p>
            ) : (
              data.refunds.map((r) => (
                <p key={r.id}>
                  {r.method}: {bolivianos(r.amount)} · {r.reason}
                  {r.reference ? ` · ${r.reference}` : ""}
                </p>
              ))
            )}
          </section>
          <RecordedAction
            ready={
              data.sale.state !== "CANCELADA" &&
              (action === "CANCEL" || Boolean(payment))
            }
            storageKey={`spiedo:venta:${user}:${branch}`}
            endpoint={`${base(branch)}/${id}`}
            recovery={`${base(branch)}/operations`}
            input={{
              action,
              paymentId: payment || null,
              amount: action === "REFUND" ? normalized : null,
              reason,
              references,
            }}
            saved={(r) => {
              reload();
              if (r.id !== id) navigate(`/ventas/${r.id}`);
            }}
            review={
              <>
                <p>
                  <strong>
                    {action === "CANCEL"
                      ? "Anular toda la venta y devolver lo que quede cobrado"
                      : "Devolver " + bolivianos(normalized)}
                  </strong>{" "}
                  · {data.sale.number}
                </p>
                <p>{reason}</p>
                <p>
                  La comida preparada queda consumida. La anulación registra su
                  pérdida; no regresa a existencias.
                </p>
              </>
            }
          >
            <legend>
              <h2>Devolución o anulación</h2>
            </legend>
            <p className="notice">
              Para QR o tarjeta: realiza primero la devolución desde tu banco y
              anota su referencia. Esta pantalla registra el movimiento; no
              envía dinero al banco.
            </p>
            <div className="field">
              <label htmlFor="sale-action">¿Qué necesitas hacer?</label>
              <select
                id="sale-action"
                value={action}
                onChange={(e) => setAction(e.target.value)}
              >
                <option value="REFUND">Devolver parte de un cobro</option>
                {data.canCancel && (
                  <option value="CANCEL">Anular la venta completa</option>
                )}
              </select>
            </div>
            {action === "REFUND" && (
              <>
                <div className="field">
                  <label htmlFor="sale-payment">Cobro original</label>
                  <Combobox
                    id="sale-payment"
                    required
                    value={payment}
                    onChange={setPayment}
                    placeholder="Elige un cobro"
                    options={data.payments.map((item) => ({
                      value: item.id,
                      label: `${item.method} · Cobrado ${bolivianos(item.paid)} · Devuelto ${bolivianos(item.refunded)}`,
                    }))}
                  />
                </div>
                <div className="field">
                  <label htmlFor="refund-amount">Importe a devolver (Bs)</label>
                  <input
                    id="refund-amount"
                    inputMode="decimal"
                    required
                    value={amount}
                    onChange={(e) => setAmount(e.target.value)}
                    maxLength={13}
                  />
                </div>
              </>
            )}
            {data.payments
              .filter(
                (p) =>
                  p.group !== "EFECTIVO" &&
                  (action === "CANCEL" || p.id === payment),
              )
              .map((p) => (
                <div className="field" key={p.id}>
                  <label htmlFor={`reference-${p.id}`}>
                    Referencia de devolución por {p.method}
                  </label>
                  <input
                    id={`reference-${p.id}`}
                    maxLength={120}
                    value={references[p.id] ?? ""}
                    onChange={(e) =>
                      setReferences({ ...references, [p.id]: e.target.value })
                    }
                  />
                </div>
              ))}
            <div className="field">
              <label htmlFor="refund-reason">Motivo</label>
              <textarea
                id="refund-reason"
                required
                maxLength={500}
                value={reason}
                onChange={(e) => setReason(e.target.value)}
              />
            </div>
          </RecordedAction>
        </>
      )}
    </>
  );
}
export function SaleManagementPage() {
  const { id } = useParams();
  return (
    <WorkPage
      title="Ventas y devoluciones"
      permissions={["AUTORIZAR_DEVOLUCION"]}
    >
      {(branch, user) =>
        id ? (
          <SaleDetail
            key={`${branch}|${id}`}
            branch={branch}
            user={user}
            id={id}
          />
        ) : (
          <SaleList key={branch} branch={branch} />
        )
      }
    </WorkPage>
  );
}
