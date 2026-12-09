import { OrderQuestionsEditor } from "./OrderQuestionsEditor";
import { MeasuredQuantity } from "../../shared/ui/MeasuredQuantity";
import { DeleteButton } from "../../shared/ui/DeleteButton";
import { Combobox } from "../../shared/ui/Combobox";
import { loadAllPages } from "../../shared/loadAllPages";
import { FormEvent, useCallback, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import client from "../../api/client";
import { useCatalog } from "./CatalogLayout";
import { OptionInput, ConfiguredOption, productOptionsApi } from "./options";
import { IngredientPage } from "./types";
import {
  Denied,
  ErrorNotice,
  message,
  PageTitle,
  Pending,
  useResource,
} from "./ui";

const blank: OptionInput = {
  name: "",
  kind: "PREFERENCIA",
  exclusiveGroup: null,
  ingredientId: "",
  quantity: "",
  groupId: null,
  replacedIngredientId: null,
};
const presets = [
  { name: "Pechuga", kind: "PREFERENCIA", exclusiveGroup: "CORTE" },
  { name: "Pierna", kind: "PREFERENCIA", exclusiveGroup: "CORTE" },
  { name: "Papas bien doradas", kind: "PREFERENCIA", exclusiveGroup: null },
  { name: "Sin ensalada", kind: "OMITIR", exclusiveGroup: null },
  { name: "Ají extra", kind: "EXTRA", exclusiveGroup: null },
] as const;
export function ProductOptionsPage() {
  const { branchId, canManage } = useCatalog();
  const { id = "" } = useParams();
  const load = useCallback(
    () => productOptionsApi.get(branchId, id),
    [branchId, id],
  );
  const resource = useResource(`${branchId}|${id}`, load, true);
  const [form, setForm] = useState<OptionInput>(blank);
  const [editing, setEditing] = useState<string | undefined>();
  const [includeInactive, setIncludeInactive] = useState(false);
  const ingredientsLoad = useCallback(
    () =>
      loadAllPages(
        async (page) =>
          (
            await client.get<IngredientPage>(
              `/api/v1/ingredients/${branchId}`,
              { params: { page, size: 100 } },
            )
          ).data,
      ),
    [branchId],
  );
  const ingredients = useResource(branchId, ingredientsLoad);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const lock = useRef(false);
  async function save(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      await productOptionsApi.save(
        branchId,
        id,
        { ...form, quantity: form.quantity.trim().replace(",", ".") },
        editing,
      );
      setForm({ ...blank, groupId: form.groupId ?? null });
      setEditing(undefined);
      setNotice(
        "Preferencia guardada. Ya está disponible para nuevos pedidos.",
      );
      resource.reload();
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  function edit(option: ConfiguredOption) {
    setEditing(option.id);
    setForm({
      name: option.name,
      kind: option.kind,
      exclusiveGroup: option.exclusiveGroup,
      ingredientId: option.ingredientId ?? "",
      quantity: option.quantity ?? "",
      groupId: option.groupId ?? null,
      replacedIngredientId: option.replacedIngredientId ?? null,
    });
    setNotice("");
  }
  if (!canManage) return <Denied />;
  if (!resource.data)
    return <Pending error={resource.error} retry={resource.reload} />;
  return (
    <>
      <Link className="back-link" to={`/productos/${id}`}>
        ← Volver al producto
      </Link>
      <PageTitle title="Opciones del pedido" description={resource.data.name} />
      <OrderQuestionsEditor
        branch={branchId}
        product={id}
        data={resource.data}
        reload={resource.reload}
      />
      <p className="notice">
        Agrega las respuestas de cada pregunta. Las indicaciones sin grupo
        seguirán siendo opcionales y sin recargo.
      </p>
      {notice && (
        <p className="notice notice-success" role="status">
          {notice}
        </p>
      )}
      <form
        className="panel editor-form"
        onSubmit={(e) => void save(e)}
        aria-label="Configurar preferencia"
      >
        <fieldset disabled={busy}>
          <legend className="sr-only">Datos de la preferencia</legend>
          <h2>{editing ? "Editar preferencia" : "Agregar una preferencia"}</h2>
          <div className="option-presets">
            {presets.map((p) => (
              <button
                key={p.name}
                className="button button-outline"
                type="button"
                onClick={() => {
                  setEditing(undefined);
                  setForm({
                    ...blank,
                    ...p,
                    groupId: form.groupId ?? null,
                    exclusiveGroup: form.groupId ? null : p.exclusiveGroup,
                  });
                  setError("");
                }}
              >
                {p.name}
              </button>
            ))}
          </div>
          <div className="field">
            <label htmlFor="option-question">Pregunta a la que pertenece</label>
            <Combobox
              id="option-question"
              value={form.groupId ?? ""}
              required={form.kind === "SUSTITUIR"}
              placeholder="Sin grupo: indicación opcional"
              onChange={(value) =>
                setForm({
                  ...form,
                  groupId: value || null,
                  exclusiveGroup: null,
                })
              }
              options={(resource.data.groups ?? [])
                .filter((g) => g.active)
                .map((g) => ({ value: g.id, label: g.name }))}
            />
            <p className="field-help">
              Para ofrecer arroz o fideo, crea la pregunta Acompañamiento y
              asigna ambas respuestas a ella.
            </p>
          </div>
          <div className="field">
            <label htmlFor="option-name">Nombre del botón</label>
            <input
              id="option-name"
              required
              maxLength={100}
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
            />
          </div>
          <div className="field">
            <label htmlFor="option-kind">¿Qué cambia al elegirlo?</label>
            <select
              id="option-kind"
              value={form.kind}
              onChange={(e) =>
                setForm({
                  ...form,
                  kind: e.target.value as OptionInput["kind"],
                  exclusiveGroup: null,
                  ingredientId: "",
                  quantity: "",
                })
              }
            >
              <option value="PREFERENCIA">
                Solo una indicación del pedido
              </option>
              <option value="OMITIR">
                Retirar un ingrediente de la receta
              </option>
              <option value="EXTRA">
                Agregar una cantidad extra de ingrediente
              </option>
              <option value="SUSTITUIR">
                Cambiar un ingrediente por otro (arroz por fideo)
              </option>
            </select>
          </div>
          {form.kind === "PREFERENCIA" ? (
            form.groupId ? (
              <p className="field-help">
                Se guarda la indicación y se conserva el consumo de la receta.
              </p>
            ) : (
              <label className="check-field">
                <input
                  type="checkbox"
                  checked={form.exclusiveGroup === "CORTE"}
                  onChange={(e) =>
                    setForm({
                      ...form,
                      exclusiveGroup: e.target.checked ? "CORTE" : null,
                    })
                  }
                />
                Es una elección de corte (Pechuga o Pierna)
              </label>
            )
          ) : (
            <>
              {form.kind === "SUSTITUIR" && (
                <div className="field">
                  <label htmlFor="option-replaced">
                    Ingrediente de la receta que se reemplaza
                  </label>
                  <Combobox
                    id="option-replaced"
                    required
                    value={form.replacedIngredientId ?? ""}
                    onChange={(v) =>
                      setForm({ ...form, replacedIngredientId: v || null })
                    }
                    placeholder="Ej.: arroz de la receta"
                    options={(ingredients.data ?? [])
                      .filter((i) => i.active)
                      .map((i) => ({
                        value: i.id,
                        label: `${i.name} (${i.unit})`,
                      }))}
                  />
                </div>
              )}
              <div className="field">
                <label htmlFor="option-ingredient">
                  {form.kind === "SUSTITUIR"
                    ? "Ingrediente que se usará en su lugar"
                    : "Ingrediente que cambia"}
                </label>
                <Combobox
                  id="option-ingredient"
                  required
                  value={form.ingredientId}
                  selectedLabel={
                    resource.data.options?.find(
                      (option) => option.id === editing,
                    )?.ingredientName ?? "Ingrediente seleccionado"
                  }
                  onChange={(value) =>
                    setForm({ ...form, ingredientId: value, quantity: "" })
                  }
                  placeholder="Elige el ingrediente"
                  loading={!ingredients.data && !ingredients.error}
                  error={ingredients.error}
                  onRetry={ingredients.reload}
                  options={(ingredients.data ?? [])
                    .filter((item) => item.active)
                    .map((item) => ({
                      value: item.id,
                      label: `${item.name} (${item.unit})`,
                    }))}
                  footer={
                    <Link to="/ingredientes/nuevo">Crear un ingrediente</Link>
                  }
                />
              </div>
              {form.kind === "EXTRA" || form.kind === "SUSTITUIR" ? (
                <MeasuredQuantity
                  key={form.ingredientId}
                  id="option-quantity"
                  label={
                    form.kind === "SUSTITUIR"
                      ? "Cantidad por porción del nuevo ingrediente"
                      : "Cantidad extra por porción"
                  }
                  unit={
                    ingredients.data?.find((i) => i.id === form.ingredientId)
                      ?.unit ?? "u"
                  }
                  value={form.quantity}
                  onChange={(value) => setForm({ ...form, quantity: value })}
                />
              ) : (
                <p className="field-help">
                  Se retira la cantidad que indique la receta vigente para la
                  modalidad del pedido.
                </p>
              )}
            </>
          )}
          <ErrorNotice error={error} />
          <div className="form-actions">
            <button className="button button-primary">
              {busy ? "Guardando…" : "Guardar preferencia"}
            </button>
            {editing && (
              <button
                className="button button-quiet"
                type="button"
                onClick={() => {
                  setEditing(undefined);
                  setForm(blank);
                }}
              >
                Cancelar edición
              </button>
            )}
          </div>
        </fieldset>
      </form>
      <label className="check-field">
        <input
          type="checkbox"
          checked={includeInactive}
          onChange={(event) => setIncludeInactive(event.target.checked)}
        />
        Mostrar preferencias inactivas
      </label>
      <section
        aria-label="Preferencias configuradas"
        className="configured-options"
      >
        {resource.data.options
          .filter((option) => includeInactive || option.active)
          .map((option) => (
            <article className="panel" key={option.id}>
              <h2>{option.name}</h2>
              <p>
                {option.kind === "SUSTITUIR"
                  ? `Cambiar ${option.replacedIngredientName ?? "ingrediente de la receta"} por ${option.quantity} ${option.unit} de ${option.ingredientName}`
                  : option.kind === "OMITIR"
                    ? `Retirar ${option.ingredientName}`
                    : option.kind === "EXTRA"
                      ? `Agregar ${option.quantity} ${option.unit} de ${option.ingredientName}`
                      : "Indicación del pedido"}{" "}
                · Sin recargo
              </p>
              {option.active ? (
                <div className="form-actions">
                  <button
                    className="button button-outline"
                    disabled={busy}
                    onClick={() => edit(option)}
                  >
                    Editar
                  </button>
                  <DeleteButton
                    name={option.name}
                    kind="preferencia"
                    disabled={busy}
                    description="Se quitará de las opciones para nuevos pedidos. Los tickets y consumos anteriores conservarán esta preferencia."
                    remove={() =>
                      productOptionsApi.disable(branchId, id, option.id)
                    }
                    onRemoved={() => {
                      if (editing === option.id) {
                        setEditing(undefined);
                        setForm(blank);
                      }
                      setNotice(
                        "Preferencia eliminada de las opciones activas.",
                      );
                      resource.reload();
                    }}
                  />
                </div>
              ) : (
                <p className="tag">
                  Inactiva · Se conserva en pedidos anteriores
                </p>
              )}
            </article>
          ))}
      </section>
    </>
  );
}
