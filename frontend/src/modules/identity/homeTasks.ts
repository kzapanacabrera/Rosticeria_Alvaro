import type { Workspace } from "./types";

// El orden pertenece a la pantalla; los permisos siguen siendo decididos por el servidor.
const ownerOrder = [
  "reports",
  "refunds",
  "payments",
  "expenses",
  "purchasing",
  "inventory",
  "waste",
  "catalog",
  "menu",
  "users",
  "business",
];
export interface HomeTaskGroup {
  id: string;
  title: string;
  subtle?: boolean;
  tasks: Workspace["tasks"];
}

const taskGroups: Array<{
  id: string;
  title: string;
  subtle?: boolean;
  keys: string[];
}> = [
  {
    id: "sales-money",
    title: "Ventas y dinero",
    keys: ["reports", "refunds", "payments", "expenses"],
  },
  {
    id: "stock",
    title: "Mercadería e inventario",
    keys: ["purchasing", "inventory", "waste"],
  },
  {
    id: "catalog",
    title: "Catálogo y menú",
    keys: ["catalog", "menu"],
  },
  {
    id: "config",
    title: "Configuración del local",
    subtle: true,
    keys: ["users", "business"],
  },
];

export function homeTasks(tasks: Workspace["tasks"]) {
  const rank = (key: string) => {
    const index = ownerOrder.indexOf(key);
    return index < 0 ? ownerOrder.length : index;
  };
  return tasks
    .filter(
      (task) =>
        !["kitchen", "production", "sales", "cash", "dashboard"].includes(
          task.key,
        ),
    )
    .slice()
    .sort((a, b) => rank(a.key) - rank(b.key));
}

export function groupHomeTasks(tasks: Workspace["tasks"]): HomeTaskGroup[] {
  const ordered = homeTasks(tasks);
  const knownKeys = new Set(taskGroups.flatMap((group) => group.keys));
  const groups: HomeTaskGroup[] = taskGroups
    .map((group) => ({
      id: group.id,
      title: group.title,
      subtle: group.subtle,
      tasks: ordered.filter((task) => group.keys.includes(task.key)),
    }))
    .filter((group) => group.tasks.length > 0);

  const extraTasks = ordered.filter((task) => !knownKeys.has(task.key));
  if (extraTasks.length > 0) {
    groups.push({
      id: "other",
      title: "Otras tareas",
      tasks: extraTasks,
    });
  }

  return groups;
}
