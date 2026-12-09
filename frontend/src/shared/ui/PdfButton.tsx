import { useRef, useState } from "react";
import { Download } from "lucide-react";
import { ApiError } from "../../api/client";
export function PdfButton({
  download,
  label = "Descargar PDF",
  disabled = false,
}: {
  download: () => Promise<void>;
  label?: string;
  disabled?: boolean;
}) {
  const [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  const lock = useRef(false);
  async function click() {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      await download();
    } catch (e) {
      setError(
        e instanceof ApiError
          ? e.message
          : "No pudimos preparar el PDF. Revisa la conexión y vuelve a intentarlo.",
      );
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <div>
      <button
        type="button"
        className="button button-outline"
        disabled={disabled || busy}
        onClick={() => void click()}
      >
        <Download aria-hidden="true" />
        {busy ? "Preparando PDF…" : label}
      </button>
      {error && (
        <p role="alert" className="notice notice-error">
          {error}
        </p>
      )}
    </div>
  );
}
