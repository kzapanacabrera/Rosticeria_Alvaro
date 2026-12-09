import { LoaderCircle } from "lucide-react";
import "./Feedback.css";
export function Pending({
  error,
  retry,
}: {
  error?: string;
  retry: () => void;
}) {
  return error ? (
    <div className="notice notice-error" role="alert">
      <p>{error}</p>
      <button className="button button-outline" onClick={retry}>
        Volver a intentar
      </button>
    </div>
  ) : (
    <p className="loading-line" role="status">
      <LoaderCircle className="spin" aria-hidden="true" /> Cargando…
    </p>
  );
}
export function ErrorNotice({ error }: { error: string }) {
  return error ? (
    <p className="notice notice-error" role="alert">
      {error}
    </p>
  ) : null;
}
export function Pager({
  page,
  count,
  size,
  change,
  total,
}: {
  page: number;
  count: number;
  size: number;
  change: (page: number) => void;
  total: string;
}) {
  return (
    <nav className="pager" aria-label="Páginas">
      <button
        className="button button-outline"
        disabled={page === 0}
        onClick={() => change(page - 1)}
      >
        Anterior
      </button>
      <span>
        Página {page + 1} · {total} registros
      </span>
      <button
        className="button button-outline"
        disabled={count < size || BigInt((page + 1) * size) >= BigInt(total)}
        onClick={() => change(page + 1)}
      >
        Siguiente
      </button>
    </nav>
  );
}
