import { useEffect, useId, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Trash2 } from "lucide-react";
import { message } from "../requestMessage";
import "./deletion.css";

export function DeleteButton({
  name,
  kind,
  description,
  remove,
  onRemoved,
  disabled = false,
  label = "Eliminar",
}: {
  name: string;
  kind: string;
  description: string;
  remove: () => Promise<unknown>;
  onRemoved: () => void;
  disabled?: boolean;
  label?: string;
}) {
  const id = useId();
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const locked = useRef(false);
  const trigger = useRef<HTMLButtonElement>(null);
  const dialog = useRef<HTMLDivElement>(null);
  const cancel = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (!open) return;
    cancel.current?.focus();
    const previous = trigger.current;
    return () => {
      if (previous?.isConnected) previous.focus();
    };
  }, [open]);
  async function confirm() {
    if (locked.current || disabled) return;
    locked.current = true;
    setBusy(true);
    setError("");
    try {
      await remove();
      setOpen(false);
      onRemoved();
    } catch (cause) {
      setError(message(cause));
    } finally {
      locked.current = false;
      setBusy(false);
    }
  }
  return (
    <>
      <button
        ref={trigger}
        type="button"
        className="button button-danger-outline"
        aria-label={`${label} ${kind}: ${name}`}
        disabled={disabled}
        onClick={() => {
          setError("");
          setOpen(true);
        }}
      >
        <Trash2 aria-hidden="true" />
        {label}
      </button>
      {open &&
        createPortal(
          <div className="removal-backdrop">
            <div
              ref={dialog}
              className="removal-dialog"
              role="alertdialog"
              aria-modal="true"
              aria-labelledby={`${id}-title`}
              aria-describedby={`${id}-description`}
              tabIndex={-1}
              onKeyDown={(event) => {
                if (event.key === "Escape") {
                  event.preventDefault();
                  event.stopPropagation();
                  if (!busy) setOpen(false);
                }
                if (event.key === "Tab") {
                  const controls = Array.from(
                    dialog.current?.querySelectorAll<HTMLButtonElement>(
                      "button:not(:disabled)",
                    ) ?? [],
                  );
                  if (!controls.length) {
                    event.preventDefault();
                    dialog.current?.focus();
                    return;
                  }
                  if (
                    !controls.some(
                      (control) => control === document.activeElement,
                    )
                  ) {
                    event.preventDefault();
                    (event.shiftKey ? controls.at(-1) : controls[0])?.focus();
                  } else if (
                    event.shiftKey &&
                    document.activeElement === controls[0]
                  ) {
                    event.preventDefault();
                    controls.at(-1)?.focus();
                  } else if (
                    !event.shiftKey &&
                    document.activeElement === controls.at(-1)
                  ) {
                    event.preventDefault();
                    controls[0].focus();
                  }
                }
              }}
            >
              <h2 id={`${id}-title`}>¿Eliminar «{name}»?</h2>
              <p id={`${id}-description`}>{description}</p>
              {error && (
                <p className="notice notice-error" role="alert">
                  {error}
                </p>
              )}
              {busy && <p role="status">Eliminando…</p>}
              <div className="removal-actions">
                <button
                  ref={cancel}
                  type="button"
                  className="button button-outline"
                  disabled={busy}
                  onClick={() => setOpen(false)}
                >
                  Cancelar
                </button>
                <button
                  type="button"
                  className="button button-danger"
                  disabled={busy || disabled}
                  onClick={() => void confirm()}
                >
                  {busy ? "Eliminando…" : "Sí, eliminar"}
                </button>
              </div>
            </div>
          </div>,
          document.body,
        )}
    </>
  );
}
