import { ReactNode, useCallback, useState } from "react";
import { Link, Navigate, useParams } from "react-router-dom";
import client from "../../api/client";
import { AppHeader, useAuth } from "../identity";
import { useResource } from "../../shared/hooks/useResource";
import { Pager, Pending } from "../../shared/ui/Feedback";
import "./stock.css";

export interface PurchasePackage {
  id: string;
  name: string;
  unitId: string;
  unit: string;
  factor: string;
}
export interface PackageData {
  ingredientId: string;
  name: string;
  baseUnit: string;
  items: PurchasePackage[];
  units: { id: string; name: string; symbol: string }[];
  canManage: boolean;
}
const quantity = (v: string) =>
  v
    .replace(/(\.\d*?)0+$/, "$1")
    .replace(/\.$/, "")
    .replace(".", ",");
function Shell({ children }: { children: (branch: string) => ReactNode }) {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content stock-content inventory-tools">
        <Link className="back-link" to="/inventario">
          ← Inventario
        </Link>
        {children(session.activeBranch.id)}
      </main>
    </div>
  );
}
interface Movement {
  id: string;
  type: string;
  direction: string;
  quantity: string;
  after: string;
  unitCost: string | null;
  reason: string;
  occurredAt: string;
}
interface History {
  name: string;
  unit: string;
  items: Movement[];
  page: number;
  size: number;
  total: string;
}
const names: Record<string, string> = {
  APERTURA: "Cantidad inicial",
  COMPRA_PROVEEDOR: "Compra recibida",
  DEVOLUCION_COMPRA: "Devolución de compra / cantidad corregida",
  CONSUMO_PRODUCCION: "Salida histórica de inventario",
  SALIDA_PRODUCCION: "Entrada histórica de inventario",
  CONSUMO_VENTA_RECETA: "Venta",
  MERMA: "Pérdida",
  AJUSTE_POSITIVO: "Ajuste de entrada",
  AJUSTE_NEGATIVO: "Ajuste de salida",
};
function History({ branch, id }: { branch: string; id: string }) {
  const [page, setPage] = useState(0);
  const load = useCallback(
    async () =>
      (
        await client.get<History>(`/api/v1/stock/${branch}/${id}/movements`, {
          params: { page },
        })
      ).data,
    [branch, id, page],
  );
  const { data, error, reload } = useResource(`${branch}|${id}|${page}`, load);
  if (!data) return <Pending error={error} retry={reload} />;
  return (
    <>
      <h1>Entradas y salidas</h1>
      <p className="muted">
        {data.name} · Cantidades en {data.unit}
      </p>
      <button className="button button-outline" onClick={reload}>
        Actualizar movimientos
      </button>
      {data.items.length === 0 && (
        <p role="status" className="notice">
          Todavía no hay movimientos en este local.
        </p>
      )}
      <div className="inventory-history">
        {data.items.map((m) => (
          <article className="stock-card" key={m.id}>
            <div className="stock-card-body">
              <h2>{names[m.type] ?? m.type}</h2>
              <p>
                {new Intl.DateTimeFormat("es-BO", {
                  dateStyle: "short",
                  timeStyle: "short",
                  timeZone: "America/La_Paz",
                }).format(new Date(m.occurredAt))}
              </p>
              <p className="stock-amount">
                {m.direction === "ENTRADA" ? "+" : "−"}
                {quantity(m.quantity)} {data.unit}
              </p>
              <p>
                Quedaron{" "}
                <strong>
                  {quantity(m.after)} {data.unit}
                </strong>
                .
              </p>
              {m.unitCost !== null && (
                <p>
                  Costo por {data.unit}: Bs {quantity(m.unitCost)}
                </p>
              )}
              {(m.type === "APERTURA" || m.type.startsWith("AJUSTE_")) && (
                <p className="muted">{m.reason}</p>
              )}
            </div>
          </article>
        ))}
      </div>
      <Pager
        page={page}
        size={30}
        count={data.items.length}
        total={data.total}
        change={setPage}
      />
    </>
  );
}
export function InventoryHistoryPage() {
  const { id = "" } = useParams();
  return (
    <Shell>
      {(branch) => <History key={`${branch}|${id}`} branch={branch} id={id} />}
    </Shell>
  );
}
