import { ReactNode } from "react";
import { Link, Navigate } from "react-router-dom";
import { AppHeader, useAuth } from "../../modules/identity";
export function WorkPage({
  title,
  permissions,
  children,
}: {
  title: string;
  permissions: string[];
  children: (branch: string, user: string) => ReactNode;
}) {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  const branch = session.activeBranch;
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content work-page">
        <nav className="catalog-nav" aria-label="Administración del negocio">
          <Link to="/inicio">← Administración</Link>
          {branch.permissions.includes("VER_MARGENES_UTILIDAD") &&
            branch.permissions.includes("VER_COSTOS_REALES") && (
              <Link to="/resumen">Resumen</Link>
            )}
          <Link to="/inventario">Inventario</Link>
          {branch.permissions.includes("AJUSTAR_INVENTARIO") &&
            branch.permissions.includes("VER_COSTOS_REALES") && (
              <Link to="/inventario/costos">Costos pendientes</Link>
            )}
          {branch.permissions.includes("VER_MARGENES_UTILIDAD") &&
            branch.permissions.includes("VER_COSTOS_REALES") && (
              <Link to="/pagos">Pagos y caja</Link>
            )}
        </nav>
        <h1>{title}</h1>
        {permissions.every((p) => branch.permissions.includes(p)) ? (
          children(branch.id, session.user.id)
        ) : (
          <p role="alert" className="notice">
            Tu acceso no permite realizar esta tarea. Solicita ayuda al dueño.
          </p>
        )}
      </main>
    </div>
  );
}
