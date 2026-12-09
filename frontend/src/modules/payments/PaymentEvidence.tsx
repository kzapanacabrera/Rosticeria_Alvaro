import { useState } from "react";
import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { message } from "../../shared/requestMessage";

export const moneyOrigins: Record<string, string> = {
  CASH_BOX: "Efectivo de la caja",
  BANK_BOX: "Cuenta bancaria de la caja — QR",
  BANK_EXTERNAL: "Cuenta bancaria externa a la caja",
  CASH_EXTERNAL: "Efectivo externo a la caja",
};
export function moneyOriginLabel(mode: string, origin?: string | null) {
  const legacy: Record<string, string> = {
    CAJA: "Efectivo de caja",
    BANCO: "Dinero externo",
    REGISTRO: "Corrección de registro",
  };
  return moneyOrigins[origin || mode] ?? legacy[mode] ?? mode;
}
export function originMessage(mode: string) {
  return mode === "CASH_BOX"
    ? "Se reflejará en el efectivo de la caja de hoy. Si aún no abre, se vinculará al abrirla, sin descontarlo dos veces."
    : mode === "BANK_BOX"
      ? "Se reflejará en el saldo QR de la caja de hoy. Si aún no abre, se vinculará al abrirla."
      : "Se registra dinero externo. No cambia el efectivo ni el QR de la caja.";
}
export function PaymentEvidence({
  branch,
  id,
  name,
  change,
  onBusy,
}: {
  branch: string;
  id: string;
  name: string;
  change: (id: string, name: string) => void;
  onBusy: (value: boolean) => void;
}) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  return (
    <div className="field">
      <label htmlFor="payment-evidence">Adjuntar comprobante (opcional)</label>
      <input
        id="payment-evidence"
        type="file"
        accept="application/pdf,image/jpeg,image/png"
        disabled={busy}
        onChange={(e) => {
          const file = e.target.files?.[0];
          if (!file) return;
          void (async () => {
            setError("");
            if (file.size > 5 * 1024 * 1024) {
              setError("El archivo debe ocupar hasta 5 MB.");
              return;
            }
            setBusy(true);
            onBusy(true);
            try {
              const form = new FormData();
              form.set("file", file);
              const { data } = await client.post<{ id: string; name: string }>(
                `/api/v1/payments/administration/${branch}/receipts`,
                form,
                {
                  headers: {
                    ...(await csrfHeaders()),
                    "Content-Type": "multipart/form-data",
                  },
                },
              );
              change(data.id, data.name);
            } catch (ex) {
              setError(message(ex));
            } finally {
              setBusy(false);
              onBusy(false);
              e.target.value = "";
            }
          })();
        }}
      />
      <p className="field-help">
        PDF, JPG o PNG, hasta 5 MB. En efectivo basta escribir «Efectivo» en la
        referencia.
      </p>
      {busy && (
        <p role="status">
          Subiendo comprobante… Espera antes de revisar la operación.
        </p>
      )}
      {error && <p role="alert">{error}</p>}
      {id && (
        <p>
          Adjunto: {name}{" "}
          <button
            type="button"
            className="button button-quiet"
            onClick={() => change("", "")}
          >
            Quitar adjunto
          </button>
        </p>
      )}
    </div>
  );
}
export function ReceiptDownload({
  branch,
  id,
}: {
  branch: string;
  id: string;
}) {
  const [error, setError] = useState(""),
    [busy, setBusy] = useState(false);
  return (
    <>
      <button
        type="button"
        className="button button-outline"
        disabled={busy}
        onClick={() =>
          void (async () => {
            setBusy(true);
            setError("");
            try {
              const response = await client.get<Blob>(
                `/api/v1/payments/administration/${branch}/receipts/${id}`,
                { responseType: "blob" },
              );
              const url = URL.createObjectURL(response.data);
              const a = document.createElement("a");
              a.href = url;
              a.download = `comprobante.${response.data.type === "application/pdf" ? "pdf" : response.data.type === "image/png" ? "png" : "jpg"}`;
              a.click();
              setTimeout(() => URL.revokeObjectURL(url), 1000);
            } catch (ex) {
              setError(message(ex));
            } finally {
              setBusy(false);
            }
          })()
        }
      >
        {busy ? "Descargando…" : "Descargar comprobante"}
      </button>
      {error && <p role="alert">{error}</p>}
    </>
  );
}
