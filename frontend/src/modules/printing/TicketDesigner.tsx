import { useCallback, useState, FormEvent } from "react";
import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { useResource } from "../../shared/hooks/useResource";
import { Pending } from "../../shared/ui/Feedback";
import { message } from "../../shared/requestMessage";
import type { Receipt } from "../counter/types";
import { TicketView, TicketStyle } from "./TicketView";
import "./printing.css";
interface Config {
  style: TicketStyle;
  revision: string;
}
export interface BusinessPreview {
  businessName: string;
  branchName: string;
  branchAddress: string;
  phone: string | null;
}
function Editor({
  branch,
  initial,
  business,
}: {
  branch: string;
  initial: Config;
  business: BusinessPreview;
}) {
  const [config, setConfig] = useState(initial),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [done, setDone] = useState(false);
  const style = config.style;
  const update = (key: keyof TicketStyle, value: string | boolean) => {
    setConfig({ ...config, style: { ...style, [key]: value } });
    setDone(false);
  };
  const ticket: Receipt = {
    operationId: "ejemplo",
    orderId: "0",
    branchId: branch,
    businessName: business.businessName,
    branchName: business.branchName,
    address: business.branchAddress,
    number: "SP-261206-1",
    issuedAt: "2026-12-06T16:30:00Z",
    modality: "PARA_LLEVAR",
    lines: [
      {
        productId: "1",
        name: "1/4 pollo con guarnición",
        quantity: 2,
        unitPrice: "25.00",
        total: "50.00",
        recipeId: "1",
      },
      {
        productId: "2",
        name: "Refresco",
        quantity: 1,
        unitPrice: "8.00",
        total: "8.00",
        recipeId: "2",
      },
    ],
    total: "58.00",
    paymentMethod: "Efectivo",
    received: "100.00",
    change: "42.00",
    copy: false,
    style: { ...style, phone: business.phone },
  };
  async function save(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    setBusy(true);
    setError("");
    setDone(false);
    try {
      setConfig(
        (
          await client.put<Config>(
            `/api/v1/admin/business/${branch}/ticket`,
            config,
            { headers: await csrfHeaders() },
          )
        ).data,
      );
      setDone(true);
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="ticket-designer">
      <div>
        <h2>Cómo se verá tu ticket</h2>
        <p>
          Cambia los textos y mira el resultado al lado. Guarda para aplicarlo a
          las próximas ventas.
        </p>
        <form onSubmit={(e) => void save(e)}>
          <fieldset disabled={busy}>
            <legend>Diseño del comprobante</legend>
            {(
              [
                { key: "title", label: "Título del ticket", max: 80 },
                {
                  key: "welcome",
                  label: "Mensaje de bienvenida (opcional)",
                  max: 160,
                },
                { key: "footer", label: "Mensaje de despedida", max: 400 },
                {
                  key: "extra",
                  label: "Información adicional o palabras clave",
                  max: 400,
                },
              ] as const
            ).map((f) => (
              <div className="field" key={f.key}>
                <label htmlFor={`design-${f.key}`}>{f.label}</label>
                <textarea
                  id={`design-${f.key}`}
                  required={f.key === "title"}
                  maxLength={f.max}
                  value={style[f.key]}
                  onChange={(e) => update(f.key, e.target.value)}
                />
              </div>
            ))}
            <div className="field">
              <label htmlFor="design-paper">Ancho habitual del papel</label>
              <select
                id="design-paper"
                value={style.paper}
                onChange={(e) => update("paper", e.target.value)}
              >
                <option value="80">80 mm</option>
                <option value="58">58 mm</option>
              </select>
            </div>
            {(
              [
                { key: "showLogo", label: "Mostrar logo" },
                { key: "showAddress", label: "Mostrar dirección" },
                { key: "showPhone", label: "Mostrar teléfono" },
                { key: "longDate", label: "Fecha con el nombre del mes" },
              ] as const
            ).map((f) => (
              <label className="check-label" key={f.key}>
                <input
                  type="checkbox"
                  checked={style[f.key]}
                  onChange={(e) => update(f.key, e.target.checked)}
                />
                {f.label}
              </label>
            ))}
            <p className="muted">
              Guarda arriba los cambios de nombre, dirección y teléfono. La
              fecha, hora y numeración se generan con cada venta.
            </p>
            {error && (
              <p role="alert" className="notice notice-error">
                {error}
              </p>
            )}
            {done && (
              <p role="status" className="notice notice-success">
                Diseño guardado para las próximas ventas.
              </p>
            )}
            <button className="button button-primary">
              {busy ? "Guardando…" : "Guardar diseño del ticket"}
            </button>
          </fieldset>
        </form>
      </div>
      <aside className="ticket-preview" aria-label="Vista previa del ticket">
        <h2>Vista previa en vivo</h2>
        <p>Venta de ejemplo · no registra cobros</p>
        <TicketView ticket={ticket} />
      </aside>
    </section>
  );
}
export function TicketDesigner({
  branch,
  business,
}: {
  branch: string;
  business: BusinessPreview;
}) {
  const load = useCallback(
    async () =>
      (await client.get<Config>(`/api/v1/admin/business/${branch}/ticket`))
        .data,
    [branch],
  );
  const r = useResource(branch, load);
  return r.data ? (
    <Editor branch={branch} initial={r.data} business={business} />
  ) : (
    <Pending error={r.error} retry={r.reload} />
  );
}
