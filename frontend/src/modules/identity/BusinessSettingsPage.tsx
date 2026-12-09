import { TicketDesigner } from "../printing/TicketDesigner";
import { FormEvent, useCallback, useState } from "react";
import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { useAuth } from "./AuthProvider";
import { useResource } from "../../shared/hooks/useResource";
import { WorkPage } from "../../shared/ui/WorkPage";
import { Pending } from "../../shared/ui/Feedback";
import { message } from "../../shared/requestMessage";
interface Settings {
  businessName: string;
  legalName: string;
  taxId: string;
  legalAddress: string;
  branchName: string;
  branchAddress: string;
  phone: string | null;
  companyVersion: string;
  branchVersion: string;
}
function Form({ branch, initial }: { branch: string; initial: Settings }) {
  const [data, setData] = useState(initial),
    [busy, setBusy] = useState(false),
    [error, setError] = useState(""),
    [done, setDone] = useState(false);
  const auth = useAuth();
  async function save(e: FormEvent) {
    e.preventDefault();
    if (busy) return;
    setBusy(true);
    setError("");
    setDone(false);
    try {
      const result = await client.put<Settings>(
        `/api/v1/admin/business/${branch}`,
        data,
        { headers: await csrfHeaders() },
      );
      setData(result.data);
      setDone(true);
      await auth.refresh();
    } catch (ex) {
      setError(message(ex));
    } finally {
      setBusy(false);
    }
  }
  const fields: {
    key: keyof Settings;
    label: string;
    max: number;
    required?: boolean;
  }[] = [
    {
      key: "businessName",
      label: "Nombre que aparece en pedidos y tickets",
      max: 150,
      required: true,
    },
    { key: "branchName", label: "Nombre del local", max: 100, required: true },
    {
      key: "branchAddress",
      label: "Dirección para el ticket (opcional)",
      max: 250,
    },
    { key: "phone", label: "Teléfono del local (opcional)", max: 30 },
    {
      key: "legalName",
      label: "Nombre legal o del propietario",
      max: 150,
      required: true,
    },
    { key: "taxId", label: "NIT o CI del negocio", max: 30, required: true },
    { key: "legalAddress", label: "Dirección legal (opcional)", max: 250 },
  ];
  return (
    <section className="counter-panel">
      <p>
        El ticket usa el nombre comercial y la dirección de este local. Los
        tickets ya emitidos conservan sus datos originales.
      </p>
      <form onSubmit={(e) => void save(e)}>
        <fieldset disabled={busy} className="business-fields">
          <legend>Datos del negocio</legend>
          {fields.map((f) => (
            <div className="field" key={f.key}>
              <label htmlFor={`business-${f.key}`}>{f.label}</label>
              <input
                id={`business-${f.key}`}
                required={f.required}
                maxLength={f.max}
                value={data[f.key] ?? ""}
                onChange={(e) => setData({ ...data, [f.key]: e.target.value })}
              />
            </div>
          ))}
          {error && (
            <p role="alert" className="notice notice-error">
              {error}
            </p>
          )}
          {done && (
            <p role="status" className="notice notice-success">
              Datos guardados para los próximos pedidos y tickets.
            </p>
          )}
          <button className="button button-primary">
            {busy ? "Guardando…" : "Guardar datos del negocio"}
          </button>
        </fieldset>
      </form>
      <TicketDesigner branch={branch} business={data} />
    </section>
  );
}
function Selected({ branch }: { branch: string }) {
  const load = useCallback(
    async () =>
      (await client.get<Settings>(`/api/v1/admin/business/${branch}`)).data,
    [branch],
  );
  const resource = useResource(branch, load);
  return resource.data ? (
    <Form branch={branch} initial={resource.data} />
  ) : (
    <Pending error={resource.error} retry={resource.reload} />
  );
}
export function BusinessSettingsPage() {
  return (
    <WorkPage
      title="Datos del negocio y ticket"
      permissions={["GESTIONAR_USUARIOS"]}
    >
      {(branch) => <Selected key={branch} branch={branch} />}
    </WorkPage>
  );
}
