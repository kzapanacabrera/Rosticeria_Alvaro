export interface ChoicePage<T> {
  items: T[];
  page: number;
  size: number;
  total: string;
}

/** Los selectores necesitan todas las páginas; un fallo no se presenta como lista completa. */
export async function loadAllPages<T>(
  load: (page: number) => Promise<ChoicePage<T>>,
): Promise<T[]> {
  const first = await load(0);
  const items = [...first.items];
  let page = 1;
  while (BigInt(page) * BigInt(first.size) < BigInt(first.total)) {
    const next = await load(page++);
    if (!next.items.length)
      throw new Error(
        "La lista cambió mientras se cargaba. Vuelve a intentarlo.",
      );
    items.push(...next.items);
  }
  return items;
}

export async function loadAllChunks<T>(
  load: (page: number) => Promise<T[]>,
  size: number,
): Promise<T[]> {
  const items: T[] = [];
  let previous = "";
  for (let page = 0; ; page++) {
    const next = await load(page);
    const fingerprint = JSON.stringify(next);
    if (page > 100000 || (next.length > 0 && fingerprint === previous))
      throw new Error(
        "No pudimos completar la lista. Actualiza el sistema e inténtalo de nuevo.",
      );
    previous = fingerprint;
    items.push(...next);
    if (next.length < size) return items;
  }
}
