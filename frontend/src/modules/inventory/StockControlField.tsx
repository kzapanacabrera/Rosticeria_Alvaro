export const stockControlNames: Record<string, string> = {
  AUTOMATICO: "Automático: compras suman y ventas descuentan",
  MANUAL: "Manual: compras suman y actualizo por conteo",
  SIN_CONTROL: "Sin control de existencias: solo registrar compras",
};
export function StockControlField({
  value,
  change,
  id = "ingredient-stock-control",
}: {
  value?: string;
  change: (value: string) => void;
  id?: string;
}) {
  const mode = value || "AUTOMATICO";
  return (
    <div className="field">
      <label htmlFor={id}>¿Cómo controlar sus existencias?</label>
      <select id={id} value={mode} onChange={(e) => change(e.target.value)}>
        {Object.entries(stockControlNames).map(([key, label]) => (
          <option key={key} value={key}>
            {label}
          </option>
        ))}
      </select>
      <p className="field-help">
        {mode === "AUTOMATICO"
          ? "Se descuenta según las cantidades del producto o receta. Admite medio, cuarto y octavo en unidades."
          : mode === "MANUAL"
            ? "Las ventas no descuentan por plato. Usa un conteo físico o registra un consumo general cuando lo puedas medir."
            : "Se conserva el importe de las compras, sin sumar ni descontar inventario."}
      </p>
      <p className="field-help">
        Esta elección se aplica a todos los productos que usan este ingrediente.
        Cambiarla conserva movimientos y cantidades anteriores; revisa la
        cantidad física antes de activar descuentos automáticos.
      </p>
    </div>
  );
}
