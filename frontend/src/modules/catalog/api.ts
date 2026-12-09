import client from "../../api/client";
import {
  Category,
  Ingredient,
  IngredientInput,
  IngredientOptions,
  IngredientPage,
  LineInput,
  Product,
  ProductInput,
  ProductPage,
  Recipe,
} from "./types";

async function token() {
  const { data } = await client.get<{ token: string; headerName: string }>(
    "/api/v1/auth/csrf",
  );
  return { [data.headerName]: data.token };
}
async function post<T>(url: string, body: unknown): Promise<T> {
  return (await client.post<T>(url, body, { headers: await token() })).data;
}
async function put<T>(url: string, body: unknown): Promise<T> {
  return (await client.put<T>(url, body, { headers: await token() })).data;
}
const catalog = (branch: string) => `/api/v1/catalog/${branch}`;
const ingredients = (branch: string) => `/api/v1/ingredients/${branch}`;
export async function uploadPhoto<T>(
  url: string,
  file: File,
  revision: string,
): Promise<T> {
  const body = new FormData();
  body.set("file", file);
  body.set("revision", revision);
  return (
    await client.post<T>(url, body, {
      headers: { ...(await token()), "Content-Type": "multipart/form-data" },
    })
  ).data;
}
export async function deletePhoto<T>(
  url: string,
  revision: string,
): Promise<T> {
  return (
    await client.delete<T>(url, {
      params: { revision },
      headers: await token(),
    })
  ).data;
}
export const catalogApi = {
  removeCategory: async (branch: string, id: string) => {
    await client.delete(`${catalog(branch)}/categories/${id}`, {
      headers: await token(),
    });
  },
  copyRecipe: (branch: string, product: string, recipe: Recipe) =>
    post<Recipe>(
      `${catalog(branch)}/products/${product}/recipes/${recipe.id}/copy`,
      {},
    ),
  archiveRecipe: async (branch: string, product: string, recipe: Recipe) => {
    await client.delete(
      `${catalog(branch)}/products/${product}/recipes/${recipe.id}/archive`,
      { params: { revision: recipe.revision }, headers: await token() },
    );
  },
  removeDraft: async (branch: string, product: string, recipe: Recipe) => {
    await client.delete(
      `${catalog(branch)}/products/${product}/recipes/${recipe.id}`,
      { params: { revision: recipe.revision }, headers: await token() },
    );
  },
  creation: async (branch: string, code: string) =>
    (
      await client.get<{ id: string; archived: boolean }>(
        `${catalog(branch)}/products/creation`,
        { params: { code } },
      )
    ).data,
  archive: async (branch: string, id: string, revision: string) => {
    await client.delete(`${catalog(branch)}/products/${id}`, {
      params: { revision },
      headers: await token(),
    });
  },
  list: async (branch: string, q = "", category = "", page = 0, size = 24) =>
    (
      await client.get<ProductPage>(`${catalog(branch)}/products`, {
        params: { q, category, page, size },
      })
    ).data,
  get: async (branch: string, id: string) =>
    (await client.get<Product>(`${catalog(branch)}/products/${id}`)).data,
  categories: async (branch: string) =>
    (await client.get<Category[]>(`${catalog(branch)}/categories`)).data,
  category: (branch: string, name: string) =>
    post<Category>(`${catalog(branch)}/categories`, { name }),
  create: (
    branch: string,
    product: ProductInput,
    price: string,
    direct?: {
      ingredientId: string | null;
      nature: string;
      initialQuantity: string | null;
      unitCost: string | null;
      costKnown?: boolean;
      stockControl?: string;
    },
  ) =>
    post<Product>(`${catalog(branch)}/products`, {
      product,
      price,
      ...(direct ? { saleMode: "DIRECTA", direct } : { saleMode: "RECETA" }),
    }),
  update: (branch: string, id: string, product: ProductInput) =>
    put<Product>(`${catalog(branch)}/products/${id}`, product),
  price: (
    branch: string,
    id: string,
    price: string,
    offered: boolean,
    revision: string | null,
  ) =>
    put<Product>(`${catalog(branch)}/products/${id}/price`, {
      price,
      offered,
      revision,
    }),
  photoUrl: (branch: string, id: string) =>
    `${catalog(branch)}/products/${id}/photo`,
  recipes: async (branch: string, id: string, beforeVersion?: number) =>
    (
      await client.get<Recipe[]>(`${catalog(branch)}/products/${id}/recipes`, {
        params: { beforeVersion },
      })
    ).data,
  draft: (branch: string, id: string) =>
    post<Recipe>(`${catalog(branch)}/products/${id}/recipes`, {}),
  saveRecipe: (
    branch: string,
    id: string,
    recipe: Recipe,
    description: string,
    lines: LineInput[],
  ) =>
    put<Recipe>(`${catalog(branch)}/products/${id}/recipes/${recipe.id}`, {
      description,
      revision: recipe.revision,
      lines,
    }),
  publish: (branch: string, id: string, recipe: Recipe) =>
    post<Recipe>(
      `${catalog(branch)}/products/${id}/recipes/${recipe.id}/publish`,
      { revision: recipe.revision },
    ),
};
export const ingredientApi = {
  remove: async (branch: string, id: string, revision: string) => {
    await client.delete(`${ingredients(branch)}/${id}`, {
      params: { revision },
      headers: await token(),
    });
  },
  removeCategory: async (branch: string, id: string) => {
    await client.delete(`${ingredients(branch)}/categories/${id}`, {
      headers: await token(),
    });
  },
  list: async (
    branch: string,
    q = "",
    page = 0,
    size = 24,
    includeInactive = false,
  ) =>
    (
      await client.get<IngredientPage>(ingredients(branch), {
        params: { q, page, size, includeInactive },
      })
    ).data,
  get: async (branch: string, id: string) =>
    (await client.get<Ingredient>(`${ingredients(branch)}/${id}`)).data,
  options: async (branch: string) =>
    (await client.get<IngredientOptions>(`${ingredients(branch)}/options`))
      .data,
  category: (branch: string, name: string) =>
    post<Category>(`${ingredients(branch)}/categories`, { name }),
  create: (branch: string, input: IngredientInput) =>
    post<Ingredient>(ingredients(branch), input),
  update: (branch: string, id: string, input: IngredientInput) =>
    put<Ingredient>(`${ingredients(branch)}/${id}`, input),
  photoUrl: (branch: string, id: string) =>
    `${ingredients(branch)}/${id}/photo`,
};
