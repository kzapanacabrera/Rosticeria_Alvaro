import { stockControlNames } from "../inventory/StockControlField";
import { FormEvent, useCallback, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
import { useCatalog } from "./CatalogLayout";
import { catalogApi, ingredientApi } from "./api";
import { Product } from "./types";
import { IngredientPicker, IngredientChoice } from "../inventory";
import {
  decimal,
  Denied,
  ErrorNotice,
  message,
  Pending,
  PageTitle,
  quantity as formatQuantity,
  useResource,
} from "./ui";

function Setup({ product, saved }: { product: Product; saved: () => void }) {
  const { branchId } = useCatalog();
  const [mode, setMode] = useState(product.saleMode ?? "RECETA");
  const [selected, setSelected] = useState<IngredientChoice | null | undefined>(
    undefined,
  );
  const [quantity, setQuantity] = useState(
    product.directQuantity ? formatQuantity(product.directQuantity) : "1",
  );
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const lock = useRef(false);
  const load = useCallback(
    () =>
      product.directIngredientId
        ? ingredientApi.get(branchId, product.directIngredientId)
        : Promise.resolve(null),
    [branchId, product.directIngredientId],
  );
  const previous = useResource(
    `${branchId}|${product.directIngredientId}`,
    load,
  );
  const ingredient =
    selected === undefined ? (previous.data ?? null) : selected;
  async function submit(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      await client.put(
        `/api/v1/catalog/${branchId}/products/${product.id}/sale-setup`,
        {
          mode,
          ingredientId: mode === "DIRECTA" ? ingredient?.id : null,
          quantity: mode === "DIRECTA" ? decimal(quantity) : null,
          revision: product.revision,
          publishedRecipeId: product.publishedRecipeId ?? null,
        },
        { headers: await csrfHeaders() },
      );
      saved();
    } catch (e) {
      setError(message(e));
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <form className="panel editor-form" onSubmit={(e) => void submit(e)}>
      <fieldset disabled={busy}>
        <legend className="sr-only">Descuento del inventario</legend>
        <div className="field">
          <label htmlFor="sale-mode">¿Cómo se vende?</label>
          <select
            id="sale-mode"
            value={mode}
            onChange={(e) => setMode(e.target.value as "RECETA" | "DIRECTA")}
          >
            <option value="RECETA">Receta opcional por porción</option>
            <option value="DIRECTA">
              Venta por unidad: bebida o producto envasado
            </option>
          </select>
        </div>
        {mode === "DIRECTA" ? (
          <>
            <p className="notice">
              Para una Coca-Cola, elige su botella del inventario e indica 1. No
              necesitas preparar una receta.
            </p>
            <IngredientPicker
              branch={branchId}
              selected={ingredient}
              select={setSelected}
            />
            {ingredient && (
              <p className="notice">
                {stockControlNames[ingredient.stockControl ?? "AUTOMATICO"]}.{" "}
                <Link to={`/ingredientes/${ingredient.id}`}>
                  Cambiar control del ingrediente
                </Link>
              </p>
            )}
            <div className="field">
              <label htmlFor="direct-quantity">
                Cantidad por cada producto vendido (solo descuenta en
                automático) {ingredient ? `(${ingredient.unit})` : ""}
              </label>
              <input
                id="direct-quantity"
                required
                inputMode="decimal"
                maxLength={18}
                value={quantity}
                onChange={(e) => setQuantity(e.target.value)}
              />
            </div>
          </>
        ) : (
          <p className="notice">
            Define las cantidades por porción en «Preparar receta». Por ejemplo:
            2 papas contadas en unidades y 0,25 de pollo por cuarto. Se
            descuenta únicamente el ingrediente con control automático. Puedes
            vender aunque todavía no publiques la receta.
          </p>
        )}
        {product.saleMode === "DIRECTA" && mode === "RECETA" && (
          <p className="notice">
            Al cambiar se retira el vínculo anterior. Puedes seguir vendiendo;
            prepara su receta cuando necesites el descuento automático.
          </p>
        )}
        <ErrorNotice error={error} />
        <button
          className="button button-primary"
          disabled={mode === "DIRECTA" && !ingredient}
        >
          {busy ? "Guardando…" : "Guardar forma de venta"}
        </button>
      </fieldset>
    </form>
  );
}
export function SaleSetupPage() {
  const { branchId, canManage } = useCatalog();
  const { id = "" } = useParams();
  const load = useCallback(() => catalogApi.get(branchId, id), [branchId, id]);
  const { data, error, reload } = useResource(`${branchId}|${id}`, load);
  const [notice, setNotice] = useState("");
  if (!canManage) return <Denied />;
  if (!data) return <Pending error={error} retry={reload} />;
  return (
    <>
      <Link className="back-link" to={`/productos/${id}`}>
        ← Volver al producto
      </Link>
      <PageTitle
        title="Cómo se descuenta del inventario"
        description={data.name}
      />
      <p className="muted">
        Esta configuración se comparte entre sucursales. Cada local conserva sus
        cantidades disponibles.
      </p>
      {notice && (
        <p role="status" className="notice notice-success">
          {notice}
        </p>
      )}
      <Setup
        key={`${data.revision}|${data.publishedRecipeId}`}
        product={data}
        saved={() => {
          setNotice(
            "Forma de venta guardada. El descuento respeta el control de cada ingrediente.",
          );
          reload();
        }}
      />
      {data.saleMode !== "DIRECTA" && (
        <Link className="button button-outline" to={`/productos/${id}/receta`}>
          Preparar receta por porción
        </Link>
      )}
    </>
  );
}
