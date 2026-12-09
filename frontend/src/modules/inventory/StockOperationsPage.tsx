import { Combobox } from "../../shared/ui/Combobox";
import { loadAllChunks } from "../../shared/loadAllPages";
import { useCallback, useState } from "react";
import client from "../../api/client";
import { WorkPage } from "../../shared/ui/WorkPage";
import { RecordedAction } from "../../shared/ui/RecordedAction";
import { Pending } from "../../shared/ui/Feedback";
import { useResource } from "../../shared/hooks/useResource";
import { displayQuantity } from "../../shared/exact";
import "./stock.css";
import { CostFields } from "./CostFields";
import "../counter/counter.css";
interface Ingredient {
  id: string;
  name: string;
  unit: string;
  available: string;
}
interface Metadata {
  wasteTypes: { id: string; name: string }[];
  canAdjust: boolean;
  canWaste: boolean;
}
const names: Record<string, string> = {
  WASTE: "Registrar una pérdida",
  ADD: "Corregir: sumar una diferencia",
  REMOVE: "Registrar consumo general o restar una diferencia",
  MINIMUM: "Definir aviso de pocas existencias",
  COUNT: "Actualizar con la cantidad que conté",
};
function Operations({
  branch,
  user,
  wasteOnly,
}: {
  branch: string;
  user: string;
  wasteOnly: boolean;
}) {
  const [known, setKnown] = useState(true);
  const base = `/api/v1/stock/${branch}/actions`;
  const [selected, setSelected] = useState<Ingredient | null>(null),
    [action, setAction] = useState("WASTE"),
    [quantity, setQuantity] = useState(""),
    [cost, setCost] = useState(""),
    [reason, setReason] = useState(""),
    [type, setType] = useState("");
  const load = useCallback(
    () =>
      loadAllChunks(
        async (page) =>
          (
            await client.get<Ingredient[]>(`${base}/ingredients`, {
              params: { page, size: 100 },
            })
          ).data,
        100,
      ),
    [base],
  );
  const ingredients = useResource(branch, load);
  const metadataLoad = useCallback(
    async () =>
      selected
        ? (
            await client.get<Metadata>(`${base}/metadata`, {
              params: { ingredient: selected.id },
            })
          ).data
        : null,
    [base, selected],
  );
  const meta = useResource(`${branch}|${selected?.id}`, metadataLoad);
  const decimal = (s: string) => s.trim().replace(",", ".");
  return (
    <>
      <p>
        Las compras se registran en «Compras de insumos». Aquí anotas pérdidas,
        diferencias encontradas al contar o el mínimo que necesitas tener.
      </p>
      <RecordedAction
        ready={Boolean(selected && meta.data)}
        storageKey={`spiedo:inventario:${user}:${branch}`}
        endpoint={base}
        recovery={base}
        input={{
          action,
          ingredientId: selected?.id ?? null,
          quantity: decimal(quantity),
          unitCost: action === "ADD" ? (known ? decimal(cost) : "0") : null,
          costKnown: action === "ADD" ? known : null,
          reason,
          wasteTypeId: action === "WASTE" ? type : null,
        }}
        saved={() => {
          ingredients.reload();
          meta.reload();
          setQuantity("");
          setReason("");
        }}
        review={
          <>
            <p>
              <strong>{names[action]}</strong>
            </p>
            <p>
              {selected?.name} · {quantity} {selected?.unit}
            </p>
            {action === "ADD" && (
              <p>
                {known
                  ? `Costo por unidad: Bs ${cost}`
                  : "Costo pendiente para la valoración del inventario"}
              </p>
            )}
            <p>{reason}</p>
            {action === "COUNT" && (
              <p>
                El saldo quedará en la cantidad contada. Solo se registra la
                diferencia, sin mover dinero.
              </p>
            )}
            {action === "WASTE" && (
              <p>Esta cantidad se restará del inventario una sola vez.</p>
            )}
          </>
        }
      >
        <legend>
          <h2>Movimiento de inventario</h2>
        </legend>
        <div className="field">
          <label htmlFor="stock-ingredient">
            ¿Qué producto del inventario?
          </label>
          <Combobox
            id="stock-ingredient"
            required
            value={selected?.id ?? ""}
            onChange={(value) => {
              setSelected(
                ingredients.data?.find((item) => item.id === value) ?? null,
              );
              setType("");
            }}
            placeholder="Elige del inventario"
            loading={!ingredients.data && !ingredients.error}
            error={ingredients.error}
            onRetry={ingredients.reload}
            options={(ingredients.data ?? []).map((item) => ({
              value: item.id,
              label: `${item.name} · ${displayQuantity(item.available)} ${item.unit} disponibles`,
            }))}
          />
        </div>
        {selected && !meta.data ? (
          <Pending error={meta.error} retry={meta.reload} />
        ) : null}
        {meta.data && (
          <>
            <div className="field">
              <label htmlFor="stock-action">¿Qué ocurrió?</label>
              <select
                id="stock-action"
                value={action}
                onChange={(e) => setAction(e.target.value)}
              >
                {Object.entries(names)
                  .filter(([key]) =>
                    key === "WASTE"
                      ? meta.data!.canWaste
                      : !wasteOnly && meta.data!.canAdjust,
                  )
                  .map(([key, label]) => (
                    <option key={key} value={key}>
                      {label}
                    </option>
                  ))}
              </select>
            </div>
            <div className="field">
              <label htmlFor="stock-quantity">
                {action === "MINIMUM"
                  ? "Avisar cuando queden"
                  : action === "COUNT"
                    ? "Cantidad que contaste físicamente"
                    : "Cantidad de este movimiento"}{" "}
                ({selected?.unit})
              </label>
              <input
                id="stock-quantity"
                required
                inputMode="decimal"
                maxLength={23}
                value={quantity}
                onChange={(e) => setQuantity(e.target.value)}
              />
            </div>
            {action === "ADD" && (
              <CostFields
                id="stock-cost"
                known={known}
                cost={cost}
                unit={selected?.unit}
                change={(k, c) => {
                  setKnown(k);
                  setCost(c);
                }}
              />
            )}
            {action === "WASTE" && (
              <>
                <div className="field">
                  <label htmlFor="stock-waste-type">Tipo de pérdida</label>
                  <Combobox
                    id="stock-waste-type"
                    required
                    value={type}
                    onChange={setType}
                    placeholder="Elige un tipo"
                    options={meta.data.wasteTypes.map((item) => ({
                      value: item.id,
                      label: item.name,
                    }))}
                  />
                </div>
              </>
            )}
            <div className="field">
              <label htmlFor="stock-reason">Motivo o explicación</label>
              <textarea
                id="stock-reason"
                required
                maxLength={500}
                value={reason}
                onChange={(e) => setReason(e.target.value)}
              />
            </div>
          </>
        )}
      </RecordedAction>
    </>
  );
}
export function StockOperationsPage({
  wasteOnly = false,
}: {
  wasteOnly?: boolean;
}) {
  return (
    <WorkPage
      title={
        wasteOnly ? "Pérdidas de inventario" : "Corregir inventario y mínimos"
      }
      permissions={[wasteOnly ? "REGISTRAR_MERMA" : "AJUSTAR_INVENTARIO"]}
    >
      {(branch, user) => (
        <Operations
          key={branch}
          branch={branch}
          user={user}
          wasteOnly={wasteOnly}
        />
      )}
    </WorkPage>
  );
}
