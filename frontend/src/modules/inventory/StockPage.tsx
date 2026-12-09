import { ConversionCalculator } from "../../shared/ui/ConversionCalculator";
import { FormEvent, useCallback, useEffect, useState } from "react";
import { Link, Navigate } from "react-router-dom";
import { Package, RefreshCw, Search } from "lucide-react";
import apiClient from "../../api/client";
import { AppHeader, useAuth } from "../identity";
import { useResource } from "../../shared/hooks/useResource";
import { Pending, Pager, ErrorNotice } from "../../shared/ui/Feedback";
import "./stock.css";

interface StockItem {
  id: string;
  name: string;
  category: string;
  unit: string;
  nature: string;
  imageUrl: string | null;
  available: string;
  minimum: string;
  configured: boolean;
  updatedAt: string | null;
  canInitialize: boolean;
  averageCost?: string | null;
  costKnown?: boolean | null;
  stockControl?: string;
}
interface StockPageData {
  items: StockItem[];
  page: number;
  size: number;
  total: string;
  canManageCatalog: boolean;
}
const quantity = (value: string) =>
  value
    .replace(/(\.\d*?)0+$/, "$1")
    .replace(/\.$/, "")
    .replace(".", ",");
function StockPhoto({ item }: { item: StockItem }) {
  const [failed, setFailed] = useState(false);
  return item.imageUrl && !failed ? (
    <img
      src={item.imageUrl}
      alt=""
      loading="lazy"
      onError={() => setFailed(true)}
    />
  ) : (
    <Package aria-hidden="true" />
  );
}
function SelectedStock({
  branchId,
  branchName,
}: {
  branchId: string;
  branchName: string;
}) {
  const [search, setSearch] = useState("");
  const [query, setQuery] = useState("");
  const [low, setLow] = useState(false);
  const [page, setPage] = useState(0);
  const load = useCallback(
    async () =>
      (
        await apiClient.get<StockPageData>(`/api/v1/stock/${branchId}`, {
          params: { q: query, low, page, size: 24 },
        })
      ).data,
    [branchId, query, low, page],
  );
  const { data, error, reload } = useResource(
    `${branchId}|${query}|${low}|${page}`,
    load,
    true,
  );
  const { session } = useAuth();
  const canPurchase =
    session?.activeBranch?.permissions.includes("RECIBIR_COMPRA");
  useEffect(() => {
    const timer = setInterval(reload, 15000);
    return () => clearInterval(timer);
  }, [reload]);
  function find(e: FormEvent) {
    e.preventDefault();
    setQuery(search);
    setPage(0);
  }
  return (
    <div className="app-shell">
      <AppHeader />
      <main id="main" className="content stock-content">
        <Link className="back-link" to="/inicio">
          ← Administración
        </Link>
        <div className="stock-heading">
          <div>
            <h1>Inventario</h1>
            {session?.activeBranch?.permissions.includes(
              "VER_COSTOS_REALES",
            ) && (
              <Link className="button button-outline" to="/inventario/costos">
                Revisar costos pendientes
              </Link>
            )}
            {session?.activeBranch?.permissions.includes(
              "AJUSTAR_INVENTARIO",
            ) && (
              <Link
                className="button button-outline"
                to="/inventario/movimiento"
              >
                Corregir inventario y mínimos
              </Link>
            )}
            {session?.activeBranch?.permissions.includes("REGISTRAR_MERMA") && (
              <Link className="button button-outline" to="/perdidas">
                Registrar pérdida
              </Link>
            )}
            <p className="muted">Lo que tienes disponible en {branchName}.</p>
          </div>
          <button className="button button-outline" onClick={reload}>
            <RefreshCw aria-hidden="true" />
            Actualizar
          </button>
        </div>
        <p className="notice">
          Aquí ves ingredientes, bebidas y envases. Los platos que ofreces y sus
          fotos se preparan en <Link to="/productos">Productos y precios</Link>.
        </p>
        <div className="purchase-actions">
          {canPurchase && (
            <Link className="button button-primary" to="/compras/nueva">
              Registrar compra
            </Link>
          )}
          <Link className="button button-outline" to="/ingredientes">
            Ingredientes y envases
          </Link>
        </div>
        <ConversionCalculator />
        <form onSubmit={find} role="search" className="stock-search">
          <div className="field">
            <label htmlFor="stock-search">Buscar ingrediente o envase</label>
            <input
              id="stock-search"
              maxLength={100}
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Ej.: pollo cocido, papas o cajas"
            />
          </div>
          <button className="button button-outline">
            <Search aria-hidden="true" />
            Buscar
          </button>
          <label className="check-field">
            <input
              type="checkbox"
              checked={low}
              onChange={(e) => {
                setLow(e.target.checked);
                setPage(0);
              }}
            />
            Solo por reponer
          </label>
        </form>
        {!data ? (
          <Pending error={error} retry={reload} />
        ) : (
          <>
            {error && (
              <ErrorNotice
                error={`No se pudo actualizar el inventario. Conservamos la última consulta: ${error}`}
              />
            )}
            <p className="muted">
              {data.total} insumos · Cantidades en su unidad de medida
            </p>
            {data.items.length === 0 ? (
              <section className="panel">
                <h2>
                  {query || low
                    ? "No hay resultados con ese filtro"
                    : "Todavía no hay ingredientes"}
                </h2>
                <p>
                  {query || low
                    ? "Usa otra búsqueda o desmarca el filtro."
                    : "Prepara los ingredientes y envases desde el catálogo."}
                </p>
                {data.canManageCatalog && (
                  <Link className="button button-primary" to="/ingredientes">
                    Ingredientes y fotos
                  </Link>
                )}
              </section>
            ) : (
              <div className="stock-grid">
                {data.items.map((item) => (
                  <article className="stock-card" key={item.id}>
                    <div className="stock-photo">
                      <StockPhoto key={item.imageUrl} item={item} />
                    </div>
                    <div className="stock-card-body">
                      <p className="eyebrow">{item.category}</p>
                      <h2>{item.name}</h2>
                      {item.stockControl === "MANUAL" && (
                        <p className="notice">
                          Control manual: cantidad según compras y último
                          conteo. Las ventas no descuentan por plato.
                        </p>
                      )}
                      <p className="stock-amount">
                        {quantity(item.available)} <span>{item.unit}</span>
                      </p>
                      <p>
                        {!item.configured
                          ? "Sin entradas registradas en este local"
                          : BigInt(item.available.replace(".", "")) === 0n
                            ? "Sin existencias"
                            : "Disponible"}
                      </p>
                      <p className="muted">
                        Avisar al llegar a {quantity(item.minimum)} {item.unit}
                      </p>
                      {item.costKnown === false &&
                        !/^0(?:\.0+)?$/.test(item.available) && (
                          <p className="notice">
                            Costo pendiente para la valoración del inventario.
                            El resumen de dinero utiliza los pagos registrados.
                          </p>
                        )}
                      <div className="stock-card-actions">
                        <Link
                          className="button button-outline"
                          to={`/inventario/${item.id}/movimientos`}
                        >
                          Entradas y salidas
                        </Link>
                        {canPurchase && (
                          <Link
                            className="button button-outline"
                            to={`/compras/nueva?insumo=${item.id}`}
                          >
                            Comprar más
                          </Link>
                        )}
                      </div>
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
        <p className="help-note">
          Registra las llegadas en Compras. Las ventas, pérdidas y ajustes
          actualizan las existencias con sus movimientos correspondientes.
        </p>
      </main>
    </div>
  );
}
export function StockPage() {
  const { session } = useAuth();
  if (!session) return <Navigate to="/entrar" replace />;
  if (!session.activeBranch) return <Navigate to="/sucursal" replace />;
  return (
    <SelectedStock
      key={session.activeBranch.id}
      branchId={session.activeBranch.id}
      branchName={session.activeBranch.name}
    />
  );
}
