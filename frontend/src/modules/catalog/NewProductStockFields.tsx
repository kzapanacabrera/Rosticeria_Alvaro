import { Link } from "react-router-dom";
import {
  stockControlNames,
  StockControlField,
} from "../inventory/StockControlField";
import { IngredientPicker, IngredientChoice } from "../inventory";
import { CostFields } from "../inventory/CostFields";
export interface NewProductStock {
  mode: string;
  stockControl?: string;
  existing: boolean;
  ingredient: IngredientChoice | null;
  nature: string;
  recordInitial: boolean;
  quantity: string;
  cost: string;
  costKnown: boolean;
}
export const emptyProductStock: NewProductStock = {
  mode: "LIBRE",
  stockControl: "AUTOMATICO",
  existing: false,
  ingredient: null,
  nature: "BEBIDA",
  recordInitial: false,
  quantity: "",
  cost: "",
  costKnown: true,
};
export function NewProductStockFields({
  branch,
  value,
  onChange,
}: {
  branch: string;
  value: NewProductStock;
  onChange: (next: NewProductStock) => void;
}) {
  const change = (fields: Partial<NewProductStock>) =>
    onChange({ ...value, ...fields });
  return (
    <section className="new-product-stock">
      <div className="field">
        <label htmlFor="product-sale-mode">¿El producto necesita receta?</label>
        <select
          id="product-sale-mode"
          value={value.mode}
          onChange={(e) => change({ mode: e.target.value })}
        >
          <option value="LIBRE">
            Vender sin vínculo; configurar inventario después
          </option>
          <option value="RECETA">Sí, prepararé su receta</option>
          <option value="DIRECTA">
            No, se vende por unidad (refresco, bebida u otro)
          </option>
        </select>
      </div>
      {value.mode === "DIRECTA" ? (
        <>
          <p className="notice">
            El vínculo permite usar el control automático, manual o sin
            existencias del ingrediente. Puedes vender sin preparar una receta.
          </p>
          <label className="check-field">
            <input
              type="checkbox"
              checked={value.existing}
              onChange={(e) => change({ existing: e.target.checked })}
            />
            Este producto ya existe en mi inventario
          </label>
          {value.existing ? (
            <>
              <IngredientPicker
                branch={branch}
                selected={value.ingredient}
                select={(ingredient) => change({ ingredient })}
              />
              <p>
                Control:{" "}
                {
                  stockControlNames[
                    value.ingredient?.stockControl ?? "AUTOMATICO"
                  ]
                }
                . Registra nuevas llegadas desde Compras.{" "}
                <Link to="/ingredientes">Cambiar control del ingrediente</Link>
              </p>
            </>
          ) : (
            <>
              <p>Crearemos su existencia en inventario con el mismo nombre.</p>
              <div className="field">
                <label htmlFor="product-unit-nature">Tipo en inventario</label>
                <select
                  id="product-unit-nature"
                  value={value.nature}
                  onChange={(e) => change({ nature: e.target.value })}
                >
                  <option value="BEBIDA">Bebida</option>
                  <option value="ELABORADO">
                    Otro producto terminado por unidad
                  </option>
                </select>
              </div>
              <StockControlField
                value={value.stockControl}
                change={(stockControl) => change({ stockControl })}
                id="product-stock-control"
              />
              <label className="check-field">
                <input
                  type="checkbox"
                  disabled={value.stockControl === "SIN_CONTROL"}
                  checked={
                    value.recordInitial && value.stockControl !== "SIN_CONTROL"
                  }
                  onChange={(e) => change({ recordInitial: e.target.checked })}
                />
                Anotar las unidades que ya tengo
              </label>
              {value.recordInitial && value.stockControl !== "SIN_CONTROL" && (
                <>
                  <div className="field">
                    <label htmlFor="product-unit-stock">
                      ¿Cuántas unidades tienes?
                    </label>
                    <input
                      id="product-unit-stock"
                      required
                      inputMode="numeric"
                      pattern="[0-9]+"
                      maxLength={10}
                      value={value.quantity}
                      onChange={(e) => change({ quantity: e.target.value })}
                      placeholder="Ej.: 12 botellas"
                    />
                  </div>
                  <CostFields
                    id="product-unit-cost"
                    label="¿Cuánto te costó cada unidad? (Bs)"
                    known={value.costKnown}
                    cost={value.cost}
                    change={(costKnown, cost) => change({ costKnown, cost })}
                  />
                  <p>
                    Son tus existencias iniciales. Para registrar nueva
                    mercadería, usa Compras.
                  </p>
                </>
              )}
            </>
          )}
        </>
      ) : (
        <p className="field-help">
          Puedes vender al guardarlo. Después podrás vincular ingredientes o
          preparar una receta para controlar cantidades.
        </p>
      )}
    </section>
  );
}
