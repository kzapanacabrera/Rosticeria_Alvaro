import { useCallback } from "react";
import { Link, Navigate, Outlet, useOutletContext } from "react-router-dom";
import { useAuth } from "../AuthProvider";
import { AppHeader } from "../HomePage";
import { useResource } from "../../../shared/hooks/useResource";
import { Pending } from "../../../shared/ui/Feedback";
import { usersApi } from "./api";
import { UserOptions } from "./types";
import "./users.css";
export const useUserOptions = () => useOutletContext<UserOptions>();
function AuthorizedUsers({ branchId }: { branchId: string }) {
  const load = useCallback(() => usersApi.options(), []);
  const { data, error, reload } = useResource(branchId, load);
  return (
    <div className="app-shell">
      <AppHeader />
      <main className="content users-content" id="main">
        <nav className="users-nav" aria-label="Administración de accesos">
          <Link to="/inicio">← Inicio</Link>
          <Link to="/usuarios">Usuarios y accesos</Link>
          <Link to="/productos">Productos</Link>
        </nav>
        {data ? (
          <Outlet context={data} />
        ) : (
          <Pending error={error} retry={reload} />
        )}
      </main>
    </div>
  );
}
export function UsersLayout() {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  return (
    <AuthorizedUsers
      key={session.activeBranch.id}
      branchId={session.activeBranch.id}
    />
  );
}
