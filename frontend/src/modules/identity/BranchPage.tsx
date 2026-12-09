import { useState } from "react";
import { Navigate, useNavigate, useSearchParams } from "react-router-dom";
import { ArrowRight, Store } from "lucide-react";
import { useAuth } from "./AuthProvider";
import { AppHeader } from "./HomePage";
export function BranchPage() {
  const auth = useAuth();
  const navigate = useNavigate();
  const [search] = useSearchParams();
  const [busy, setBusy] = useState<string | null>(null);
  const [error, setError] = useState("");
  if (!auth.session) return <Navigate to="/entrar" replace />;
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content branch-content">
        <span className="eyebrow">TU LUGAR DE TRABAJO</span>
        <h1>¿En qué sucursal trabajarás?</h1>
        <p className="muted">Elige un local para continuar.</p>
        {error && (
          <p role="alert" className="notice notice-error">
            {error}
          </p>
        )}
        {auth.session.branches.length === 0 ? (
          <p className="notice">
            No tienes una sucursal habilitada. Habla con la persona responsable
            del negocio.
          </p>
        ) : (
          <div className="branch-grid">
            {auth.session.branches.map((branch) => (
              <button
                className="branch-card"
                key={branch.id}
                disabled={busy !== null}
                onClick={() => {
                  setBusy(branch.id);
                  setError("");
                  void auth
                    .selectBranch(branch.id)
                    .then(() => navigate("/inicio", { replace: true }))
                    .catch(() => {
                      setError(
                        "No pudimos abrir esa sucursal. Vuelve a intentarlo.",
                      );
                    })
                    .finally(() => setBusy(null));
                }}
              >
                <span className="task-icon">
                  <Store aria-hidden="true" />
                </span>
                <span>
                  <strong>{branch.name}</strong>
                  <small>
                    {busy === branch.id ? "Abriendo…" : branch.roleName}
                  </small>
                </span>
                <ArrowRight aria-hidden="true" />
              </button>
            ))}
          </div>
        )}
        {auth.session.activeBranch && search.get("cambiar") !== "1" && (
          <Navigate to="/inicio" replace />
        )}
      </main>
    </div>
  );
}
