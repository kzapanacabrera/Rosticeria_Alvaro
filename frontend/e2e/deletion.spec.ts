import { test, expect, type Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { selectRecord } from "./recordChoice";

const accounts = JSON.parse(
  readFileSync(
    resolve(
      process.env.SPIEDO_E2E_ACCESS_FILE ||
        "../backend/target/demo-access.json",
    ),
    "utf8",
  ),
).accounts as Record<string, { username: string; password: string }>;
async function enter(page: Page) {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(accounts.duena.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(accounts.duena.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await page.getByRole("button", { name: /Central/ }).click();
  await expect(
    page.getByRole("heading", { name: "Tu negocio, a mano" }),
  ).toBeVisible();
  return (await (await page.request.get("/api/v1/auth/me")).json()).activeBranch
    .id as string;
}
async function post(page: Page, url: string, body: unknown) {
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const result = await page.request.post(url, {
    data: body,
    headers: { [csrf.headerName]: csrf.token },
  });
  expect(result.ok(), await result.text()).toBe(true);
  return result;
}
async function remove(page: Page, kind: string, name: string) {
  await page
    .getByRole("button", { name: `Eliminar ${kind}: ${name}`, exact: true })
    .click();
  const dialog = page.getByRole("alertdialog");
  await expect(dialog).toHaveAccessibleName(`¿Eliminar «${name}»?`);
  await dialog
    .getByRole("button", { name: "Sí, eliminar", exact: true })
    .click();
  await expect(dialog).toHaveCount(0);
}

test("el dueño elimina y recupera ingredientes; stock y categorías usadas quedan protegidos", async ({
  page,
}) => {
  test.setTimeout(90000);
  const branch = await enter(page);
  const suffix = randomUUID().slice(0, 8);
  const name = `Referencia para eliminar ${suffix}`;
  await page.goto("/ingredientes/nuevo");
  await page.getByLabel("Nombre del ingrediente").fill(name);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: "Alimentos y envases",
  });
  await selectRecord(page.getByLabel("Unidad para contar o medir"), {
    label: "Unidad (u)",
  });
  await page
    .getByRole("button", { name: "Guardar ingrediente", exact: true })
    .click();
  await page.getByLabel("Buscar ingrediente o envase").fill(name);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
  const card = page.locator(".ingredient-card").filter({ hasText: name });
  const trigger = card.getByRole("button", {
    name: `Eliminar ingrediente: ${name}`,
    exact: true,
  });
  await trigger.click();
  await expect(
    page.getByRole("button", { name: "Cancelar", exact: true }),
  ).toBeFocused();
  await page.screenshot({
    path: "test-results/eliminar-ingrediente-escritorio.png",
    fullPage: true,
  });
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.keyboard.press("Escape");
  await expect(trigger).toBeFocused();
  await remove(page, "ingrediente", name);
  await expect(card).toHaveCount(0);
  await page.getByLabel("Mostrar ingredientes inactivos").check();
  await expect(card.getByText("Desactivado", { exact: true })).toBeVisible();
  await card.getByRole("link", { name: "Editar", exact: true }).click();
  const ingredient = page.url().split("/").at(-1)!;
  await page.getByText("Más opciones", { exact: true }).click();
  await page.getByLabel("Ingrediente activo", { exact: true }).check();
  await page
    .getByRole("button", { name: "Guardar ingrediente", exact: true })
    .click();
  await expect(page).toHaveURL(/\/ingredientes$/);
  await post(page, `/api/v1/stock/${branch}/opening`, {
    operationId: randomUUID(),
    ingredientId: ingredient,
    quantity: "2",
    unitCost: "4",
    costKnown: true,
    reason: "Apertura aislada para comprobar eliminación",
  });
  await page.getByLabel("Buscar ingrediente o envase").fill(name);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
  await page.setViewportSize({ width: 390, height: 844 });
  await page
    .getByRole("button", { name: `Eliminar ingrediente: ${name}`, exact: true })
    .click();
  await page
    .getByRole("alertdialog")
    .getByRole("button", { name: "Sí, eliminar", exact: true })
    .click();
  await expect(page.getByRole("alert")).toContainText("existencias");
  await page.screenshot({
    path: "test-results/eliminar-bloqueado-movil.png",
    fullPage: true,
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.getByRole("button", { name: "Cancelar", exact: true }).click();

  await page.goto(`/inventario/${ingredient}/presentaciones`);
  await expect(page).toHaveURL(/\/inventario$/);
  await expect(
    page.getByRole("heading", { name: "Inventario", exact: true }),
  ).toBeVisible();
  await expect(page.getByLabel("Nombre para reconocerla")).toHaveCount(0);

  const empty = `Categoría vacía ${suffix}`;
  await post(page, `/api/v1/ingredients/${branch}/categories`, { name: empty });
  await page.goto("/ingredientes/categorias");
  await remove(page, "categoría", empty);
  await expect(
    page.getByRole("heading", { name: empty, exact: true }),
  ).toHaveCount(0);
  await page
    .getByRole("button", {
      name: "Eliminar categoría: Alimentos y envases",
      exact: true,
    })
    .click();
  await page
    .getByRole("alertdialog")
    .getByRole("button", { name: "Sí, eliminar", exact: true })
    .click();
  await expect(page.getByRole("alert")).toContainText("tiene ingredientes");
  await page.getByRole("button", { name: "Cancelar", exact: true }).click();
});

test("eliminar usuario revoca su acceso y descartar borradores y preferencias conserva la historia", async ({
  page,
}) => {
  test.setTimeout(90000);
  const branch = await enter(page);
  const suffix = randomUUID().slice(0, 8);
  const person = `Persona eliminable ${suffix}`;
  await page.goto("/usuarios/nuevo");
  await page.getByLabel("Nombre completo", { exact: true }).fill(person);
  await page
    .getByLabel("Usuario para entrar", { exact: true })
    .fill(`baja-${suffix}`);
  await page
    .getByLabel("Contraseña inicial", { exact: true })
    .fill(randomUUID());
  const initial = await page
    .getByLabel("Contraseña inicial", { exact: true })
    .inputValue();
  await page.getByLabel("Repetir contraseña", { exact: true }).fill(initial);
  await page
    .getByRole("button", { name: "Crear usuario", exact: true })
    .click();
  await remove(page, "usuario", person);
  await expect(
    page.getByRole("heading", { name: person, exact: true }),
  ).toHaveCount(0);
  await page.getByLabel("Mostrar usuarios inactivos").check();
  const personCard = page.locator(".users-card").filter({ hasText: person });
  await expect(
    personCard.getByText("Acceso desactivado", { exact: true }),
  ).toBeVisible();
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const self = await (await page.request.get("/api/v1/auth/me")).json();
  const rejected = await page.request.delete(
    `/api/v1/admin/users/${self.user.id}?revision=0`,
    { headers: { [csrf.headerName]: csrf.token } },
  );
  expect(rejected.status()).toBe(400);

  await page.goto("/productos/nuevo");
  const product = `Borrador eliminable ${suffix}`;
  await page.getByLabel("Nombre del producto").fill(product);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: "Pollos",
  });
  await page.getByLabel(/Precio en Central/).fill("20");
  await page
    .getByRole("button", { name: "Guardar producto", exact: true })
    .click();
  await expect(
    page.getByRole("heading", { name: product, exact: true }),
  ).toBeVisible();
  const productId = page.url().split("/").at(-1)!;
  await page
    .getByRole("link", { name: "Preparar receta", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Preparar receta", exact: true })
    .click();
  await selectRecord(page.getByLabel("Buscar ingrediente", { exact: true }), {
    label: "Pollo cocido (u)",
  });
  await page
    .getByRole("button", { name: "Guardar borrador", exact: true })
    .click();
  await expect(page.getByRole("status")).toContainText("Borrador guardado");
  await page.locator(".recipe-history details summary").click();
  await remove(page, "receta", "Versión 1");
  await expect(
    page.getByRole("button", { name: "Preparar receta", exact: true }),
  ).toBeVisible();
  await expect(
    page.getByText("Versión 1 · Retirada", { exact: false }),
  ).toHaveCount(0);
  await page.goto(`/productos/${productId}/opciones`);
  await page.getByLabel("Nombre del botón").fill(`Indicación ${suffix}`);
  await page
    .getByRole("button", { name: "Guardar preferencia", exact: true })
    .click();
  await remove(page, "preferencia", `Indicación ${suffix}`);
  await expect(
    page.getByRole("heading", { name: `Indicación ${suffix}`, exact: true }),
  ).toHaveCount(0);
  await page.getByLabel("Mostrar preferencias inactivas").check();
  await expect(
    page.getByText("Inactiva · Se conserva en pedidos anteriores"),
  ).toBeVisible();
  const emptyProductCategory = `Categoría producto vacía ${suffix}`;
  await post(page, `/api/v1/catalog/${branch}/categories`, {
    name: emptyProductCategory,
  });
  await page.goto("/productos/categorias");
  await remove(page, "categoría", emptyProductCategory);
  await expect(
    page.getByRole("heading", { name: emptyProductCategory, exact: true }),
  ).toHaveCount(0);
});

test("categoría con productos ya eliminados se retira del panel y conserva sus referencias", async ({
  page,
}) => {
  const branch = await enter(page),
    suffix = randomUUID().slice(0, 8),
    name = `Categoría histórica ${suffix}`;
  const category = await (
    await post(page, `/api/v1/catalog/${branch}/categories`, { name })
  ).json();
  const product = await (
    await post(page, `/api/v1/catalog/${branch}/products`, {
      product: {
        code: `CAT-${suffix}`,
        name: `Producto eliminado ${suffix}`,
        description: "",
        categoryId: category.id,
        active: true,
        revision: null,
      },
      price: "20",
    })
  ).json();
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const archived = await page.request.delete(
    `/api/v1/catalog/${branch}/products/${product.id}`,
    {
      params: { revision: product.revision },
      headers: { [csrf.headerName]: csrf.token },
    },
  );
  expect(archived.ok(), await archived.text()).toBe(true);
  await page.goto("/productos/categorias");
  await expect(page.getByRole("heading", { name, exact: true })).toBeVisible();
  await remove(page, "categoría", name);
  await expect(page.getByRole("heading", { name, exact: true })).toHaveCount(0);
  expect(
    (
      await (
        await page.request.get(`/api/v1/catalog/${branch}/categories`)
      ).json()
    ).some((c: { id: string }) => c.id === category.id),
  ).toBe(false);
  const state = await (
    await page.request.get(`/api/v1/catalog/${branch}/products/creation`, {
      params: { code: `CAT-${suffix}` },
    })
  ).json();
  expect(state.archived).toBe(true);
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
});
