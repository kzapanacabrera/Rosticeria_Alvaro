import { ApiError } from "../api/client";
export function message(error: unknown) {
  return error instanceof ApiError
    ? error.message
    : "No pudimos guardar los cambios. Revisa la conexión. Si estabas creando un registro, búscalo en la lista antes de repetir.";
}
