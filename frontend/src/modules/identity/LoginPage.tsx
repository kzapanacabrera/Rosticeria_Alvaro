import { useState, FormEvent } from "react";
import { Link, Navigate, useLocation, useSearchParams } from "react-router-dom";
import {
  ArrowRight,
  Eye,
  EyeOff,
  ShieldCheck,
  Check,
  LoaderCircle,
} from "lucide-react";
import { useAuth } from "./AuthProvider";
import { ApiError } from "../../api/client";
import { Brand } from "../../shared/ui/Brand";
import "./security/security.css";

export function LoginPage() {
  const auth = useAuth();
  const location = useLocation();
  const [params] = useSearchParams();
  const notice = (location.state as { notice?: string } | null)?.notice;
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  if (auth.session)
    return (
      <Navigate
        to={
          params.get("volver") === "cerrar-caja"
            ? `/cerrar-caja${params.get("sucursal") ? `?sucursal=${encodeURIComponent(params.get("sucursal")!)}` : ""}`
            : auth.session.activeBranch
              ? "/inicio"
              : "/sucursal"
        }
        replace
      />
    );
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (busy) return;
    setError("");
    setBusy(true);
    try {
      await auth.login(username, password);
    } catch (err) {
      setError(
        err instanceof ApiError && err.status === 401
          ? "No pudimos entrar. Revisa tu usuario y contraseña."
          : "No pudimos conectar. Revisa la conexión y vuelve a intentarlo.",
      );
    } finally {
      setBusy(false);
    }
  }
  return (
    <main className="login-layout">
      <section className="welcome-panel" aria-labelledby="welcome-title">
        <Brand />
        <div className="welcome-copy">
          <span className="eyebrow">EL DÍA EMPIEZA AQUÍ</span>
          <h1 id="welcome-title">
            Atender bien.
            <br />
            <em>Así de sencillo.</em>
          </h1>
          <p>
            Un lugar para cada tarea.
            <br />
            Más claridad para tu día a día.
          </p>
          <div className="welcome-note">
            <span className="check-disc">
              <Check aria-hidden="true" />
            </span>
            <span>
              Tu trabajo, paso a paso.
              <small>Con opciones claras y fáciles de encontrar.</small>
            </span>
          </div>
        </div>
        <span className="welcome-footer">
          El sabor de siempre. Una forma más fácil de trabajar.
        </span>
        <div className="decor-circle" aria-hidden="true" />
      </section>
      <section className="login-panel" aria-labelledby="login-title">
        <div className="login-form-wrap">
          <Link className="back-link" to="/">
            ← Volver a pedidos
          </Link>
          <span className="section-kicker">
            <span /> BIENVENIDO A BETTY
          </span>
          <h2 id="login-title">Vamos a empezar</h2>
          <p className="muted intro">Entra con el usuario que te asignaron.</p>
          {notice && (
            <p className="notice" role="status">
              {notice}
            </p>
          )}
          {auth.connectionError && (
            <div role="status" className="notice notice-error">
              No pudimos comprobar la conexión. Puedes intentar entrar
              nuevamente.
            </div>
          )}
          <form
            onSubmit={(event) => {
              void submit(event);
            }}
            aria-label="Acceso al sistema"
          >
            <label htmlFor="username">Tu usuario</label>
            <input
              id="username"
              name="username"
              autoComplete="username"
              autoCapitalize="none"
              spellCheck={false}
              required
              maxLength={50}
              placeholder="Escribe tu usuario"
              value={username}
              onChange={(event) => setUsername(event.target.value)}
              disabled={busy}
            />
            <label htmlFor="password">Tu contraseña</label>
            <div className="password-field">
              <input
                id="password"
                name="password"
                type={showPassword ? "text" : "password"}
                autoComplete="current-password"
                required
                maxLength={128}
                placeholder="Escribe tu contraseña"
                value={password}
                onChange={(event) => setPassword(event.target.value)}
                disabled={busy}
                aria-describedby={error ? "login-error" : undefined}
              />
              <button
                type="button"
                className="password-toggle"
                aria-label={
                  showPassword ? "Ocultar contraseña" : "Mostrar contraseña"
                }
                aria-pressed={showPassword}
                onClick={() => setShowPassword(!showPassword)}
              >
                {showPassword ? <EyeOff /> : <Eye />}
              </button>
            </div>
            {error && (
              <p role="alert" id="login-error" className="form-error">
                {error}
              </p>
            )}
            <button
              type="submit"
              className="button button-primary login-submit"
              disabled={busy}
            >
              {busy ? (
                <>
                  <LoaderCircle className="spin" aria-hidden="true" /> Entrando…
                </>
              ) : (
                <>
                  Entrar <ArrowRight aria-hidden="true" />
                </>
              )}
            </button>
          </form>
          <Link className="forgot-password-link" to="/recuperar-contrasena">
            Olvidé mi contraseña
          </Link>
          <div className="login-help">
            <ShieldCheck aria-hidden="true" />
            <p>
              ¿Necesitas ayuda para entrar?
              <small>Pídele ayuda a la persona responsable del local.</small>
            </p>
          </div>
        </div>
        <footer className="login-footer">
          Rosticería Betty <span>·</span> Cada persona tiene su propio acceso
        </footer>
      </section>
    </main>
  );
}
