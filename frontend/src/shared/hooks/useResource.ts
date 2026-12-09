import { useCallback, useEffect, useState } from "react";
import { ApiError } from "../../api/client";
export function useResource<T>(
  key: string,
  load: () => Promise<T>,
  retainOnReload = false,
) {
  const [result, setResult] = useState<{
    key: string;
    data?: T;
    error?: string;
  }>({ key: "" });
  const [attempt, setAttempt] = useState(0);
  const requestKey = `${key}|${attempt}`;
  const reload = useCallback(() => setAttempt((n) => n + 1), []);
  useEffect(() => {
    let alive = true;
    void load()
      .then((data) => {
        if (alive) setResult({ key: requestKey, data });
      })
      .catch((error) => {
        if (alive)
          setResult((previous) => ({
            key: requestKey,
            data:
              retainOnReload && previous.key.startsWith(`${key}|`)
                ? previous.data
                : undefined,
            error:
              error instanceof ApiError
                ? error.message
                : "No pudimos cargar los datos. Revisa la conexión e inténtalo de nuevo.",
          }));
      });
    return () => {
      alive = false;
    };
  }, [key, load, requestKey, retainOnReload]);
  return {
    data:
      result.key === requestKey ||
      (retainOnReload && result.key.startsWith(`${key}|`))
        ? result.data
        : undefined,
    error: result.key === requestKey ? result.error : undefined,
    reload,
  };
}
