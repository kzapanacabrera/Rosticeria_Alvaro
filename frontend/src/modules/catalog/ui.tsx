import { ReactNode, useEffect, useId, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { ImagePlus, Package, Trash2 } from "lucide-react";
import { message } from "../../shared/requestMessage";
import { ErrorNotice } from "../../shared/ui/Feedback";
export { message } from "../../shared/requestMessage";
export { useResource } from "../../shared/hooks/useResource";
export { Pending, ErrorNotice, Pager } from "../../shared/ui/Feedback";
import { deletePhoto, uploadPhoto } from "./api";

export function money(value: string | null) {
  if (value === null) return "Sin precio";
  const [whole, fraction = ""] = value.split(".");
  return `Bs ${whole.replace(/\B(?=(\d{3})+(?!\d))/g, ".")},${fraction.padEnd(2, "0").slice(0, 2)}`;
}
export const decimal = (value: string) => value.trim().replace(",", ".");
export const quantity = (value: string) =>
  value
    .replace(/(\.\d*?)0+$/, "$1")
    .replace(/\.$/, "")
    .replace(".", ",");
export function PageTitle({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: ReactNode;
}) {
  return (
    <div className="catalog-heading">
      <div>
        <h1>{title}</h1>
        <p className="muted">{description}</p>
      </div>
      {action}
    </div>
  );
}
export function Denied() {
  return (
    <div className="panel">
      <h1>Esta tarea requiere autorización</h1>
      <p>Pide ayuda a la persona responsable del local.</p>
      <Link className="button button-outline" to="/productos">
        Volver a productos
      </Link>
    </div>
  );
}
export function ProductImage({
  url,
  name,
}: {
  url: string | null;
  name: string;
}) {
  const [failed, setFailed] = useState(false);
  return url && !failed ? (
    <img
      src={url}
      alt={name}
      className="catalog-photo"
      loading="lazy"
      onError={() => setFailed(true)}
    />
  ) : (
    <div className="photo-placeholder">
      <Package aria-hidden="true" />
      <span>Sin foto</span>
    </div>
  );
}
export function PhotoEditor<
  T extends { imageUrl: string | null; revision: string },
>({
  record,
  url,
  name,
  saved,
}: {
  record: T;
  url: string;
  name: string;
  saved: (next: T) => void;
}) {
  const inputId = useId();
  const inputRef = useRef<HTMLInputElement>(null);
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [preview, setPreview] = useState<string | null>(null);
  useEffect(
    () => () => {
      if (preview) URL.revokeObjectURL(preview);
    },
    [preview],
  );
  async function save(remove = false) {
    if (busy || (!remove && !file)) return;
    setBusy(true);
    setError("");
    setSuccess("");
    try {
      const next = remove
        ? await deletePhoto<T>(url, record.revision)
        : await uploadPhoto<T>(url, file!, record.revision);
      saved(next);
      setFile(null);
      setPreview(null);
      if (inputRef.current) inputRef.current.value = "";
      setSuccess(remove ? "Foto quitada." : "Foto guardada.");
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <section className="panel photo-editor">
      <div className="photo-preview">
        <ProductImage
          key={preview ?? record.imageUrl ?? "none"}
          url={preview ?? record.imageUrl}
          name={name}
        />
      </div>
      <div>
        <h2>Una foto para reconocerlo rápido</h2>
        <p className="muted">
          JPG o PNG, hasta 5 MB. Una foto cuadrada y bien iluminada se verá
          mejor.
        </p>
        <label className="field-label" htmlFor={inputId}>
          Elegir foto
        </label>
        <input
          id={inputId}
          ref={inputRef}
          type="file"
          accept="image/jpeg,image/png"
          disabled={busy}
          onChange={(e) => {
            const selected = e.target.files?.[0];
            setError("");
            setSuccess("");
            setFile(null);
            setPreview(null);
            if (!selected) return;
            if (
              !["image/jpeg", "image/png"].includes(selected.type) ||
              selected.size > 5 * 1024 * 1024
            ) {
              setError("Elige una foto JPG o PNG de hasta 5 MB.");
              return;
            }
            setFile(selected);
            setPreview(URL.createObjectURL(selected));
          }}
        />
        <div className="form-actions">
          <button
            className="button button-primary"
            disabled={busy || !file}
            onClick={() => void save()}
          >
            <ImagePlus aria-hidden="true" />
            {busy ? "Guardando…" : "Guardar foto"}
          </button>
          {record.imageUrl && (
            <button
              className="button button-outline"
              disabled={busy}
              onClick={() => void save(true)}
            >
              <Trash2 aria-hidden="true" />
              Quitar foto
            </button>
          )}
        </div>
        <ErrorNotice error={error} />
        {success && (
          <p className="notice notice-success" role="status">
            {success}
          </p>
        )}
      </div>
    </section>
  );
}
