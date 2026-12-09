import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
export interface OptionInput {
  name: string;
  kind: "PREFERENCIA" | "OMITIR" | "EXTRA" | "SUSTITUIR";
  exclusiveGroup: string | null;
  ingredientId: string;
  quantity: string;
  groupId?: string | null;
  replacedIngredientId?: string | null;
}
export interface ConfiguredOption {
  id: string;
  name: string;
  kind: OptionInput["kind"];
  exclusiveGroup: string | null;
  ingredientId: string | null;
  ingredientName: string | null;
  unit: string | null;
  quantity: string | null;
  active: boolean;
  groupId?: string | null;
  replacedIngredientId?: string | null;
  replacedIngredientName?: string | null;
}
export interface OptionGroup {
  id: string;
  name: string;
  minimum: number;
  maximum: number;
  active: boolean;
}
export interface ProductOptions {
  id: string;
  name: string;
  options: ConfiguredOption[];
  enabled: boolean;
  revision: string;
  groups: OptionGroup[];
}
const url = (branch: string, product: string) =>
  `/api/v1/catalog/${branch}/products/${product}/options`;
export const productOptionsApi = {
  async enabled(
    branch: string,
    product: string,
    enabled: boolean,
    revision: string,
  ) {
    return (
      await client.put<ProductOptions>(
        `${url(branch, product)}/enabled`,
        { enabled, revision },
        { headers: await csrfHeaders() },
      )
    ).data;
  },
  async group(
    branch: string,
    product: string,
    body: { name: string; minimum: number; maximum: number; revision: string },
    id?: string,
  ) {
    return (
      await client.request<ProductOptions>({
        url: `${url(branch, product)}/groups${id ? `/${id}` : ""}`,
        method: id ? "PUT" : "POST",
        data: body,
        headers: await csrfHeaders(),
      })
    ).data;
  },
  async disableGroup(
    branch: string,
    product: string,
    id: string,
    revision: string,
  ) {
    return (
      await client.post<ProductOptions>(
        `${url(branch, product)}/groups/${id}/disable`,
        { enabled: false, revision },
        { headers: await csrfHeaders() },
      )
    ).data;
  },
  async get(branch: string, product: string) {
    return (await client.get<ProductOptions>(url(branch, product))).data;
  },
  async save(
    branch: string,
    product: string,
    input: OptionInput,
    replacing?: string,
  ) {
    const target = url(branch, product) + (replacing ? `/${replacing}` : "");
    return (
      await client.request<ProductOptions>({
        method: replacing ? "PUT" : "POST",
        url: target,
        data: {
          ...input,
          ingredientId:
            input.kind === "PREFERENCIA" ? null : input.ingredientId,
          quantity:
            input.kind === "EXTRA" || input.kind === "SUSTITUIR"
              ? input.quantity
              : null,
        },
        headers: await csrfHeaders(),
      })
    ).data;
  },
  async disable(branch: string, product: string, option: string) {
    return (
      await client.post<ProductOptions>(
        `${url(branch, product)}/${option}/disable`,
        {},
        { headers: await csrfHeaders() },
      )
    ).data;
  },
};
