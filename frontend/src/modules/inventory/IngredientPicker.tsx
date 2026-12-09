import { useCallback, useId } from "react";
import { Link } from "react-router-dom";
import client from "../../api/client";
import { useResource } from "../../shared/hooks/useResource";
import { Combobox } from "../../shared/ui/Combobox";
import { loadAllPages, type ChoicePage } from "../../shared/loadAllPages";

export interface IngredientChoice {
  id: string;
  name: string;
  unit: string;
  nature: string;
  active: boolean;
  stockControl?: string;
}
export function IngredientPicker({
  branch,
  selected,
  select,
  creationLabel = "Crear una existencia en Ingredientes y envases",
}: {
  branch: string;
  selected: IngredientChoice | null;
  select: (item: IngredientChoice | null) => void;
  creationLabel?: string;
}) {
  const id = useId();
  const load = useCallback(
    () =>
      loadAllPages(
        async (page) =>
          (
            await client.get<ChoicePage<IngredientChoice>>(
              `/api/v1/ingredients/${branch}`,
              { params: { page, size: 100 } },
            )
          ).data,
      ),
    [branch],
  );
  const { data, error, reload } = useResource(branch, load);
  return (
    <div className="field ingredient-choice">
      <label htmlFor={id}>Existencia o ingrediente</label>
      <Combobox
        id={id}
        value={selected?.id ?? ""}
        selectedLabel={
          selected ? `${selected.name} (${selected.unit})` : undefined
        }
        onChange={(value) =>
          select(data?.find((item) => item.id === value) ?? null)
        }
        placeholder="Elige del inventario"
        loading={!data && !error}
        error={error}
        onRetry={reload}
        options={(data ?? [])
          .filter((item) => item.active)
          .map((item) => ({
            value: item.id,
            label: `${item.name} (${item.unit})`,
          }))}
        footer={<Link to="/ingredientes/nuevo">{creationLabel}</Link>}
      />
    </div>
  );
}
