import { displayQuantity } from "../../shared/exact";
import type { QuotedLine } from "./types";
import "./order-config.css";
export function OrderSpecifications({
  lines,
}: {
  lines: Pick<QuotedLine, "name" | "quantity" | "options">[];
}) {
  return (
    <section
      className="order-specifications"
      aria-label="Especificaciones del pedido"
    >
      <h3>Especificaciones del pedido</h3>
      <ul>
        {lines.map((line, n) => (
          <li key={n}>
            <strong>
              {displayQuantity(String(line.quantity))} × {line.name}
            </strong>
            <p>
              {line.options?.length
                ? line.options
                    .map((o) =>
                      o.groupName ? `${o.groupName}: ${o.name}` : o.name,
                    )
                    .join(" · ")
                : "Sin indicaciones adicionales"}
            </p>
          </li>
        ))}
      </ul>
    </section>
  );
}
