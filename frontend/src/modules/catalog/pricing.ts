import client from "../../api/client";
import { csrfHeaders } from "../../api/csrf";
export interface ProductPricing {
  price: string;
  variable: boolean;
  minimum: string | null;
  maximum: string | null;
  quickPrices: string[];
  offered: boolean;
  revision: string;
}
const url = (branch: string, product: string) =>
  `/api/v1/catalog/${branch}/products/${product}/pricing`;
export const pricingApi = {
  get: async (branch: string, product: string) =>
    (await client.get<ProductPricing>(url(branch, product))).data,
  save: async (branch: string, product: string, body: ProductPricing) =>
    (
      await client.put<ProductPricing>(url(branch, product), body, {
        headers: await csrfHeaders(),
      })
    ).data,
};
