import { useEffect, useState } from "react";
import { Link, Navigate, useNavigate } from "react-router-dom";
import {
  ArrowRight,
  BarChart3,
  KeyRound,
  LoaderCircle,
  LogOut,
  Store,
} from "lucide-react";
import { Brand } from "../../shared/ui/Brand";
import { identityApi } from "./api";
import { useAuth } from "./AuthProvider";
import { Workspace } from "./types";
import { groupHomeTasks } from "./homeTasks";

export function AppHeader() {
  const auth = useAuth();
  const navigate = useNavigate();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  return (
    <>
      <a href="#main" className="skip-link">
        Ir al contenido
      </a>
      <header className="app-header">
        <Brand compact />
        <div className="header-actions">
          {auth.session?.branches.some((branch) =>
            branch.permissions.includes("GESTIONAR_USUARIOS"),
          ) && (
            <Link className="button button-outline" to="/mi-cuenta">
              <KeyRound aria-hidden="true" />
              Mi contraseña
            </Link>
          )}
          <Link className="button button-quiet" to="/">
            Pedidos
          </Link>
          {auth.session?.activeBranch?.permissions.includes(
            "CERRAR_TURNO_CAJA",
          ) && (
            <Link className="button button-quiet" to="/cerrar-caja">
              Caja
            </Link>
          )}
          {auth.session?.activeBranch &&
            ["VER_MARGENES_UTILIDAD", "VER_COSTOS_REALES"].every((p) =>
              auth.session!.activeBranch!.permissions.includes(p),
            ) && (
              <Link className="button button-quiet" to="/resumen">
                <BarChart3 aria-hidden="true" />
                Resumen
              </Link>
            )}
          {auth.session?.activeBranch && (
            <span className="branch-label">
              <Store aria-hidden="true" />
              {auth.session.activeBranch.name}
            </span>
          )}
          <button
            className="button button-quiet"
            disabled={busy}
            onClick={() => {
              setBusy(true);
              setError("");
              void auth
                .logout()
                .then(() => navigate("/entrar"))
                .catch(() => {
                  setError(
                    "No pudimos cerrar la sesión. Revisa la conexión e inténtalo de nuevo.",
                  );
                })
                .finally(() => setBusy(false));
            }}
          >
            <LogOut aria-hidden="true" />
            {busy ? "Cerrando sesión…" : "Cerrar sesión"}
          </button>
        </div>
      </header>
      {error && (
        <p className="notice notice-error header-error" role="alert">
          {error}
        </p>
      )}
    </>
  );
}
const taskMeta: Record<string, { route: string; cta: string }> = {
  reports: {
    route: "/vendido",
    cta: "Ver lo vendido",
  },
  refunds: {
    route: "/ventas",
    cta: "Revisar ventas",
  },
  payments: {
    route: "/pagos",
    cta: "Administrar pagos",
  },
  expenses: {
    route: "/gastos",
    cta: "Ver gastos",
  },
  purchasing: {
    route: "/compras",
    cta: "Abrir compras",
  },
  inventory: {
    route: "/inventario",
    cta: "Ver inventario",
  },
  waste: {
    route: "/perdidas",
    cta: "Registrar pérdida",
  },
  catalog: {
    route: "/productos",
    cta: "Abrir productos",
  },
  menu: {
    route: "/menu",
    cta: "Ver menú para clientes",
  },
  users: {
    route: "/usuarios",
    cta: "Administrar usuarios",
  },
  business: {
    route: "/negocio",
    cta: "Completar datos",
  },
  dashboard: {
    route: "/resumen",
    cta: "Ver resumen del negocio",
  },
  sales: {
    route: "/",
    cta: "Tomar pedidos",
  },
  cash: {
    route: "/cerrar-caja",
    cta: "Cerrar caja",
  },
};
export function HomePage() {
  const auth = useAuth();
  const [workspace, setWorkspace] = useState<Workspace | null>(null);
  const [error, setError] = useState(false);
  const [retry, setRetry] = useState(0);
  const branchId = auth.session?.activeBranch?.id;
  useEffect(() => {
    let active = true;
    if (branchId)
      void identityApi
        .workspace()
        .then((data) => {
          if (active) setWorkspace(data);
        })
        .catch(() => {
          if (active) setError(true);
        });
    return () => {
      active = false;
    };
  }, [branchId, retry]);
  if (!auth.session) return <Navigate to="/entrar" replace />;
  if (!auth.session.activeBranch) return <Navigate to="/sucursal" replace />;
  return (
    <div className="app-shell">
      <AppHeader />
      <main className="content" id="main">
        <div className="home-heading">
          <div>
            <span className="eyebrow">
              BIENVENIDO, {auth.session.user.fullName}
            </span>
            <h1>{workspace?.title ?? "Tu espacio de trabajo"}</h1>
            <p className="muted">
              {auth.session.activeBranch.roleName}{" "}
              <span className="separator">/</span>{" "}
              {auth.session.activeBranch.name}
            </p>
          </div>
          {auth.session.branches.length > 1 && (
            <Link className="button button-outline" to="/sucursal?cambiar=1">
              Cambiar sucursal <ArrowRight aria-hidden="true" />
            </Link>
          )}
        </div>
        {auth.session.demo && (
          <p className="demo-banner">
            <span /> Entorno de prueba · Los datos son ficticios
          </p>
        )}
        <div className="tasks-heading">
          <h2>Tus tareas</h2>
          <span>Elige lo que necesitas hacer</span>
        </div>
        {error ? (
          <div className="notice notice-error" role="alert">
            No pudimos cargar tus tareas.{" "}
            <button
              className="button button-outline"
              onClick={() => {
                setError(false);
                setWorkspace(null);
                setRetry(retry + 1);
              }}
            >
              Volver a intentar
            </button>
          </div>
        ) : !workspace ? (
          <p role="status" className="loading-line">
            <LoaderCircle className="spin" aria-hidden="true" /> Cargando tus
            tareas…
          </p>
        ) : (
          <div className="task-sections">
            {groupHomeTasks(workspace.tasks).map((group) => (
              <section
                className={`task-section${group.subtle ? " task-section-subtle" : ""}`}
                key={group.id}
                aria-labelledby={`section-${group.id}`}
              >
                <h2 className="task-section-title" id={`section-${group.id}`}>
                  {group.title}
                </h2>
                <div
                  className={`task-grid${group.subtle ? " task-grid-compact" : ""}`}
                >
                  {group.tasks.map((task) => {
                    const meta = taskMeta[task.key];
                    const cardClassName = `task-card${group.subtle ? " task-card-subtle" : ""}`;

                    if (task.available && meta) {
                      return (
                        <Link
                          className={`${cardClassName} task-card-link`}
                          key={task.key}
                          to={meta.route}
                        >
                          <h3>{task.title}</h3>
                          <p>{task.description}</p>
                          <span
                            className={`button ${group.subtle ? "button-outline" : "button-primary"} task-card-cta`}
                          >
                            {meta.cta} <ArrowRight aria-hidden="true" />
                          </span>
                        </Link>
                      );
                    }

                    return (
                      <article className={cardClassName} key={task.key}>
                        <h3>{task.title}</h3>
                        <p>{task.description}</p>
                        <span className="coming-soon">
                          Acceso no disponible
                        </span>
                      </article>
                    );
                  })}
                </div>
              </section>
            ))}
          </div>
        )}
        <aside className="help-note">
          <strong>Una cosa a la vez.</strong>
          <p>
            Prepara productos y fotos desde el catálogo. El mostrador permite
            cobrar pedidos e imprimir sus tickets; aquí administras el negocio.
          </p>
        </aside>
      </main>
      <footer className="app-footer">
        Rosticería Betty <span>·</span> Un lugar para trabajar con claridad
      </footer>
    </div>
  );
}
