import { Link, Navigate, Outlet, useOutletContext } from "react-router-dom";
import { AppHeader, useAuth } from "../identity";
import "./purchasing.css";

export function PurchaseLayout() {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content purchase-content">
        <nav className="purchase-nav" aria-label="Compras e inventario">
          <Link to="/inicio">← Administración</Link>
          <Link to="/compras">Compras</Link>
          <Link to="/inventario">Inventario</Link>
        </nav>
        {session.activeBranch.permissions.includes("RECIBIR_COMPRA") ? (
          <Outlet
            key={`${session.user.id}|${session.activeBranch.id}`}
            context={{ branch: session.activeBranch.id, user: session.user.id }}
          />
        ) : (
          <p role="alert" className="notice">
            Esta tarea requiere permiso para recibir compras. Pide ayuda al
            dueño.
          </p>
        )}
      </main>
    </div>
  );
}
export function usePurchaseScope() {
  return useOutletContext<{ branch: string; user: string }>();
}
