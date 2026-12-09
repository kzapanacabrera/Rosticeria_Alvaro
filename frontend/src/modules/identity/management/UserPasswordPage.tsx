import { FormEvent, useCallback, useRef, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { ErrorNotice, Pending } from "../../../shared/ui/Feedback";
import { useResource } from "../../../shared/hooks/useResource";
import { message } from "../../../shared/requestMessage";
import { ManagedUser } from "./types";
import { usersApi } from "./api";
import { useUserOptions } from "./UsersLayout";
import { useManagementResult } from "./UserFormPage";
import { PasswordFields, passwordProblem } from "./PasswordFields";
function PasswordForm({ user, self }: { user: ManagedUser; self: boolean }) {
  const completed = useManagementResult();
  const navigate = useNavigate();
  const lock = useRef(false);
  const [password, setPassword] = useState("");
  const [repeat, setRepeat] = useState("");
  const [current, setCurrent] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    const problem = passwordProblem(password, repeat);
    setError(problem);
    if (problem) return;
    lock.current = true;
    setBusy(true);
    try {
      const saved = await usersApi.password(
        user.id,
        user.revision,
        password,
        current,
      );
      setPassword("");
      setRepeat("");
      setCurrent("");
      await completed(
        saved,
        "Contraseña cambiada. Esa persona deberá volver a entrar con la nueva contraseña.",
      );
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
      onSubmit={submit}
      aria-label="Cambiar contraseña"
    >
      <fieldset disabled={busy}>
        <legend className="sr-only">Contraseña de acceso</legend>
        <h2>{user.fullName}</h2>
        <p className="muted">Usuario: {user.username}</p>
        <p className="notice">
          La contraseña anterior no se puede consultar. Al guardar una nueva, se
          cerrarán las sesiones anteriores de esta cuenta.
        </p>
        {self && (
          <div className="users-field">
            <label htmlFor="current-password">Tu contraseña actual</label>
            <input
              id="current-password"
              type="password"
              required
              maxLength={128}
              autoComplete="current-password"
              value={current}
              onChange={(e) => setCurrent(e.target.value)}
            />
          </div>
        )}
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
            className="button button-quiet"
            type="button"
            onClick={() => navigate("/usuarios")}
          >
            Volver a la lista
          </button>
        </div>
      </fieldset>
    </form>
  );
}
export function UserPasswordPage() {
  const options = useUserOptions();
  const { id = "" } = useParams();
  const load = useCallback(() => usersApi.get(id), [id]);
  const { data, error, reload } = useResource(id, load);
  return (
    <>
      <div className="users-heading">
        <div>
          <h1>Cambiar contraseña</h1>
          <p className="muted">
            Establece una nueva contraseña y comunícasela a esa persona de forma
            privada.
          </p>
        </div>
      </div>
      {data ? (
        <PasswordForm user={data} self={data.id === options.currentUserId} />
      ) : (
        <Pending error={error} retry={reload} />
      )}
    </>
  );
}
