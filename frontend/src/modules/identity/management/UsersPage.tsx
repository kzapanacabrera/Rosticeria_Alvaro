import { DeleteButton } from "../../../shared/ui/DeleteButton";
import { useCallback, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import { KeyRound, Search, UserPlus } from "lucide-react";
import { useResource } from "../../../shared/hooks/useResource";
import { Pager, Pending } from "../../../shared/ui/Feedback";
import { usersApi } from "./api";
import { useUserOptions } from "./UsersLayout";
export function UsersPage() {
  const options = useUserOptions();
  const location = useLocation();
  const notice = (location.state as { notice?: string } | null)?.notice;
  const [search, setSearch] = useState("");
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(0);
  const [includeInactive, setIncludeInactive] = useState(false);
  const [removed, setRemoved] = useState("");
  const load = useCallback(
    () => usersApi.list(query, page, includeInactive),
    [query, page, includeInactive],
  );
  const { data, error, reload } = useResource(
    `${query}|${page}|${includeInactive}`,
    load,
  );
  return (
    <>
      <div className="users-heading">
        <div>
          <span className="eyebrow">ADMINISTRACIÓN</span>
          <h1>Usuarios y accesos</h1>
          <p className="muted">
            Cada persona entra con su usuario y ve las tareas de su trabajo.
          </p>
        </div>
        <Link className="button button-primary" to="/usuarios/nuevo">
          <UserPlus aria-hidden="true" />
          Crear usuario
        </Link>
      </div>
      {notice && (
        <p className="notice users-success" role="status">
          {notice}
        </p>
      )}
      {removed && (
        <p className="notice notice-success" role="status">
          {removed}
        </p>
      )}
      <label className="users-check">
        <input
          type="checkbox"
          checked={includeInactive}
          onChange={(event) => {
            setIncludeInactive(event.target.checked);
            setPage(0);
          }}
        />
        Mostrar usuarios inactivos
      </label>
      <form
        className="users-search"
        role="search"
        onSubmit={(e) => {
          e.preventDefault();
          setQuery(search);
          setPage(0);
        }}
      >
        <div>
          <label htmlFor="user-search">Buscar persona o usuario</label>
          <input
            id="user-search"
            value={search}
            maxLength={100}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Escribe su nombre o usuario"
          />
        </div>
        <button className="button button-outline">
          <Search aria-hidden="true" />
          Buscar
        </button>
      </form>
      {!data ? (
        <Pending error={error} retry={reload} />
      ) : (
        <>
          <p className="users-summary">
            {data.total} personas{" "}
            {includeInactive ? "registradas" : "con acceso activo"}
          </p>
          {data.items.length === 0 ? (
            <div className="users-panel">
              <h2>No encontramos personas</h2>
              <p>Prueba otro nombre o crea el usuario que necesitas.</p>
            </div>
          ) : (
            <div className="users-list">
              {data.items.map((user) => (
                <article className="users-card" key={user.id}>
                  <div className="user-initial" aria-hidden="true">
                    {user.fullName.slice(0, 1).toLocaleUpperCase("es")}
                  </div>
                  <div className="user-information">
                    <div className="user-title">
                      <h2>{user.fullName}</h2>
                      {user.id === options.currentUserId && (
                        <span className="user-tag">Tu cuenta</span>
                      )}
                    </div>
                    <p className="muted">
                      Usuario: <strong>{user.username}</strong>
                    </p>
                    <span
                      className={`user-state ${user.active ? "user-state-active" : ""}`}
                    >
                      {user.active ? "Acceso activo" : "Acceso desactivado"}
                    </span>
                    <ul className="user-jobs">
                      {user.assignments
                        .filter((a) => a.active && a.branchActive)
                        .map((a) => (
                          <li key={a.branchId}>
                            {a.roleName} · {a.branchName}
                          </li>
                        ))}
                    </ul>
                  </div>
                  <div className="user-actions">
                    <Link
                      className="button button-outline"
                      to={`/usuarios/${user.id}/editar`}
                      aria-label={`Editar acceso de ${user.fullName}`}
                    >
                      Editar acceso
                    </Link>
                    <Link
                      className="button button-quiet"
                      to={`/usuarios/${user.id}/contrasena`}
                      aria-label={`Cambiar contraseña de ${user.fullName}`}
                    >
                      <KeyRound aria-hidden="true" />
                      Contraseña
                    </Link>
                    {user.active && user.id !== options.currentUserId && (
                      <DeleteButton
                        name={user.fullName}
                        kind="usuario"
                        description="Se quitará de usuarios activos y no podrá iniciar sesión. Sus ventas, cierres y movimientos se conservarán. Puedes habilitarlo desde Mostrar usuarios inactivos y Editar acceso."
                        remove={() => usersApi.remove(user.id, user.revision)}
                        onRemoved={() => {
                          setRemoved("Usuario eliminado de activos.");
                          setPage(0);
                          reload();
                        }}
                      />
                    )}
                  </div>
                </article>
              ))}
            </div>
          )}
          <Pager
            page={page}
            count={data.items.length}
            size={20}
            total={data.total}
            change={setPage}
          />
        </>
      )}
      <p className="users-help">
        Desactivar un acceso conserva el historial de la persona. Si olvida su
        contraseña, puedes establecer una nueva desde aquí.
      </p>
    </>
  );
}
