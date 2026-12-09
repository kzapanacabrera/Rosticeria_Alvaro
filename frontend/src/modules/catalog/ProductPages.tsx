import { ProductPricingForm } from "./ProductPricingForm";
import { Combobox } from "../../shared/ui/Combobox";
import { FormEvent, useCallback, useRef, useState } from "react";
import {
  Link,
  useNavigate,
  useParams,
  useSearchParams,
} from "react-router-dom";
import { ApiError } from "../../api/client";
import { BookOpen, Camera, Pencil, Tag, SlidersHorizontal } from "lucide-react";
import { catalogApi } from "./api";
import { useCatalog } from "./CatalogLayout";
import { Category, Product, ProductInput } from "./types";
import {
  NewProductStockFields,
  emptyProductStock,
} from "./NewProductStockFields";
import { ArchiveProduct } from "./ArchiveProduct";
import {
  decimal,
  Denied,
  ErrorNotice,
  message,
  money,
  PageTitle,
  Pending,
  PhotoEditor,
  ProductImage,
  useResource,
} from "./ui";

export function ProductDetailPage() {
  const [searchParams] = useSearchParams();
  const { branchId, canManage, canPrice, branchName } = useCatalog();
  const { id = "" } = useParams();
  const load = useCallback(() => catalogApi.get(branchId, id), [branchId, id]);
  const { data, error, reload } = useResource(id, load);
  if (!data) return <Pending error={error} retry={reload} />;
  return (
    <>
      <Link className="back-link" to="/productos">
        ← Volver a productos
      </Link>
      <PageTitle title={data.name} description={data.categoryName} />
      {canManage && !data.recipeVersion && (
        <p className="notice">
          Pendiente de configurar inventario. Puedes venderlo; vincula
          ingredientes cuando quieras controlar cantidades.
        </p>
      )}
      {searchParams.has("recuperado") && (
        <p className="notice" role="status">
          Producto encontrado por su código. Revisa sus datos antes de crear
          otro.
        </p>
      )}
      <section className="panel product-detail">
        <div className="detail-photo">
          <ProductImage url={data.imageUrl} name={data.name} />
        </div>
        <div>
          <p className="eyebrow">
            PRECIO EN {branchName.toLocaleUpperCase("es")}
          </p>
          <p className="detail-price">
            {money(data.price)}
            {data.variablePrice && data.maximumPrice
              ? ` – ${money(data.maximumPrice)}`
              : ""}
          </p>
          <p>{data.description || "Sin descripción adicional."}</p>
          <p className="muted">
            {!data.configured
              ? "Aún no se ofrece en esta sucursal."
              : data.active && data.offered
                ? "Activo en esta sucursal."
                : "Pausado para nuevas ventas."}
          </p>
          <div className="detail-actions">
            {canPrice && (
              <Link className="button button-primary" to="precio">
                <Tag aria-hidden="true" />
                {data.configured
                  ? "Cambiar precio"
                  : "Ofrecer en esta sucursal"}
              </Link>
            )}
            {canManage && (
              <>
                <Link className="button button-outline" to="editar">
                  <Pencil aria-hidden="true" />
                  Editar producto
                </Link>
                <Link className="button button-outline" to="foto">
                  <Camera aria-hidden="true" />
                  Foto del producto
                </Link>
                <Link className="button button-outline" to="inventario">
                  <BookOpen aria-hidden="true" />
                  Cómo se descuenta del inventario
                </Link>
                {data.saleMode !== "DIRECTA" && (
                  <Link className="button button-outline" to="receta">
                    <BookOpen aria-hidden="true" />
                    Preparar receta
                  </Link>
                )}
                <Link className="button button-outline" to="opciones">
                  <SlidersHorizontal aria-hidden="true" />
                  Opciones del pedido
                </Link>
              </>
            )}
          </div>
        </div>
      </section>
      {canManage && <ArchiveProduct branch={branchId} product={data} />}
      {canManage && (
        <p className="help-note">
          El nombre, la foto y la receta se comparten entre sucursales. El
          precio se cambia solo en el local indicado.
        </p>
      )}
    </>
  );
}
function ProductForm({
  initial,
  categories: initialCategories,
}: {
  initial?: Product;
  categories: Category[];
}) {
  const { branchId, branchName, userId } = useCatalog();
  const navigate = useNavigate();
  const lock = useRef(false);
  const storageKey = `spiedo:producto:${userId ?? "catalogo"}:${branchId}`;
  const [creationCode, setCreationCode] = useState<string | null>(() => {
    if (initial) return null;
    try {
      return sessionStorage.getItem(storageKey);
    } catch {
      return null;
    }
  });
  const [uncertain, setUncertain] = useState(Boolean(creationCode));
  const [categories, setCategories] = useState(initialCategories);
  const [categoryName, setCategoryName] = useState("");
  const [adding, setAdding] = useState(false);
  const [form, setForm] = useState<ProductInput>({
    code:
      initial?.code ?? creationCode ?? `P-${crypto.randomUUID().slice(0, 12)}`,
    name: initial?.name ?? "",
    description: initial?.description ?? "",
    categoryId: initial?.categoryId ?? "",
    active: initial?.active ?? true,
    revision: initial?.revision ?? null,
  });
  const [price, setPrice] = useState("");
  const [stock, setStock] = useState(emptyProductStock);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  function clearCreation() {
    try {
      sessionStorage.removeItem(storageKey);
    } catch {
      /* Ya se confirmó el registro. */
    }
    setCreationCode(null);
  }
  async function checkCreation() {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      const found = await catalogApi.creation(
        branchId,
        creationCode ?? form.code,
      );
      clearCreation();
      if (found.archived) {
        setUncertain(false);
        setForm({
          ...form,
          code: `P-${crypto.randomUUID().slice(0, 12)}`,
          name: "",
          description: "",
        });
        setPrice("");
        setStock(emptyProductStock);
        setError(
          "Ese producto ya se había guardado y fue retirado del catálogo. Puedes crear otro.",
        );
      } else navigate(`/productos/${found.id}?recuperado=1`, { replace: true });
    } catch (ex) {
      if (ex instanceof ApiError && ex.status === 404) {
        setUncertain(false);
        setError(
          "Todavía no se encontró guardado. Completa o revisa sus datos y reintenta; conservaremos la misma identificación para evitar duplicados.",
        );
      } else setError(message(ex));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (uncertain) return;
    if (
      !initial &&
      stock.mode === "DIRECTA" &&
      stock.existing &&
      !stock.ingredient
    ) {
      setError("Elige el ingrediente que vincularás al producto.");
      return;
    }
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    let sending = false;
    try {
      if (!initial) {
        const code = creationCode ?? form.code.trim().toUpperCase();
        sessionStorage.setItem(storageKey, code);
        setCreationCode(code);
      }
      sending = true;
      const next = initial
        ? await catalogApi.update(branchId, initial.id, form)
        : stock.mode === "DIRECTA"
          ? await catalogApi.create(branchId, form, decimal(price), {
              ingredientId: stock.existing ? stock.ingredient!.id : null,
              nature: stock.nature,
              stockControl: stock.stockControl ?? "AUTOMATICO",
              initialQuantity:
                !stock.existing &&
                stock.recordInitial &&
                stock.stockControl !== "SIN_CONTROL"
                  ? stock.quantity
                  : null,
              costKnown: stock.costKnown,
              unitCost:
                !stock.existing &&
                stock.recordInitial &&
                stock.stockControl !== "SIN_CONTROL"
                  ? stock.costKnown
                    ? decimal(stock.cost)
                    : "0"
                  : null,
            })
          : await catalogApi.create(branchId, form, decimal(price));
      if (!initial) clearCreation();
      navigate(`/productos/${next.id}`, { replace: !initial });
    } catch (e) {
      if (!initial && sending) setUncertain(true);
      setError(
        !initial && !sending
          ? "Permite el almacenamiento de esta pestaña para recuperar el producto si se corta la conexión."
          : message(e),
      );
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
      const next = await catalogApi.category(branchId, categoryName);
      setCategories([...categories, next]);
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
    <>
      {!initial && uncertain && (
        <section className="panel">
          <h2>Comprobar producto</h2>
          <p>
            Una solicitud anterior necesita confirmación. Comprobaremos si el
            producto y sus existencias ya quedaron guardados.
          </p>
          <button
            className="button button-primary"
            disabled={busy}
            onClick={() => void checkCreation()}
          >
            {busy ? "Comprobando…" : "Comprobar producto"}
          </button>
        </section>
      )}
      <form
        className="panel editor-form"
        onSubmit={submit}
        aria-label={initial ? "Editar producto" : "Nuevo producto"}
      >
        <fieldset disabled={busy || uncertain}>
          <legend className="sr-only">Datos del producto</legend>
          <div className="field">
            <label htmlFor="product-name">Nombre del producto</label>
            <input
              id="product-name"
              required
              maxLength={150}
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              placeholder="Ej.: 1/4 pollo con papas"
              autoComplete="off"
            />
          </div>
          <div className="field">
            <label htmlFor="product-category">Categoría</label>
            <div className="inline-field">
              <Combobox
                id="product-category"
                required
                value={form.categoryId}
                onChange={(value) => setForm({ ...form, categoryId: value })}
                placeholder="Elige una categoría"
                options={categories.map((item) => ({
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
              <label htmlFor="new-category">Nombre de la nueva categoría</label>
              <input
                id="new-category"
                value={categoryName}
                maxLength={100}
                onChange={(e) => setCategoryName(e.target.value)}
                placeholder="Ej.: Pollos"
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
          {!initial && (
            <div className="field">
              <label htmlFor="product-price">Precio en {branchName} (Bs)</label>
              <input
                id="product-price"
                required
                inputMode="decimal"
                value={price}
                onChange={(e) => setPrice(e.target.value)}
                placeholder="Ej.: 25,00"
              />
              <p className="field-help">
                Después podrás fijar otro precio para las demás sucursales.
              </p>
            </div>
          )}
          {!initial && (
            <NewProductStockFields
              branch={branchId}
              value={stock}
              onChange={setStock}
            />
          )}
          <div className="field">
            <label htmlFor="product-description">
              Descripción <span className="muted">(opcional)</span>
            </label>
            <textarea
              id="product-description"
              maxLength={2000}
              rows={3}
              value={form.description}
              onChange={(e) =>
                setForm({ ...form, description: e.target.value })
              }
            />
          </div>
          <details>
            <summary>Más opciones</summary>
            <div className="field">
              <label htmlFor="product-code">Código del producto</label>
              <input
                id="product-code"
                disabled={!initial && Boolean(creationCode)}
                maxLength={40}
                required
                value={form.code}
                onChange={(e) => setForm({ ...form, code: e.target.value })}
              />
              <p className="field-help">
                Ya está preparado. Puedes conservarlo.
              </p>
            </div>
            <label className="check-field">
              <input
                type="checkbox"
                checked={form.active}
                onChange={(e) => setForm({ ...form, active: e.target.checked })}
              />
              Producto activo en el catálogo compartido
            </label>
          </details>
          {!initial && (
            <p className="notice">
              {stock.mode === "DIRECTA"
                ? "Después de guardarlo podrás añadir su foto. No necesita receta de preparación."
                : "Después de guardarlo podrás venderlo y añadir su foto. La receta o el vínculo se pueden configurar después."}
            </p>
          )}
          <ErrorNotice error={error} />
          <div className="form-actions">
            <button className="button button-primary">
              {busy ? "Guardando…" : "Guardar producto"}
            </button>
            <Link
              className="button button-quiet"
              to={initial ? `/productos/${initial.id}` : "/productos"}
            >
              Volver
            </Link>
          </div>
        </fieldset>
      </form>
    </>
  );
}
export function ProductFormPage() {
  const { branchId, canManage } = useCatalog();
  const { id } = useParams();
  const load = useCallback(
    () =>
      Promise.all([
        catalogApi.categories(branchId),
        id ? catalogApi.get(branchId, id) : Promise.resolve(undefined),
      ]),
    [branchId, id],
  );
  const { data, error, reload } = useResource(id ?? "new", load);
  if (!canManage) return <Denied />;
  if (!data) return <Pending error={error} retry={reload} />;
  return (
    <>
      <PageTitle
        title={id ? "Editar producto" : "Nuevo producto"}
        description="Un nombre claro ayuda a atender sin confusiones."
      />
      <ProductForm
        key={`${branchId}|${id ?? "new"}`}
        initial={data[1]}
        categories={data[0]}
      />
    </>
  );
}
export function ProductPricePage() {
  const { branchId, canPrice } = useCatalog();
  const { id = "" } = useParams();
  const load = useCallback(() => catalogApi.get(branchId, id), [branchId, id]);
  const { data, error, reload } = useResource(id, load);
  if (!canPrice) return <Denied />;
  return (
    <>
      <PageTitle
        title="Precio de esta sucursal"
        description="Comprueba el local antes de guardar."
      />
      {data ? (
        <ProductPricingForm product={data} />
      ) : (
        <Pending error={error} retry={reload} />
      )}
    </>
  );
}
export function ProductPhotoPage() {
  const { branchId, canManage } = useCatalog();
  const { id = "" } = useParams();
  const load = useCallback(() => catalogApi.get(branchId, id), [branchId, id]);
  const { data, error, reload } = useResource(id, load);
  const [updated, setUpdated] = useState<Product | null>(null);
  if (!canManage) return <Denied />;
  const product = updated ?? data;
  return (
    <>
      <Link className="back-link" to={`/productos/${id}`}>
        ← Volver al producto
      </Link>
      <PageTitle
        title="Foto del producto"
        description="Esta misma foto se usará al tomar pedidos."
      />
      {product ? (
        <PhotoEditor
          record={product}
          name={product.name}
          url={catalogApi.photoUrl(branchId, id)}
          saved={setUpdated}
        />
      ) : (
        <Pending error={error} retry={reload} />
      )}
    </>
  );
}
