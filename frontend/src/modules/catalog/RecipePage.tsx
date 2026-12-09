import { MeasuredQuantity } from "../../shared/ui/MeasuredQuantity";
import { ConversionCalculator } from "../../shared/ui/ConversionCalculator";
import { DeleteButton } from "../../shared/ui/DeleteButton";
import { Combobox } from "../../shared/ui/Combobox";
import { loadAllPages } from "../../shared/loadAllPages";
import { useCallback, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { Plus, Trash2 } from "lucide-react";
import { catalogApi, ingredientApi } from "./api";
import { useCatalog } from "./CatalogLayout";
import { Ingredient, Recipe, RecipeLine } from "./types";
import {
  decimal,
  Denied,
  ErrorNotice,
  message,
  PageTitle,
  Pending,
  quantity,
  useResource,
} from "./ui";

const modalities: Record<string, string> = {
  TODAS: "Siempre",
  SALON: "Solo en mesa",
  PARA_LLEVAR: "Solo para llevar",
};
function IngredientPicker({ add }: { add: (ingredient: Ingredient) => void }) {
  const { branchId } = useCatalog();
  const [selected, setSelected] = useState("");
  const load = useCallback(
    () => loadAllPages((page) => ingredientApi.list(branchId, "", page, 100)),
    [branchId],
  );
  const { data, error, reload } = useResource(branchId, load);
  return (
    <section className="ingredient-picker" aria-label="Agregar ingredientes">
      <h3>Agregar un ingrediente</h3>
      <div className="field">
        <label htmlFor="recipe-search">Buscar ingrediente</label>
        <Combobox
          id="recipe-search"
          value={selected}
          placeholder="Ej.: pollo cocido"
          onChange={(value) => {
            setSelected(value);
            const ingredient = data?.find((item) => item.id === value);
            if (ingredient) add(ingredient);
          }}
          loading={!data && !error}
          error={error}
          onRetry={reload}
          options={(data ?? [])
            .filter((item) => item.active)
            .map((item) => ({
              value: item.id,
              label: `${item.name} (${item.unit})`,
            }))}
          footer={<Link to="/ingredientes/nuevo">Crear un ingrediente</Link>}
        />
      </div>
    </section>
  );
}
function RecipeEditor({
  initial,
  productId,
  done,
  changed,
}: {
  initial: Recipe;
  productId: string;
  done: () => void;
  changed: (recipe: Recipe) => void;
}) {
  const { branchId } = useCatalog();
  const lock = useRef(false);
  const [current, setCurrent] = useState(initial);
  const [description, setDescription] = useState(initial.description ?? "");
  const [lines, setLines] = useState<RecipeLine[]>(initial.lines);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const change = (index: number, patch: Partial<RecipeLine>) =>
    setLines((old) =>
      old.map((line, n) => (n === index ? { ...line, ...patch } : line)),
    );
  function add(i: Ingredient) {
    setError("");
    if (
      lines.some(
        (line) => line.ingredientId === i.id && line.modality === "TODAS",
      )
    ) {
      setError(
        "Ese ingrediente ya está en la receta. Puedes cambiar su cantidad.",
      );
      return;
    }
    setLines([
      ...lines,
      {
        ingredientId: i.id,
        name: i.name,
        unit: i.unit,
        nature: i.nature,
        ingredientActive: i.active,
        quantity: i.unit === "kg" || i.unit === "L" ? "" : "1",
        waste: "0",
        gross: i.unit === "kg" || i.unit === "L" ? "" : "1",
        modality: "TODAS",
        costPending: i.costPending,
      },
    ]);
  }
  async function save(publish = false) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    setSuccess("");
    try {
      const saved = await catalogApi.saveRecipe(
        branchId,
        productId,
        current,
        description,
        lines.map((l) => ({
          ingredientId: l.ingredientId,
          quantity: decimal(l.quantity),
          waste: decimal(l.waste),
          modality: l.modality,
        })),
      );
      setCurrent(saved);
      setLines(saved.lines);
      changed(saved);
      if (publish) {
        await catalogApi.publish(branchId, productId, saved);
        done();
      } else
        setSuccess(
          "Borrador guardado. Todavía no reemplaza la receta publicada.",
        );
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <section className="panel recipe-editor">
      <h2>Preparar versión {initial.version}</h2>
      <p className="muted">
        Indica lo que lleva <strong>una porción de este producto</strong>.
        Guarda el borrador mientras lo preparas.
      </p>
      <ConversionCalculator />
      <fieldset disabled={busy}>
        <legend className="sr-only">Ingredientes de la receta</legend>
        <div className="field">
          <label htmlFor="recipe-description">
            Nota de esta versión <span className="muted">(opcional)</span>
          </label>
          <input
            id="recipe-description"
            maxLength={2000}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
          />
        </div>
        <IngredientPicker add={add} />
        <div className="recipe-lines">
          {lines.map((line, index) => (
            <article
              className="recipe-line"
              key={`${line.ingredientId}-${index}`}
            >
              <div className="recipe-line-heading">
                <h3>{line.name}</h3>
                <button
                  type="button"
                  className="button button-quiet"
                  onClick={() => setLines(lines.filter((_, n) => n !== index))}
                  aria-label={`Quitar ${line.name}`}
                >
                  <Trash2 aria-hidden="true" />
                  Quitar
                </button>
              </div>
              {!line.ingredientActive && (
                <p className="notice notice-error">
                  Este ingrediente está desactivado. Reemplázalo antes de
                  publicar.
                </p>
              )}
              <div className="form-columns">
                <div className="field">
                  <MeasuredQuantity
                    id={`quantity-${index}`}
                    label={`Cantidad de ${line.name}`}
                    unit={line.unit}
                    value={line.quantity}
                    onChange={(value) => change(index, { quantity: value })}
                    quickPortions
                  />
                  {line.unit === "kg" && (
                    <p className="field-help">
                      Puedes elegir Gramos: 60 g equivalen a 0,06 kg y 100 g a
                      0,1 kg. Indica el ingrediente que sale del inventario por
                      plato; el peso cocido puede ser diferente.
                    </p>
                  )}
                  {line.unit === "u" && (
                    <p className="field-help">
                      Por cada porción: por ejemplo, 2 significa dos unidades de
                      este ingrediente. Puedes usar fracciones para pollo: 0,5
                      es medio, 0,25 es un cuarto y 0,125 es un octavo. Si lo
                      llevas por peso, usa kg.
                    </p>
                  )}
                  {line.unit === "u" && (
                    <div className="quantity-presets">
                      {[
                        ["1", "1 entero"],
                        ["0.5", "1/2"],
                        ["0.25", "1/4"],
                        ["0.125", "1/8"],
                      ].map(([value, label]) => (
                        <button
                          type="button"
                          className="button button-outline"
                          key={value}
                          aria-label={`${label} de ${line.name}`}
                          onClick={() => change(index, { quantity: value })}
                        >
                          {label}
                        </button>
                      ))}
                    </div>
                  )}
                </div>
                <div className="field">
                  <label htmlFor={`modality-${index}`}>
                    Cuándo se usa {line.name}
                  </label>
                  <select
                    id={`modality-${index}`}
                    value={line.modality}
                    onChange={(e) =>
                      change(index, { modality: e.target.value })
                    }
                  >
                    {Object.entries(modalities).map(([value, label]) => (
                      <option value={value} key={value}>
                        {label}
                      </option>
                    ))}
                  </select>
                </div>
              </div>
              <details>
                <summary>Pérdida al preparar</summary>
                <div className="field">
                  <label htmlFor={`waste-${index}`}>
                    Porcentaje de pérdida de {line.name}
                  </label>
                  <input
                    id={`waste-${index}`}
                    inputMode="decimal"
                    value={line.waste}
                    onChange={(e) => change(index, { waste: e.target.value })}
                  />
                  <p className="field-help">
                    Por ejemplo, cáscaras. Deja 0 si no corresponde. El sistema
                    calcula la cantidad bruta.
                  </p>
                </div>
              </details>
              {line.costPending && (
                <p className="field-help">
                  Costo pendiente: se conocerá al registrar compras en este
                  local.
                </p>
              )}
            </article>
          ))}
        </div>
        {lines.length === 0 && (
          <p className="empty-state">Agrega lo que lleva este producto.</p>
        )}
        <p className="notice">
          Al publicar, esta versión se usará en las nuevas ventas de todas las
          sucursales. La versión anterior y sus ventas se conservarán.
        </p>
        <ErrorNotice error={error} />
        {success && (
          <p className="notice notice-success" role="status">
            {success}
          </p>
        )}
        <div className="form-actions">
          <button
            type="button"
            className="button button-outline"
            disabled={busy}
            onClick={() => void save()}
          >
            {busy ? "Guardando…" : "Guardar borrador"}
          </button>
          <button
            type="button"
            className="button button-primary"
            disabled={busy || !lines.length}
            onClick={() => void save(true)}
          >
            Guardar y publicar
          </button>
        </div>
      </fieldset>
    </section>
  );
}
function RecipeScreen() {
  const { branchId } = useCatalog();
  const { id = "" } = useParams();
  const load = useCallback(
    () =>
      Promise.all([
        catalogApi.get(branchId, id),
        catalogApi.recipes(branchId, id),
      ]),
    [branchId, id],
  );
  const { data, error, reload } = useResource(id, load);
  const [draft, setDraft] = useState<Recipe | null>(null);
  const [busy, setBusy] = useState(false);
  const [actionError, setActionError] = useState("");
  const [published, setPublished] = useState(false);
  const [older, setOlder] = useState<Recipe[]>([]);
  const [endReached, setEndReached] = useState(false);
  async function more() {
    if (!data || busy) return;
    setBusy(true);
    setActionError("");
    try {
      const all = [...data[1], ...older];
      const next = await catalogApi.recipes(
        branchId,
        id,
        Math.min(...all.map((r) => r.version)),
      );
      setOlder([...older, ...next]);
      setEndReached(next.length < 20);
    } catch (e) {
      setActionError(message(e));
    } finally {
      setBusy(false);
    }
  }
  async function editVersion(recipe: Recipe) {
    if (busy) return;
    setBusy(true);
    setActionError("");
    setPublished(false);
    try {
      setDraft(await catalogApi.copyRecipe(branchId, id, recipe));
      document
        .querySelector(".recipe-editor")
        ?.scrollIntoView({ behavior: "smooth" });
    } catch (e) {
      setActionError(message(e));
    } finally {
      setBusy(false);
    }
  }
  async function start() {
    if (busy) return;
    setBusy(true);
    setActionError("");
    setPublished(false);
    try {
      setDraft(await catalogApi.draft(branchId, id));
    } catch (e) {
      setActionError(message(e));
    } finally {
      setBusy(false);
    }
  }
  if (!data) return <Pending error={error} retry={reload} />;
  if (data[0].saleMode === "DIRECTA")
    return (
      <section className="panel">
        <h1>Este producto se vende por unidad</h1>
        <p>
          Su vínculo de inventario está preparado. No necesitas crear una
          receta.
        </p>
        <Link
          className="button button-primary"
          to={`/productos/${id}/inventario`}
        >
          Cómo se descuenta del inventario
        </Link>
      </section>
    );
  const versions = [...data[1], ...older].map((r) =>
    draft?.id === r.id ? draft : r,
  );
  if (draft && !versions.some((r) => r.id === draft.id))
    versions.unshift(draft);
  const current = data[1].find((r) => r.state === "PUBLICADA");
  const editing = draft ?? data[1].find((r) => r.state === "BORRADOR");
  return (
    <>
      <Link className="back-link" to={`/productos/${id}`}>
        ← Volver al producto
      </Link>
      <PageTitle
        title={`Receta de ${data[0].name}`}
        description="La receta descuenta solo ingredientes con control automático. Los manuales se actualizan por conteo; los que no tienen control no mueven stock."
      />
      {published && (
        <p className="notice notice-success" role="status">
          Receta publicada. La versión anterior se conserva en el historial.
        </p>
      )}
      {editing ? (
        <RecipeEditor
          key={editing.id}
          initial={editing}
          productId={id}
          changed={setDraft}
          done={() => {
            setDraft(null);
            setPublished(true);
            setOlder([]);
            setEndReached(false);
            reload();
          }}
        />
      ) : (
        <section className="panel">
          <h2>
            {current
              ? `Versión ${current.version} publicada`
              : "Este producto aún no tiene receta"}
          </h2>
          <p className="muted">
            {current
              ? "Para cambiar las cantidades, prepara una nueva versión a partir de la actual."
              : "Agrega pollo cocido, guarniciones, bebida o envase según corresponda."}
          </p>
          <button
            className="button button-primary"
            disabled={busy}
            onClick={() => void start()}
          >
            <Plus aria-hidden="true" />
            {busy
              ? "Preparando…"
              : current
                ? "Crear nueva versión"
                : "Preparar receta"}
          </button>
          <ErrorNotice error={actionError} />
        </section>
      )}
      {versions.length > 0 && (
        <section className="recipe-history">
          <h2>Versiones guardadas</h2>
          {versions.map((r) => (
            <details className="panel" key={r.id}>
              <summary>
                Versión {r.version} ·{" "}
                {r.state === "PUBLICADA"
                  ? "En uso"
                  : r.state === "BORRADOR"
                    ? "Borrador"
                    : "Retirada"}
              </summary>
              <p>{r.description}</p>
              <div className="form-actions">
                <button
                  type="button"
                  className="button button-outline"
                  disabled={busy}
                  onClick={() => void editVersion(r)}
                >
                  Editar versión {r.version}
                </button>
                <DeleteButton
                  kind="receta"
                  name={`Versión ${r.version}`}
                  disabled={busy || r.state === "PUBLICADA"}
                  description="Se quitará de Versiones guardadas. Las ventas y sus consumos conservarán la receta original."
                  remove={() => catalogApi.archiveRecipe(branchId, id, r)}
                  onRemoved={() => {
                    setDraft(null);
                    setOlder([]);
                    setEndReached(false);
                    reload();
                  }}
                />
              </div>
              {r.state === "PUBLICADA" && (
                <p className="field-help">
                  Para eliminarla, publica primero una versión que la reemplace.
                </p>
              )}

              <ul>
                {r.lines.map((line, index) => (
                  <li key={index}>
                    <strong>{line.name}</strong> · {quantity(line.quantity)}{" "}
                    {line.unit} · {modalities[line.modality]}
                    {line.waste !== "0.00" &&
                      ` · Cantidad bruta: ${quantity(line.gross)} ${line.unit}`}
                  </li>
                ))}
              </ul>
            </details>
          ))}
          {!endReached && (older.length > 0 || data[1].length === 20) && (
            <button
              className="button button-outline"
              disabled={busy}
              onClick={() => void more()}
            >
              Ver versiones anteriores
            </button>
          )}
          <ErrorNotice error={actionError} />
        </section>
      )}
    </>
  );
}
export function RecipePage() {
  const { canManage } = useCatalog();
  return canManage ? <RecipeScreen /> : <Denied />;
}
