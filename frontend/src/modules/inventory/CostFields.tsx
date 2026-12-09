export function CostFields({
  known,
  cost,
  unit = "unidad",
  change,
  id,
  label,
}: {
  known: boolean;
  cost: string;
  unit?: string;
  change: (known: boolean, cost: string) => void;
  id: string;
  label?: string;
}) {
  return (
    <div className="field">
      <label htmlFor={`${id}-known`}>¿Conoces el costo por {unit}?</label>
      <select
        id={`${id}-known`}
        value={known ? "yes" : "no"}
        onChange={(e) => change(e.target.value === "yes", cost)}
      >
        <option value="yes">Sí, tengo el costo confirmado</option>
        <option value="no">Todavía no: dejar pendiente</option>
      </select>
      {known ? (
        <>
          <label htmlFor={id}>{label ?? `Costo por ${unit} (Bs)`}</label>
          <input
            id={id}
            required
            inputMode="decimal"
            maxLength={23}
            value={cost}
            onChange={(e) => change(true, e.target.value)}
          />
          <p className="field-help">
            Escribe 0 solo si confirmas que fue gratuito.
          </p>
        </>
      ) : (
        <p className="notice">
          La valoración del inventario quedará pendiente hasta completar este
          costo en Inventario → Costos pendientes.
        </p>
      )}
    </div>
  );
}
