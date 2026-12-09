import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import { catalogApi, ingredientApi } from "./api";
import { useCatalog } from "./CatalogLayout";
import { Denied, PageTitle, Pending, useResource } from "./ui";
import { DeleteButton } from "../../shared/ui/DeleteButton";

export function CategoriesPage({
  ingredients = false,
}: {
  ingredients?: boolean;
}) {
  const { branchId, canManage } = useCatalog();
  const [notice, setNotice] = useState("");
  const load = useCallback(
    async () =>
      ingredients
        ? (await ingredientApi.options(branchId)).categories
        : catalogApi.categories(branchId),
    [ingredients, branchId],
  );
  const { data, error, reload } = useResource(
    `${branchId}|${ingredients}`,
    load,
  );
  if (!canManage) return <Denied />;
  return (
    <>
      <Link to={ingredients ? "/ingredientes" : "/productos"}>
        ← Volver a {ingredients ? "ingredientes" : "productos"}
      </Link>
      <PageTitle
        title={`Categorías de ${ingredients ? "ingredientes" : "productos"}`}
        description={
          ingredients
            ? "Puedes eliminar categorías vacías. Los registros e historiales que las utilizan se conservan."
            : "Puedes eliminar categorías vacías o aquellas cuyos productos ya fueron eliminados. Sus ventas e historiales se conservan."
        }
      />
      {notice && (
        <p className="notice notice-success" role="status">
          {notice}
        </p>
      )}
      {!data ? (
        <Pending error={error} retry={reload} />
      ) : data.length === 0 ? (
        <p>No hay categorías para mostrar.</p>
      ) : (
        <div className="ingredient-list">
          {data.map((category) => (
            <article key={category.id} className="panel">
              <h2>{category.name}</h2>
              <DeleteButton
                name={category.name}
                kind="categoría"
                description={
                  ingredients
                    ? "Se eliminará esta categoría si no tiene registros asociados. Los productos, ingredientes y sus historiales no se eliminarán."
                    : "Se quitará de la lista y de las opciones para productos nuevos. Si solo conserva productos eliminados, se mantendrá como referencia histórica sin modificar ventas ni inventario."
                }
                remove={() =>
                  ingredients
                    ? ingredientApi.removeCategory(branchId, category.id)
                    : catalogApi.removeCategory(branchId, category.id)
                }
                onRemoved={() => {
                  setNotice("Categoría eliminada.");
                  reload();
                }}
              />
            </article>
          ))}
        </div>
      )}
    </>
  );
}
