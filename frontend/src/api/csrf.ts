import client from "./client";
export async function csrfHeaders(): Promise<Record<string, string>> {
  const { data } = await client.get<{ token: string; headerName: string }>(
    "/api/v1/auth/csrf",
  );
  return { [data.headerName]: data.token };
}
