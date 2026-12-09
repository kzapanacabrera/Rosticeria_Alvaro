import { useCallback } from "react";
import {
  Link,
  NavLink,
  Navigate,
  Outlet,
  useOutletContext,
} from "react-router-dom";
import { AppHeader, useAuth } from "../identity";
import { catalogApi } from "./api";
import { Pending, useResource } from "./ui";
import "./catalog.css";

interface CatalogContext {
  userId?: string;
  branchId: string;
  branchName: string;
  canManage: boolean;
  canPrice: boolean;
}
export const useCatalog = () => useOutletContext<CatalogContext>();
function SelectedLayout({
  branchId,
  branchName,
}: {
  branchId: string;
  branchName: string;
}) {
  const { session } = useAuth();
  const load = useCallback(
    () => catalogApi.list(branchId, "", "", 0, 1),
    [branchId],
  );
  const { data, error, reload } = useResource(branchId, load);
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content catalog-content">
        <nav className="catalog-nav" aria-label="Navegación de trabajo">
          <Link to="/inicio">← Inicio</Link>
          <NavLink to="/productos">Productos y precios</NavLink>
          {data?.canManage && (
            <NavLink to="/ingredientes">Ingredientes y envases</NavLink>
          )}
        </nav>
        {data ? (
          <Outlet
            context={
              {
                branchId,
                userId: session?.user.id,
                branchName,
                canManage: data.canManage,
                canPrice: data.canPrice,
              } satisfies CatalogContext
            }
          />
        ) : (
          <Pending error={error} retry={reload} />
        )}
      </main>
    </div>
  );
}
export function CatalogLayout() {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  return (
    <SelectedLayout
      key={session.activeBranch.id}
      branchId={session.activeBranch.id}
      branchName={session.activeBranch.name}
    />
  );
}
