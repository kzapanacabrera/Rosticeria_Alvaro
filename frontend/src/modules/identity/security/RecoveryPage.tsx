import { FormEvent, useCallback, useRef, useState } from "react";
import { Link } from "react-router-dom";
import { Brand } from "../../../shared/ui/Brand";
import { ErrorNotice, Pending } from "../../../shared/ui/Feedback";
import { useResource } from "../../../shared/hooks/useResource";
import { message } from "../../../shared/requestMessage";
import { useAuth } from "../AuthProvider";
import { PasswordFields, passwordProblem } from "../management/PasswordFields";
import { accountApi } from "./api";
import "../management/users.css";
import "./security.css";

export function RecoveryPage() {
  const auth = useAuth();
  const load = useCallback(() => accountApi.status(), []);
  const status = useResource("recovery-status", load);
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [requestId, setRequestId] = useState<string | null>(null);
  const [notice, setNotice] = useState("");
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const [repeat, setRepeat] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [done, setDone] = useState(false);
  const lock = useRef(false);
  async function request(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    const id = crypto.randomUUID();
    try {
      const response = await accountApi.request(id, username, email);
      setRequestId(id);
      setNotice(response.message);
      setCode("");
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function reset(e: FormEvent) {
    e.preventDefault();
    if (lock.current || !requestId) return;
    const problem = passwordProblem(password, repeat);
    setError(problem);
    if (problem) return;
    lock.current = true;
    setBusy(true);
    try {
      await accountApi.reset(requestId, code, password);
      setCode("");
      setPassword("");
      setRepeat("");
      setDone(true);
      await auth.refresh();
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <div className="account-recovery-shell">
      <header className="app-header">
        <Brand compact />
        <Link className="button button-quiet" to="/entrar">
          Volver a iniciar sesión
        </Link>
      </header>
      <main id="main" className="content users-content recovery-content">
        <h1>{done ? "Contraseña cambiada" : "Recuperar mi contraseña"}</h1>
        {done ? (
          <section className="users-panel">
            <p role="status">
              Tu contraseña se actualizó y las sesiones anteriores se cerrarán.
              Entra con tu nueva contraseña.
            </p>
            <Link className="button button-primary" to="/entrar">
              Iniciar sesión
            </Link>
          </section>
        ) : !status.data ? (
          <Pending error={status.error} retry={status.reload} />
        ) : !status.data.enabled ? (
          <section className="users-panel">
            <h2>El envío de códigos todavía no está disponible</h2>
            <p>
              Solicita ayuda a la persona que configura el correo del sistema.
            </p>
            <Link className="button button-outline" to="/entrar">
              Volver a iniciar sesión
            </Link>
          </section>
        ) : requestId ? (
          <form
            className="users-panel users-form"
            aria-label="Restablecer mi contraseña"
            onSubmit={(e) => void reset(e)}
          >
            <fieldset disabled={busy}>
              <legend className="sr-only">Código y nueva contraseña</legend>
              <p className="notice" role="status">
                {notice}
              </p>
              <p>
                El código vence en 10 minutos y permite hasta cinco intentos.
              </p>
              <div className="users-field">
                <label htmlFor="reset-code">Código recibido por correo</label>
                <input
                  id="reset-code"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  pattern="[0-9]{6}"
                  minLength={6}
                  maxLength={6}
                  required
                  value={code}
                  onChange={(e) =>
                    setCode(e.target.value.replace(/\D/g, "").slice(0, 6))
                  }
                />
              </div>
              <PasswordFields
                password={password}
                repeat={repeat}
                change={setPassword}
                repeatChange={setRepeat}
              />
              <ErrorNotice error={error} />
              <div className="users-form-actions">
                <button className="button button-primary">
                  {busy ? "Guardando…" : "Guardar nueva contraseña"}
                </button>
                <button
                  type="button"
                  className="button button-quiet"
                  onClick={() => {
                    setRequestId(null);
                    setCode("");
                    setPassword("");
                    setRepeat("");
                    setError("");
                  }}
                >
                  Solicitar otro código
                </button>
              </div>
              <p className="account-help">
                Espera un minuto entre solicitudes. Se permiten hasta tres
                códigos por hora.
              </p>
            </fieldset>
          </form>
        ) : (
          <form
            className="users-panel users-form"
            aria-label="Solicitar código de recuperación"
            onSubmit={(e) => void request(e)}
          >
            <fieldset disabled={busy}>
              <legend className="sr-only">Datos de tu cuenta</legend>
              <p>
                Escribe tu usuario y el correo que verificaste en «Mi cuenta».
              </p>
              <div className="users-field">
                <label htmlFor="forgot-username">Tu usuario</label>
                <input
                  id="forgot-username"
                  autoComplete="username"
                  maxLength={50}
                  required
                  value={username}
                  onChange={(e) => setUsername(e.target.value)}
                />
              </div>
              <div className="users-field">
                <label htmlFor="forgot-email">Tu correo de recuperación</label>
                <input
                  id="forgot-email"
                  type="email"
                  autoComplete="email"
                  maxLength={150}
                  required
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                />
              </div>
              <ErrorNotice error={error} />
              <button className="button button-primary">
                {busy ? "Solicitando código…" : "Enviar código a mi correo"}
              </button>
            </fieldset>
          </form>
        )}
      </main>
    </div>
  );
}
