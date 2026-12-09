import { useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { catalogApi } from "./api";
import { Product } from "./types";
import { message } from "./ui";
export function ArchiveProduct({
  branch,
  product,
}: {
  branch: string;
  product: Product;
}) {
  const [review, setReview] = useState(false),
    [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  const locked = useRef(false),
    navigate = useNavigate();
  async function remove() {
    if (locked.current) return;
    locked.current = true;
    setBusy(true);
    setError("");
    try {
      await catalogApi.archive(branch, product.id, product.revision);
      navigate("/productos");
    } catch (ex) {
      setError(message(ex));
    } finally {
      locked.current = false;
      setBusy(false);
    }
  }
  return (
    <section className="panel">
      <h2>Quitar del catálogo</h2>
      {error && (
        <p className="notice notice-error" role="alert">
          {error}
        </p>
      )}
      {review ? (
        <>
          <p>
            ¿Quitar «{product.name}» de todas las sucursales? Dejará de aparecer
            para vender. Se conservarán las ventas, recetas y movimientos
            anteriores; no se modificarán existencias.
          </p>
          <div className="purchase-actions">
            <button
              className="button button-primary"
              disabled={busy}
              onClick={() => void remove()}
            >
              {busy ? "Quitando…" : "Sí, quitar producto"}
            </button>
            <button
              className="button button-outline"
              disabled={busy}
              onClick={() => setReview(false)}
            >
              Conservar producto
            </button>
          </div>
        </>
      ) : (
        <button
          className="button button-outline"
          onClick={() => setReview(true)}
        >
          Quitar producto
        </button>
      )}
    </section>
  );
}
