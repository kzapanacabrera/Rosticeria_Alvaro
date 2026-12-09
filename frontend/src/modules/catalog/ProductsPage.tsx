import { Combobox } from "../../shared/ui/Combobox";
import { FormEvent, useCallback, useState } from "react";
import { Link } from "react-router-dom";
import { Camera, Plus, Search } from "lucide-react";
import { catalogApi } from "./api";
import { useCatalog } from "./CatalogLayout";
import {
  money,
  PageTitle,
  Pager,
  Pending,
  ProductImage,
  useResource,
} from "./ui";

export function ProductsPage() {
  const { branchId, branchName, canManage } = useCatalog();
  const [search, setSearch] = useState("");
  const [query, setQuery] = useState("");
  const [category, setCategory] = useState("");
  const [page, setPage] = useState(0);
  const load = useCallback(
    () =>
      Promise.all([
        catalogApi.list(branchId, query, category, page),
        catalogApi.categories(branchId),
      ]),
    [branchId, query, category, page],
  );
  const { data, error, reload } = useResource(
    `${branchId}|${query}|${category}|${page}`,
    load,
  );
  function find(e: FormEvent) {
    e.preventDefault();
    setQuery(search);
    setPage(0);
  }
  return (
    <>
      <PageTitle
        title="Productos y precios"
        description={
          canManage
            ? `Prepara lo que ofreces en ${branchName}. Cada local conserva su precio.`
            : "Fotos, nombres y precios para consultar con facilidad."
        }
        action={
          canManage && (
            <Link className="button button-primary" to="/productos/nuevo">
              <Plus aria-hidden="true" />
              Nuevo producto
            </Link>
          )
        }
      />
      {canManage && (
        <Link className="button button-outline" to="/productos/categorias">
          Administrar categorías
        </Link>
      )}
      <form className="search-bar" role="search" onSubmit={find}>
        <div>
          <label htmlFor="product-search">Buscar producto</label>
          <input
            id="product-search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Nombre o código"
            maxLength={100}
          />
        </div>
        <div>
          <label htmlFor="category-filter">Categoría</label>
          <Combobox
            id="category-filter"
            value={category}
            onChange={(value) => {
              setCategory(value);
              setPage(0);
            }}
            placeholder="Todas"
            options={(data?.[1] ?? []).map((item) => ({
              value: item.id,
              label: item.name,
            }))}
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
          <p className="result-summary">
            {data[0].total} productos · {branchName}
          </p>
          {data[0].items.length === 0 ? (
            <div className="empty-state">
              <h2>
                {query
                  ? "No encontramos ese producto"
                  : "Todavía no hay productos"}
              </h2>
              <p>
                {canManage
                  ? "Crea tu primer producto y después agrega su foto y receta."
                  : "La persona responsable preparará aquí los productos del local."}
              </p>
            </div>
          ) : (
            <div className="product-grid">
              {data[0].items.map((p) => (
                <article className="product-card" key={p.id}>
                  <div className="product-image">
                    <ProductImage url={p.imageUrl} name={p.name} />
                  </div>
                  <div className="product-card-body">
                    <span className="eyebrow">{p.categoryName}</span>
                    <h2>{p.name}</h2>
                    <p className="product-price">
                      {money(p.price)}
                      {p.variablePrice && p.maximumPrice
                        ? ` – ${money(p.maximumPrice)}`
                        : ""}
                    </p>
                    {(!p.active || !p.offered) && (
                      <span className="tag">
                        {!p.configured
                          ? "Sin ofrecer en este local"
                          : !p.active
                            ? "Desactivado"
                            : "Pausado en este local"}
                      </span>
                    )}
                    {canManage && (
                      <p
                        className={
                          !p.recipeVersion ? "notice" : "muted small-text"
                        }
                      >
                        {p.saleMode === "DIRECTA"
                          ? "Venta por unidad · Vínculo de inventario listo"
                          : p.recipeVersion
                            ? `Receta publicada · versión ${p.recipeVersion}`
                            : "Pendiente de configurar inventario · Ya puedes venderlo"}
                      </p>
                    )}
                    <Link
                      className="button button-outline card-link"
                      to={`/productos/${p.id}`}
                      aria-label={`Ver ${p.name}`}
                    >
                      Ver producto
                    </Link>
                    {canManage && (
                      <Link
                        className="button button-quiet card-link"
                        to={`/productos/${p.id}/foto`}
                        aria-label={`Subir foto de ${p.name}`}
                      >
                        <Camera aria-hidden="true" /> Subir foto
                      </Link>
                    )}
                  </div>
                </article>
              ))}
            </div>
          )}
          <Pager
            page={page}
            count={data[0].items.length}
            size={24}
            total={data[0].total}
            change={setPage}
          />
        </>
      )}
      {!canManage && (
        <p className="help-note">
          Aquí puedes consultar el catálogo. La toma de pedidos se habilitará en
          su etapa.
        </p>
      )}
    </>
  );
}
