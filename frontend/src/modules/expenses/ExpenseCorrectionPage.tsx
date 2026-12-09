import { useCallback, useState } from "react";
import { Link, useParams } from "react-router-dom";
import client from "../../api/client";
import { useResource } from "../../shared/hooks/useResource";
import { WorkPage } from "../../shared/ui/WorkPage";
import { RecordedAction } from "../../shared/ui/RecordedAction";
import { Pending } from "../../shared/ui/Feedback";
import { bolivianos, cents } from "../../shared/exact";
import { Expense } from "./api";
function Correction({
  branch,
  user,
  id,
}: {
  branch: string;
  user: string;
  id: string;
}) {
  const base = `/api/v1/expenses/${branch}`;
  const load = useCallback(
    async () => (await client.get<Expense>(`${base}/${id}`)).data,
    [base, id],
  );
  const { data, error, reload } = useResource(`${branch}|${id}`, load);
  const [mode, setMode] = useState(""),
    [reason, setReason] = useState(""),
    [reference, setReference] = useState("");
  if (!data) return <Pending error={error} retry={reload} />;
  const paid = cents(data.paid ?? "0") > 0n,
    selected = paid ? mode || "CAJA" : "NINGUNO";
  return (
    <>
      <Link to="/gastos">← Volver a gastos</Link>
      <section className="counter-panel">
        <h2>{data.concept}</h2>
        <p>
          Importe original: {bolivianos(data.amount)} · Pagos registrados:{" "}
          {bolivianos(data.paid ?? "0")}
        </p>
        {data.voided && (
          <p className="notice">
            Este gasto está anulado. Su historial se conserva.
          </p>
        )}
      </section>
      <RecordedAction
        ready={!data.voided}
        storageKey={`spiedo:gasto-anular:${user}:${branch}`}
        endpoint={`${base}/${id}/void`}
        recovery={`${base}/void/operations`}
        input={{ mode: selected, reason, reference: reference || null }}
        saved={reload}
        review={
          <>
            <p>
              <strong>Anular el gasto #{id}</strong> · {data.concept}
            </p>
            <p>{reason}</p>
            <p>
              {paid
                ? `Dinero recuperado: ${bolivianos(data.paid ?? "0")} · ${selected === "CAJA" ? "en caja" : "fuera de caja"}`
                : "No tiene pagos registrados. No se moverá dinero."}
            </p>
            <p>
              El gasto original se conserva. La corrección aparece en el resumen
              del día de hoy.
            </p>
          </>
        }
      >
        <legend>
          <h2>Corregir un gasto registrado por error</h2>
        </legend>
        <p>
          Primero anula el registro incorrecto; después registra el gasto
          correcto. No anules un gasto real que sí se realizó.
        </p>
        {paid && (
          <>
            <p className="notice">
              Para anular este gasto debes haber recuperado todo el dinero
              pagado. Registrar la corrección no realiza una devolución
              bancaria.
            </p>
            <div className="field">
              <label htmlFor="void-mode">
                ¿Dónde recibiste el dinero recuperado?
              </label>
              <select
                id="void-mode"
                value={selected}
                onChange={(e) => setMode(e.target.value)}
              >
                <option value="CAJA">
                  En efectivo, dentro de la caja abierta
                </option>
                <option value="BANCO">En el banco o fuera de esta caja</option>
              </select>
            </div>
            <label className="check-field">
              <input type="checkbox" required />
              Confirmo que ya recuperé {bolivianos(data.paid ?? "0")}.
            </label>
          </>
        )}
        <div className="field">
          <label htmlFor="void-reason">Motivo de la corrección</label>
          <textarea
            id="void-reason"
            required
            maxLength={500}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="void-ref">
            Referencia del dinero recuperado{" "}
            {selected === "BANCO" ? "(obligatoria)" : "(opcional)"}
          </label>
          <input
            id="void-ref"
            required={selected === "BANCO"}
            maxLength={250}
            value={reference}
            onChange={(e) => setReference(e.target.value)}
          />
        </div>
      </RecordedAction>
    </>
  );
}
export function ExpenseCorrectionPage() {
  const { id = "" } = useParams();
  return (
    <WorkPage
      title="Corrección de gasto"
      permissions={[
        "VER_COSTOS_REALES",
        "VER_MARGENES_UTILIDAD",
        "AUTORIZAR_RETIRO",
      ]}
    >
      {(branch, user) => (
        <Correction
          key={`${branch}|${id}`}
          branch={branch}
          user={user}
          id={id}
        />
      )}
    </WorkPage>
  );
}
