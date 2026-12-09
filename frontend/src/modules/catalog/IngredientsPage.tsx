import {
  StockControlField,
  stockControlNames,
} from "../inventory/StockControlField";
import { ConversionCalculator } from "../../shared/ui/ConversionCalculator";
import { DeleteButton } from "../../shared/ui/DeleteButton";
import { Combobox } from "../../shared/ui/Combobox";
import { FormEvent, useCallback, useRef, useState } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { Camera, Plus, Search } from "lucide-react";
import { ingredientApi } from "./api";
import { useCatalog } from "./CatalogLayout";
import { Ingredient, IngredientInput, IngredientOptions } from "./types";
import {
  Denied,
  ErrorNotice,
  message,
  PageTitle,
  Pager,
  Pending,
  PhotoEditor,
  ProductImage,
  useResource,
} from "./ui";

const natureNames: Record<string, string> = {
  CRUDO: "Materia prima",
  ELABORADO: "Alimento preparado",
  ENVASE: "Envase o empaque",
  BEBIDA: "Bebida",
};
function IngredientList() {
  const { branchId } = useCatalog();
  const [search, setSearch] = useState("");
  const [query, setQuery] = useState("");
  const [page, setPage] = useState(0);
  const [includeInactive, setIncludeInactive] = useState(false);
  const [notice, setNotice] = useState("");
  const load = useCallback(
    () => ingredientApi.list(branchId, query, page, 24, includeInactive),
    [branchId, query, page, includeInactive],
  );
  const { data, error, reload } = useResource(
    `${branchId}|${query}|${page}|${includeInactive}`,
    load,
  );
  return (
    <>
      <PageTitle
        title="Ingredientes y envases"
        description="Administra los ingredientes y envases que utilizas en recetas, compras e inventario."
        action={
          <Link className="button button-primary" to="/ingredientes/nuevo">
            <Plus aria-hidden="true" />
            Nuevo ingrediente
          </Link>
        }
      />
      <Link className="button button-outline" to="/ingredientes/categorias">
        Administrar categorías
      </Link>
      <ConversionCalculator />
      {notice && (
        <p className="notice notice-success" role="status">
          {notice}
        </p>
      )}
      <label className="check-field">
        <input
          type="checkbox"
          checked={includeInactive}
          onChange={(event) => {
            setIncludeInactive(event.target.checked);
            setPage(0);
          }}
        />
        Mostrar ingredientes inactivos
      </label>
      <form
        className="search-bar"
        role="search"
        onSubmit={(e) => {
          e.preventDefault();
          setQuery(search);
          setPage(0);
        }}
      >
        <div>
          <label htmlFor="ingredient-search">Buscar ingrediente o envase</label>
          <input
            id="ingredient-search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            maxLength={100}
            placeholder="Ej.: pollo cocido, papas, caja"
          />
        </div>
        <button className="button button-outline">
          <Search aria-hidden="true" />
          Buscar
        </button>
      </form>
      {!data ? (
        <Pending error={error} retry={reload} />
      ) : (
        <>
          {!data.items.length ? (
            <div className="empty-state">
              <h2>No hay ingredientes para mostrar</h2>
              <p>
                Crea el pollo cocido, las guarniciones y los envases que usas.
              </p>
            </div>
          ) : (
            <div className="ingredient-list">
              {data.items.map((i) => (
                <article className="ingredient-card" key={i.id}>
                  <div className="ingredient-photo">
                    <ProductImage url={i.imageUrl} name={i.name} />
                  </div>
                  <div>
                    <h2>{i.name}</h2>
                    <p className="muted">
                      {natureNames[i.nature]} · Unidad: {i.unit}
                      <span>
                        {" "}
                        · {stockControlNames[i.stockControl ?? "AUTOMATICO"]}
                      </span>
                    </p>
                    <span className="tag">
                      {!i.active
                        ? "Desactivado"
                        : i.costPending
                          ? "Costo pendiente de compra"
                          : "Configurado"}
                    </span>
                  </div>
                  <div className="ingredient-actions">
                    <Link
                      className="button button-outline"
                      to={`/ingredientes/${i.id}`}
                    >
                      Editar
                    </Link>
                    <Link
                      className="button button-quiet"
                      to={`/ingredientes/${i.id}/foto`}
                      aria-label={`Foto de ${i.name}`}
                    >
                      <Camera aria-hidden="true" />
                      Foto
                    </Link>
                    {i.active && (
                      <DeleteButton
                        name={i.name}
                        kind="ingrediente"
                        description="Se quitará de ingredientes activos. Sus compras y movimientos se conservarán. Debe estar sin existencias y sin usos en recetas o preferencias actuales. Puedes volver a habilitarlo desde Mostrar ingredientes inactivos."
                        remove={() =>
                          ingredientApi.remove(branchId, i.id, i.revision)
                        }
                        onRemoved={() => {
                          setNotice("Ingrediente eliminado de activos.");
                          setPage(0);
                          reload();
                        }}
                      />
                    )}
                  </div>
                </article>
              ))}
            </div>
          )}
          <Pager
            page={page}
            count={data.items.length}
            size={24}
            total={data.total}
            change={setPage}
          />
        </>
      )}
    </>
  );
}
export function IngredientsPage() {
  const { canManage } = useCatalog();
  return canManage ? <IngredientList /> : <Denied />;
}
function IngredientForm({
  initial,
  options: initialOptions,
}: {
  initial?: Ingredient;
  options: IngredientOptions;
}) {
  const { branchId } = useCatalog();
  const navigate = useNavigate();
  const lock = useRef(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [options, setOptions] = useState(initialOptions);
  const [categoryName, setCategoryName] = useState("");
  const [adding, setAdding] = useState(false);
  const [form, setForm] = useState<IngredientInput>({
    code: initial?.code ?? `I-${crypto.randomUUID().slice(0, 12)}`,
    name: initial?.name ?? "",
    description: initial?.description ?? "",
    categoryId: initial?.categoryId ?? "",
    unitId: initial?.unitId ?? "",
    nature: initial?.nature ?? "CRUDO",
    active: initial?.active ?? true,
    stockControl: initial?.stockControl ?? "AUTOMATICO",
    revision: initial?.revision ?? null,
  });
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      if (initial) await ingredientApi.update(branchId, initial.id, form);
      else await ingredientApi.create(branchId, form);
      navigate("/ingredientes");
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function addCategory() {
    if (busy || !categoryName.trim()) return;
    setBusy(true);
    setError("");
    try {
      const next = await ingredientApi.category(branchId, categoryName);
      setOptions({
        ...options,
        categories: [
          ...options.categories,
          { ...next, symbol: null, decimals: true },
        ],
      });
      setForm({ ...form, categoryId: next.id });
      setCategoryName("");
      setAdding(false);
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }
  return (
    <form
      className="panel editor-form"
      onSubmit={submit}
      aria-label="Datos del ingrediente"
    >
      <ConversionCalculator />
      <fieldset disabled={busy}>
        <legend className="sr-only">Datos del ingrediente</legend>
        <div className="field">
          <label htmlFor="ingredient-name">Nombre del ingrediente</label>
          <input
            id="ingredient-name"
            required
            maxLength={150}
            value={form.name}
            onChange={(e) => setForm({ ...form, name: e.target.value })}
            placeholder="Ej.: Pollo cocido"
          />
        </div>
        <div className="field">
          <label htmlFor="ingredient-category">Categoría</label>
          <div className="inline-field">
            <Combobox
              id="ingredient-category"
              required
              value={form.categoryId}
              onChange={(value) => setForm({ ...form, categoryId: value })}
              placeholder="Elige una categoría"
              options={options.categories.map((item) => ({
                value: item.id,
                label: item.name,
              }))}
            />
            <button
              type="button"
              className="button button-outline"
              onClick={() => setAdding(!adding)}
            >
              Nueva categoría
            </button>
          </div>
        </div>
        {adding && (
          <div className="inline-editor">
            <label htmlFor="new-ingredient-category">
              Nombre de la nueva categoría
            </label>
            <input
              id="new-ingredient-category"
              maxLength={100}
              value={categoryName}
              onChange={(e) => setCategoryName(e.target.value)}
            />
            <button
              type="button"
              className="button button-outline"
              disabled={!categoryName.trim()}
              onClick={() => void addCategory()}
            >
              Guardar categoría
            </button>
          </div>
        )}
        <div className="form-columns">
          <div className="field">
            <label htmlFor="ingredient-unit">Unidad para contar o medir</label>
            <Combobox
              id="ingredient-unit"
              required
              disabled={!!initial}
              value={form.unitId}
              onChange={(value) => setForm({ ...form, unitId: value })}
              placeholder="Elige una unidad"
              options={options.units.map((item) => ({
                value: item.id,
                label: `${item.name} (${item.symbol})`,
              }))}
            />
            <p className="field-help">
              Para arroz o papas por peso, elige Kilogramo: podrás comprar 20
              kg, 50 kg u otra cantidad y anotar gramos al preparar la receta.
              Para bebidas por volumen, Litro; para botellas o piezas, Unidad.
              La unidad elegida se conserva para proteger tus existencias.
            </p>
          </div>
          <div className="field">
            <label htmlFor="ingredient-nature">Tipo de ingrediente</label>
            <select
              id="ingredient-nature"
              disabled={!!initial}
              value={form.nature}
              onChange={(e) => setForm({ ...form, nature: e.target.value })}
            >
              {Object.entries(natureNames).map(([key, label]) => (
                <option key={key} value={key}>
                  {label}
                </option>
              ))}
            </select>
          </div>
        </div>
        <StockControlField
          value={form.stockControl}
          change={(stockControl) => setForm({ ...form, stockControl })}
        />
        <div className="field">
          <label htmlFor="ingredient-description">
            Descripción <span className="muted">(opcional)</span>
          </label>
          <textarea
            id="ingredient-description"
            rows={3}
            maxLength={2000}
            value={form.description}
            onChange={(e) => setForm({ ...form, description: e.target.value })}
          />
        </div>
        <details>
          <summary>Más opciones</summary>
          <div className="field">
            <label htmlFor="ingredient-code">Código</label>
            <input
              id="ingredient-code"
              required
              maxLength={40}
              value={form.code}
              onChange={(e) => setForm({ ...form, code: e.target.value })}
            />
          </div>

          <label className="check-field">
            <input
              type="checkbox"
              checked={form.active}
              onChange={(e) => setForm({ ...form, active: e.target.checked })}
            />
            Ingrediente activo
          </label>
        </details>
        {initial && (
          <p className="field-help">
            La unidad y el tipo se conservan para proteger el historial. Puedes
            cambiar el nombre, la categoría y la foto.
          </p>
        )}
        <ErrorNotice error={error} />
        {initial?.active && (
          <DeleteButton
            name={initial.name}
            kind="ingrediente"
            disabled={busy}
            description="Se quitará de activos conservando su historial. No puede tener existencias ni usos en recetas o preferencias actuales."
            remove={() =>
              ingredientApi.remove(branchId, initial.id, initial.revision)
            }
            onRemoved={() => navigate("/ingredientes")}
          />
        )}
        <div className="form-actions">
          <button className="button button-primary">
            {busy ? "Guardando…" : "Guardar ingrediente"}
          </button>
          <Link className="button button-quiet" to="/ingredientes">
            Volver
          </Link>
        </div>
      </fieldset>
    </form>
  );
}
function IngredientEditor() {
  const { branchId } = useCatalog();
  const { id } = useParams();
  const load = useCallback(
    () =>
      Promise.all([
        ingredientApi.options(branchId),
        id ? ingredientApi.get(branchId, id) : Promise.resolve(undefined),
      ]),
    [branchId, id],
  );
  const { data, error, reload } = useResource(id ?? "new", load);
  return (
    <>
      <PageTitle
        title={id ? "Editar ingrediente" : "Nuevo ingrediente"}
        description="Guarda primero sus datos; después podrás agregar su foto."
      />
      {data ? (
        <IngredientForm initial={data[1]} options={data[0]} />
      ) : (
        <Pending error={error} retry={reload} />
      )}
    </>
  );
}
export function IngredientFormPage() {
  const { canManage } = useCatalog();
  return canManage ? <IngredientEditor /> : <Denied />;
}
function IngredientPhoto() {
  const { branchId } = useCatalog();
  const { id = "" } = useParams();
  const load = useCallback(
    () => ingredientApi.get(branchId, id),
    [branchId, id],
  );
  const { data, error, reload } = useResource(id, load);
  const [updated, setUpdated] = useState<Ingredient | null>(null);
  const record = updated ?? data;
  return (
    <>
      <Link className="back-link" to="/ingredientes">
        ← Volver a ingredientes
      </Link>
      <PageTitle
        title="Foto del ingrediente"
        description="La usarás también para reconocerlo en el inventario."
      />
      {record ? (
        <>
          <h2 className="photo-name">{record.name}</h2>
          <PhotoEditor
            record={record}
            name={record.name}
            url={ingredientApi.photoUrl(branchId, id)}
            saved={setUpdated}
          />
        </>
      ) : (
        <Pending error={error} retry={reload} />
      )}
    </>
  );
}
export function IngredientPhotoPage() {
  const { canManage } = useCatalog();
  return canManage ? <IngredientPhoto /> : <Denied />;
}
