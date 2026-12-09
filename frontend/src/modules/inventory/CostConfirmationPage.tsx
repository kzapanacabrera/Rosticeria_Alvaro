import { Combobox } from "../../shared/ui/Combobox";
import { useCallback, useState } from "react";
import client from "../../api/client";
import { WorkPage } from "../../shared/ui/WorkPage";
import { RecordedAction } from "../../shared/ui/RecordedAction";
import { Pending, ErrorNotice } from "../../shared/ui/Feedback";
import { useResource } from "../../shared/hooks/useResource";
import { businessToday, displayDate } from "../../shared/periods";
import { displayQuantity } from "../../shared/exact";
import "./stock.css";
interface PendingCost {
  kind: string;
  id: string;
  ingredientId: string;
  name: string;
  unit: string;
  quantity: string;
  date: string;
}
const names: Record<string, string> = {
  STOCK: "Existencias actuales",
  VENTA: "Consumo de una venta",
  MERMA: "Pérdida de inventario",
  AJUSTE: "Diferencia descontada",
  PRODUCCION: "Pérdida histórica",
  COMPRA: "Devolución de compra",
};
function Costs({ branch, user }: { branch: string; user: string }) {
  const [from, setFrom] = useState(businessToday()),
    [to, setTo] = useState(businessToday()),
    [selected, setSelected] = useState<PendingCost | null>(null),
    [cost, setCost] = useState(""),
    [reason, setReason] = useState("");
  const base = `/api/v1/stock/${branch}/costs`;
  const load = useCallback(
    async () =>
      (await client.get<PendingCost[]>(base, { params: { from, to } })).data,
    [base, from, to],
  );
  const resource = useResource(`${branch}|${from}|${to}`, load, true);
  return (
    <>
      <ErrorNotice error={resource.error ?? ""} />
      {resource.error && (
        <button className="button button-outline" onClick={resource.reload}>
          Actualizar costos
        </button>
      )}
      <p>
        Completa los costos con una factura, una compra o un cálculo comprobado.
        Confirmar el stock actual no cambia el costo de ventas anteriores: esas
        aparecen por separado para conservar su historial.
      </p>
      <div className="cost-period">
        <div className="field">
          <label htmlFor="cost-from">Desde</label>
          <input
            id="cost-from"
            type="date"
            required
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              setSelected(null);
            }}
          />
        </div>
        <div className="field">
          <label htmlFor="cost-to">Hasta</label>
          <input
            id="cost-to"
            type="date"
            required
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              setSelected(null);
            }}
          />
        </div>
      </div>
      {!resource.data ? (
        <Pending error={resource.error} retry={resource.reload} />
      ) : (
        <>
          <p>
            Las existencias actuales siempre se incluyen; el período filtra los
            consumos y pérdidas. Se muestran hasta 200 pendientes; al
            completarlos aparecerán los siguientes. También puedes reducir el
            período.
          </p>
          {resource.data.length === 0 && (
            <p role="status">No hay costos pendientes en este período.</p>
          )}
          <RecordedAction
            empty={resource.data.length === 0}
            key={`${from}|${to}`}
            ready={selected !== null}
            storageKey={`spiedo:costos:${user}:${branch}`}
            endpoint={base}
            recovery={`${base}/operations`}
            input={{
              kind: selected?.kind,
              targetId: selected?.id,
              ingredientId: selected?.ingredientId,
              unitCost: cost.trim().replace(",", "."),
              reason,
            }}
            saved={() => {
              setSelected(null);
              setCost("");
              setReason("");
              resource.reload();
            }}
            review={
              <>
                <p>
                  {selected?.name} · {names[selected?.kind ?? ""]}
                </p>
                <p>
                  {selected && displayQuantity(selected.quantity)}{" "}
                  {selected?.unit} · costo confirmado Bs {cost} por{" "}
                  {selected?.unit}
                </p>
                <p>{reason}</p>
                <p>
                  {selected?.kind === "STOCK"
                    ? "Se valorará el saldo actual; no se agregarán unidades."
                    : "Se complementará este costo histórico; no cambiarán las existencias ni el ticket."}
                </p>
              </>
            }
          >
            <legend>
              <h2>Completar un costo</h2>
            </legend>
            <div className="field">
              <label htmlFor="cost-target">¿Qué costo vas a completar?</label>
              <Combobox
                id="cost-target"
                required
                value={selected ? `${selected.kind}:${selected.id}` : ""}
                onChange={(value) => {
                  setSelected(
                    resource.data?.find(
                      (item) => `${item.kind}:${item.id}` === value,
                    ) ?? null,
                  );
                  setCost("");
                }}
                placeholder="Elige un pendiente"
                options={resource.data.map((item) => ({
                  value: `${item.kind}:${item.id}`,
                  label: `${names[item.kind]} · ${item.name} · ${displayQuantity(item.quantity)} ${item.unit} · ${displayDate(businessToday(new Date(item.date)))} · #${item.id}`,
                }))}
              />
            </div>
            <div className="field">
              <label htmlFor="cost-value">
                Costo confirmado por {selected?.unit ?? "unidad"} (Bs)
              </label>
              <input
                id="cost-value"
                required
                inputMode="decimal"
                maxLength={23}
                value={cost}
                onChange={(e) => setCost(e.target.value)}
              />
              <p>0 significa que confirmas que fue gratuito.</p>
            </div>
            <div className="field">
              <label htmlFor="cost-reason">
                Referencia que respalda el costo
              </label>
              <textarea
                id="cost-reason"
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
export function CostConfirmationPage() {
  return (
    <WorkPage
      title="Costos pendientes"
      permissions={["AJUSTAR_INVENTARIO", "VER_COSTOS_REALES"]}
    >
      {(branch, user) => <Costs key={branch} branch={branch} user={user} />}
    </WorkPage>
  );
}
