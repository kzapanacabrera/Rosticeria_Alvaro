import { FormEvent, useCallback, useRef, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import { useAuth } from "../AuthProvider";
import { ErrorNotice, Pending } from "../../../shared/ui/Feedback";
import { useResource } from "../../../shared/hooks/useResource";
import { message } from "../../../shared/requestMessage";
import { ManagedUser, UserOptions, UserProfile } from "./types";
import { useUserOptions } from "./UsersLayout";
import { usersApi } from "./api";
import { PasswordFields, passwordProblem } from "./PasswordFields";

export function useManagementResult() {
  const auth = useAuth();
  const navigate = useNavigate();
  return async (user: ManagedUser, notice: string) => {
    if (user.id === auth.session?.user.id) {
      await auth.refresh();
      navigate("/entrar", {
        replace: true,
        state: {
          notice:
            "Tu acceso se actualizó. Vuelve a entrar con tus datos actuales.",
        },
      });
    } else navigate("/usuarios", { replace: true, state: { notice } });
  };
}
const jobs: Record<string, string> = {
  CAJERO:
    "Atención al cliente, sin acceso a costos ni administración de usuarios.",
  GERENTE: "Supervisión del trabajo del local.",
  ADMIN:
    "Puede administrar personas y catálogo si tiene este trabajo en todas las sucursales.",
};
function UserForm({
  initial,
  options,
}: {
  initial?: ManagedUser;
  options: UserOptions;
}) {
  const auth = useAuth();
  const navigate = useNavigate();
  const completed = useManagementResult();
  const lock = useRef(false);
  const defaultRole =
    options.roles.find((r) => r.code === "CAJERO")?.id ??
    options.roles[0]?.id ??
    "";
  const [form, setForm] = useState<UserProfile>({
    fullName: initial?.fullName ?? "",
    username: initial?.username ?? "",
    active: initial?.active ?? true,
    revision: initial?.revision ?? null,
    assignments: initial
      ? initial.assignments
          .filter((a) => a.active && a.branchActive)
          .map((a) => ({ branchId: a.branchId, roleId: a.roleId }))
      : auth.session?.activeBranch
        ? [{ branchId: auth.session.activeBranch.id, roleId: defaultRole }]
        : [],
  });
  const [password, setPassword] = useState("");
  const [repeat, setRepeat] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    setError("");
    if (!initial) {
      const problem = passwordProblem(password, repeat);
      if (problem) {
        setError(problem);
        return;
      }
    }
    if (form.active && !form.assignments.length) {
      setError(
        "Elige al menos una sucursal y un trabajo para este acceso activo.",
      );
      return;
    }
    lock.current = true;
    setBusy(true);
    try {
      const saved = initial
        ? await usersApi.update(initial.id, form)
        : await usersApi.create(form, password);
      setPassword("");
      setRepeat("");
      await completed(
        saved,
        initial
          ? "Acceso actualizado. Las sesiones anteriores de esa cuenta se cerrarán."
          : "Usuario creado. Ya puede entrar con su usuario y contraseña.",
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
      aria-label={initial ? "Editar acceso" : "Crear usuario"}
    >
      <fieldset disabled={busy}>
        <legend className="sr-only">Datos de acceso</legend>
        <div className="users-field">
          <label htmlFor="person-name">Nombre completo</label>
          <input
            id="person-name"
            required
            maxLength={150}
            value={form.fullName}
            onChange={(e) => setForm({ ...form, fullName: e.target.value })}
            autoComplete="off"
            placeholder="Nombre de la persona"
          />
        </div>
        <div className="users-field">
          <label htmlFor="person-username">Usuario para entrar</label>
          <input
            id="person-username"
            required
            minLength={3}
            maxLength={50}
            value={form.username}
            onChange={(e) => setForm({ ...form, username: e.target.value })}
            autoComplete="off"
            autoCapitalize="none"
            spellCheck={false}
            aria-describedby="username-help"
          />
          <p className="users-field-help" id="username-help">
            De 3 a 50 letras sin tildes, números, puntos o guiones. Cada persona
            tiene un usuario distinto.
          </p>
        </div>
        <section
          className="users-assignments"
          aria-labelledby="assignments-title"
        >
          <h2 id="assignments-title">¿Dónde trabajará?</h2>
          <p className="muted">
            Marca sus sucursales y elige qué trabajo tendrá en cada una.
          </p>
          {options.branches.map((branch) => {
            const assignment = form.assignments.find(
              (a) => a.branchId === branch.id,
            );
            const role = options.roles.find((r) => r.id === assignment?.roleId);
            return (
              <div className="users-branch" key={branch.id}>
                <label className="users-check">
                  <input
                    type="checkbox"
                    checked={!!assignment}
                    onChange={(e) =>
                      setForm({
                        ...form,
                        assignments: e.target.checked
                          ? [
                              ...form.assignments,
                              { branchId: branch.id, roleId: defaultRole },
                            ]
                          : form.assignments.filter(
                              (a) => a.branchId !== branch.id,
                            ),
                      })
                    }
                  />
                  {branch.name}
                </label>
                {assignment && (
                  <div className="users-field">
                    <label htmlFor={`job-${branch.id}`}>
                      Trabajo en {branch.name}
                    </label>
                    <select
                      id={`job-${branch.id}`}
                      required
                      value={assignment.roleId}
                      onChange={(e) =>
                        setForm({
                          ...form,
                          assignments: form.assignments.map((a) =>
                            a.branchId === branch.id
                              ? { ...a, roleId: e.target.value }
                              : a,
                          ),
                        })
                      }
                    >
                      {options.roles.map((r) => (
                        <option key={r.id} value={r.id}>
                          {r.name}
                        </option>
                      ))}
                    </select>
                    {role && (
                      <p className="users-field-help">{jobs[role.code]}</p>
                    )}
                  </div>
                )}
              </div>
            );
          })}
        </section>
        {!initial && (
          <PasswordFields
            initial
            password={password}
            repeat={repeat}
            change={setPassword}
            repeatChange={setRepeat}
          />
        )}
        <label className="users-check users-active">
          <input
            type="checkbox"
            checked={form.active}
            onChange={(e) => setForm({ ...form, active: e.target.checked })}
          />
          Permitir que esta persona entre al sistema
        </label>
        {initial && (
          <p className="users-field-help">
            Al desactivar el acceso o cambiar sus datos, se cerrarán sus
            sesiones anteriores. Su historial se conserva.
          </p>
        )}
        {initial?.id === options.currentUserId && (
          <p className="notice">
            Estás editando tu propia cuenta. Al guardar tendrás que volver a
            entrar.
          </p>
        )}
        <ErrorNotice error={error} />
        <div className="users-form-actions">
          <button className="button button-primary">
            {busy ? "Guardando…" : initial ? "Guardar acceso" : "Crear usuario"}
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
export function UserFormPage() {
  const options = useUserOptions();
  const { id } = useParams();
  const load = useCallback(
    () => (id ? usersApi.get(id) : Promise.resolve(null)),
    [id],
  );
  const { data, error, reload } = useResource(id ?? "new", load);
  return (
    <>
      <div className="users-heading">
        <div>
          <h1>{id ? "Editar acceso" : "Crear usuario"}</h1>
          <p className="muted">
            Nombre, trabajo y sucursal. El sistema prepara las opciones que
            podrá usar.
          </p>
        </div>
      </div>
      {data === undefined ? (
        <Pending error={error} retry={reload} />
      ) : (
        <UserForm
          key={id ?? "new"}
          initial={data ?? undefined}
          options={options}
        />
      )}
    </>
  );
}
