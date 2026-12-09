import { useId, useState } from "react";
import { Eye, EyeOff } from "lucide-react";
export function passwordProblem(password: string, repeat: string) {
  if ([...password].length < 8)
    return "Usa una contraseña de al menos 8 caracteres. Puede ser una frase fácil de recordar.";
  if (
    password.length > 64 ||
    new TextEncoder().encode(password).length > 72 ||
    password.includes("\0")
  )
    return "La contraseña es demasiado larga o contiene caracteres no válidos. Usa una frase más corta.";
  if (password !== repeat)
    return "Las dos contraseñas no coinciden. Revisa lo que escribiste.";
  return "";
}
export function PasswordFields({
  password,
  repeat,
  change,
  repeatChange,
  initial = false,
}: {
  password: string;
  repeat: string;
  change: (value: string) => void;
  repeatChange: (value: string) => void;
  initial?: boolean;
}) {
  const id = useId();
  const [show, setShow] = useState(false);
  return (
    <section className="users-passwords" aria-labelledby={`${id}-title`}>
      <h2 id={`${id}-title`}>
        {initial ? "Su primera contraseña" : "Elige la nueva contraseña"}
      </h2>
      <p className="muted" id={`${id}-help`}>
        Usa al menos 8 caracteres. Una frase larga puede ser más fácil de
        recordar.
      </p>
      <div className="users-field">
        <label htmlFor={`${id}-password`}>
          {initial ? "Contraseña inicial" : "Nueva contraseña"}
        </label>
        <input
          id={`${id}-password`}
          type={show ? "text" : "password"}
          autoComplete="new-password"
          required
          minLength={8}
          maxLength={64}
          value={password}
          onChange={(e) => change(e.target.value)}
          aria-describedby={`${id}-help`}
        />
      </div>
      <div className="users-field">
        <label htmlFor={`${id}-repeat`}>Repetir contraseña</label>
        <input
          id={`${id}-repeat`}
          type={show ? "text" : "password"}
          autoComplete="new-password"
          required
          minLength={8}
          maxLength={64}
          value={repeat}
          onChange={(e) => repeatChange(e.target.value)}
        />
      </div>
      <button
        type="button"
        className="button button-quiet"
        onClick={() => setShow(!show)}
        aria-pressed={show}
      >
        {show ? <EyeOff aria-hidden="true" /> : <Eye aria-hidden="true" />}
        {show ? "Ocultar contraseñas" : "Mostrar contraseñas"}
      </button>
    </section>
  );
}
