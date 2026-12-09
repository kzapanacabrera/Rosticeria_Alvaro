import { FormEvent, useCallback, useRef, useState } from "react";
import { Link, Navigate, useNavigate } from "react-router-dom";
import { KeyRound, Mail } from "lucide-react";
import { AppHeader } from "../HomePage";
import { useAuth } from "../AuthProvider";
import { PasswordFields, passwordProblem } from "../management/PasswordFields";
import { useResource } from "../../../shared/hooks/useResource";
import { ErrorNotice, Pending } from "../../../shared/ui/Feedback";
import { message } from "../../../shared/requestMessage";
import { accountApi, SecurityProfile } from "./api";
import "../management/users.css";
import "./security.css";

function PasswordForm({
  finished,
}: {
  finished: (notice: string) => Promise<void>;
}) {
  const [current, setCurrent] = useState("");
  const [password, setPassword] = useState("");
  const [repeat, setRepeat] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const lock = useRef(false);
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    const problem = passwordProblem(password, repeat);
    setError(problem);
    if (problem) return;
    lock.current = true;
    setBusy(true);
    try {
      await accountApi.password(current, password);
      setCurrent("");
      setPassword("");
      setRepeat("");
      await finished("Contraseña cambiada. Entra con tu nueva contraseña.");
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <form
      className="users-panel users-form"
      aria-label="Cambiar mi contraseña"
      onSubmit={(e) => void submit(e)}
    >
      <fieldset disabled={busy}>
        <legend className="sr-only">Cambio de contraseña personal</legend>
        <h2>
          <KeyRound aria-hidden="true" />
          Cambiar mi contraseña
        </h2>
        <p className="muted">
          Al guardarla se cerrarán tus sesiones anteriores.
        </p>
        <div className="users-field">
          <label htmlFor="my-current-password">Tu contraseña actual</label>
          <input
            id="my-current-password"
            type="password"
            autoComplete="current-password"
            required
            maxLength={128}
            value={current}
            onChange={(e) => setCurrent(e.target.value)}
          />
        </div>
        <PasswordFields
          password={password}
          repeat={repeat}
          change={setPassword}
          repeatChange={setRepeat}
        />
        <ErrorNotice error={error} />
        <button className="button button-primary">
          {busy ? "Guardando…" : "Guardar mi nueva contraseña"}
        </button>
      </fieldset>
    </form>
  );
}
function RecoveryEmail({
  profile,
  finished,
}: {
  profile: SecurityProfile;
  finished: (notice: string) => Promise<void>;
}) {
  const [email, setEmail] = useState(profile.email ?? profile.suggestedEmail);
  const [current, setCurrent] = useState("");
  const [code, setCode] = useState("");
  const [requestId, setRequestId] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const lock = useRef(false);
  async function request(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    const id = crypto.randomUUID();
    try {
      await accountApi.verifyRequest(id, email, current);
      setRequestId(id);
      setCode("");
      setCurrent("");
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function verify(e: FormEvent) {
    e.preventDefault();
    if (lock.current || !requestId) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      await accountApi.verify(requestId, code);
      setCode("");
      await finished(
        "Correo de recuperación verificado. Entra de nuevo para continuar.",
      );
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <section
      className="users-panel account-email"
      aria-labelledby="recovery-email-title"
    >
      <h2 id="recovery-email-title">
        <Mail aria-hidden="true" />
        Mi correo de recuperación
      </h2>
      <p>Si olvidas tu contraseña, recibirás un código en este correo.</p>
      {profile.verifiedAt && (
        <p className="notice" role="status">
          Correo verificado: {profile.email}
        </p>
      )}
      {!profile.mailReady && (
        <p className="notice">
          El envío de correos todavía no está configurado. Puedes cambiar tu
          contraseña mientras se completa la configuración de Gmail.
        </p>
      )}
      {requestId ? (
        <form onSubmit={(e) => void verify(e)}>
          <fieldset disabled={busy}>
            <legend className="sr-only">Confirmar correo</legend>
            <p className="notice" role="status">
              Te enviaremos un código de seis números a {email}. Vence en 10
              minutos. Revisa también spam.
            </p>
            <div className="users-field">
              <label htmlFor="verify-code">Código recibido por correo</label>
              <input
                id="verify-code"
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
            <ErrorNotice error={error} />
            <div className="users-form-actions">
              <button className="button button-primary">
                {busy ? "Verificando…" : "Verificar mi correo"}
              </button>
              <button
                type="button"
                className="button button-quiet"
                onClick={() => {
                  setRequestId(null);
                  setCode("");
                  setError("");
                }}
              >
                Solicitar otro código
              </button>
            </div>
            <p className="account-help">
              Espera al menos un minuto entre códigos. Se permiten hasta tres
              por hora.
            </p>
          </fieldset>
        </form>
      ) : (
        <form onSubmit={(e) => void request(e)}>
          <fieldset disabled={busy || !profile.mailReady}>
            <legend className="sr-only">Correo de recuperación</legend>
            <div className="users-field">
              <label htmlFor="recovery-email">Mi correo electrónico</label>
              <input
                id="recovery-email"
                type="email"
                required
                maxLength={150}
                autoComplete="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
              />
            </div>
            <div className="users-field">
              <label htmlFor="email-current-password">
                Contraseña actual para confirmar el correo
              </label>
              <input
                id="email-current-password"
                type="password"
                required
                maxLength={128}
                autoComplete="current-password"
                value={current}
                onChange={(e) => setCurrent(e.target.value)}
              />
            </div>
            <ErrorNotice error={error} />
            <button className="button button-primary">
              {busy
                ? "Solicitando código…"
                : profile.verifiedAt
                  ? "Verificar un nuevo correo"
                  : "Enviar código para verificar mi correo"}
            </button>
          </fieldset>
        </form>
      )}
    </section>
  );
}
function AccountSettings() {
  const auth = useAuth();
  const navigate = useNavigate();
  const load = useCallback(() => accountApi.profile(), []);
  const { data, error, reload } = useResource("account-security", load);
  async function finished(notice: string) {
    await auth.refresh();
    navigate("/entrar", { replace: true, state: { notice } });
  }
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content users-content account-content">
        <Link className="back-link" to="/inicio">
          ← Volver a administración
        </Link>
        <div className="users-heading">
          <div>
            <h1>Mi cuenta y contraseña</h1>
            <p className="muted">Cuida tu acceso y prepara cómo recuperarlo.</p>
          </div>
        </div>
        {!data ? (
          <Pending error={error} retry={reload} />
        ) : (
          <>
            <p className="account-person">
              <strong>{data.fullName}</strong> · Usuario: {data.username}
            </p>
            <PasswordForm finished={finished} />
            <RecoveryEmail profile={data} finished={finished} />
          </>
        )}
      </main>
    </div>
  );
}
export function AccountPage() {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  return <AccountSettings />;
}
