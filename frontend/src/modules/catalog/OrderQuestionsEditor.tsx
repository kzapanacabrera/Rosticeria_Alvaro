import { FormEvent, useRef, useState } from "react";
import { DeleteButton } from "../../shared/ui/DeleteButton";
import { ErrorNotice } from "../../shared/ui/Feedback";
import { message } from "../../shared/requestMessage";
import { productOptionsApi, ProductOptions, OptionGroup } from "./options";
export function OrderQuestionsEditor({
  branch,
  product,
  data,
  reload,
}: {
  branch: string;
  product: string;
  data: ProductOptions;
  reload: () => void;
}) {
  const [name, setName] = useState(""),
    [required, setRequired] = useState(true),
    [maximum, setMaximum] = useState(1),
    [editing, setEditing] = useState<string | undefined>(),
    [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  const lock = useRef(false);
  async function act(task: () => Promise<unknown>) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      await task();
      reload();
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
      lock.current = false;
    }
  }
  function edit(g: OptionGroup) {
    setEditing(g.id);
    setName(g.name);
    setRequired(g.minimum > 0);
    setMaximum(g.maximum);
  }
  async function save(e: FormEvent) {
    e.preventDefault();
    await act(async () => {
      await productOptionsApi.group(
        branch,
        product,
        { name, minimum: required ? 1 : 0, maximum, revision: data.revision },
        editing,
      );
      setName("");
      setEditing(undefined);
    });
  }
  return (
    <section className="panel">
      <h2>Preguntas al tomar el pedido</h2>
      <label className="check-field">
        <input
          type="checkbox"
          checked={data.enabled}
          disabled={busy}
          onChange={(e) =>
            void act(() =>
              productOptionsApi.enabled(
                branch,
                product,
                e.target.checked,
                data.revision,
              ),
            )
          }
        />
        Pedir estas opciones al agregar el producto
      </label>
      <p>
        Las respuestas se guardarán para atender el pedido y no aparecerán en
        los tickets nuevos del cliente. Todas las preferencias son sin recargo.
      </p>
      {(data.groups ?? [])
        .filter((g) => g.active)
        .map((g) => (
          <article key={g.id}>
            <h3>{g.name}</h3>
            <p>
              {g.minimum ? "Obligatoria" : "Opcional"} ·{" "}
              {g.maximum === 1
                ? "Una respuesta"
                : `Hasta ${g.maximum} respuestas`}
            </p>
            <div className="form-actions">
              <button
                className="button button-outline"
                type="button"
                disabled={busy}
                onClick={() => edit(g)}
              >
                Editar pregunta: {g.name}
              </button>
              <DeleteButton
                kind="grupo"
                name={g.name}
                disabled={busy}
                description="Se retirarán esta pregunta y sus respuestas de futuros pedidos. Se conserva el historial."
                remove={() =>
                  productOptionsApi.disableGroup(
                    branch,
                    product,
                    g.id,
                    data.revision,
                  )
                }
                onRemoved={reload}
              />
            </div>
          </article>
        ))}
      <form onSubmit={(e) => void save(e)} className="editor-form">
        <fieldset disabled={busy}>
          <legend>
            {editing ? "Editar pregunta" : "Agregar una pregunta"}
          </legend>
          <div className="field">
            <label htmlFor="question-name">Nombre de la pregunta</label>
            <input
              id="question-name"
              value={name}
              onChange={(e) => setName(e.target.value)}
              required
              maxLength={60}
              placeholder="Ej.: Acompañamiento o Presa"
            />
          </div>
          <label className="check-field">
            <input
              type="checkbox"
              checked={required}
              onChange={(e) => setRequired(e.target.checked)}
            />
            Es obligatorio elegir una respuesta
          </label>
          <div className="field">
            <label htmlFor="question-maximum">
              ¿Cuántas respuestas se pueden elegir?
            </label>
            <select
              id="question-maximum"
              value={maximum}
              onChange={(e) => setMaximum(Number(e.target.value))}
            >
              {[1, 2, 3, 4, 5, 6, 7, 8].map((n) => (
                <option key={n} value={n}>
                  {n === 1 ? "Solo una" : `Hasta ${n}`}
                </option>
              ))}
            </select>
          </div>
          <div className="form-actions">
            <button className="button button-outline">
              {busy ? "Guardando…" : "Guardar pregunta"}
            </button>
            {editing && (
              <button
                className="button button-quiet"
                type="button"
                onClick={() => {
                  setEditing(undefined);
                  setName("");
                }}
              >
                Cancelar edición de pregunta
              </button>
            )}
          </div>
        </fieldset>
      </form>
      <ErrorNotice error={error} />
    </section>
  );
}
