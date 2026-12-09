import { test, expect, Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

const demo = JSON.parse(
  readFileSync(
    resolve(
      process.env.SPIEDO_E2E_ACCESS_FILE ||
        "../backend/target/demo-access.json",
    ),
    "utf8",
  ),
) as { accounts: Record<string, { username: string; password: string }> };
async function login(page: Page, role: string) {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(demo.accounts[role].username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(demo.accounts[role].password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  if (role === "duena")
    await page.getByRole("button", { name: /Central/ }).click();
  await expect(
    page.getByRole("heading", {
      name: role === "duena" ? "Tu negocio, a mano" : "Listo para atender",
      exact: true,
    }),
  ).toBeVisible();
}
async function post(page: Page, url: string, data: unknown) {
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const result = await page.request.post(url, {
    data,
    headers: { [csrf.headerName]: csrf.token },
  });
  expect(result.ok(), await result.text()).toBe(true);
  return result.json();
}

test("opciones del pedido, cobro mixto y ticket sin duplicar inventario", async ({
  page,
}) => {
  test.setTimeout(120000);
  await page.addInitScript(() => {
    window.print = () => {};
  });
  await login(page, "duena");
  const me = await (await page.request.get("/api/v1/auth/me")).json();
  const branch = me.activeBranch.id as string;
  // Datos exclusivamente del LocalDemo desechable. También permite ejecutar este archivo solo.
  const stocks = await (
    await page.request.get(`/api/v1/stock/${branch}`)
  ).json();
  for (const item of stocks.items as {
    id: string;
    name: string;
    canInitialize: boolean;
  }[]) {
    if (
      item.canInitialize &&
      ["Pollo crudo", "Pollo cocido", "Papas", "Caja para llevar"].includes(
        item.name,
      )
    )
      await post(page, `/api/v1/stock/${branch}/opening`, {
        operationId: crypto.randomUUID(),
        ingredientId: item.id,
        quantity: "20",
        unitCost: ["Pollo crudo", "Pollo cocido"].includes(item.name)
          ? "40"
          : "4",
        reason: "Preparación aislada de navegador",
      });
  }
  await page.goto("/productos");
  await page.getByRole("link", { name: "Ver 1/4 pollo", exact: true }).click();
  const product = page.url().split("/").at(-1)!;
  const current = await (
    await page.request.get(`/api/v1/catalog/${branch}/products/${product}`)
  ).json();
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  expect(
    (
      await page.request.put(
        `/api/v1/catalog/${branch}/products/${product}/price`,
        {
          data: {
            price: "42.50",
            offered: true,
            revision: current.priceRevision,
          },
          headers: { [csrf.headerName]: csrf.token },
        },
      )
    ).ok(),
  ).toBe(true);
  await page.getByRole("link", { name: "Opciones del pedido" }).click();
  for (const name of ["Pechuga", "Pierna", "Papas bien doradas"]) {
    if (await page.getByRole("heading", { name, exact: true }).count())
      continue;
    await page.getByRole("button", { name, exact: true }).click();
    await page
      .getByRole("button", { name: "Guardar preferencia", exact: true })
      .click();
    await expect(
      page.getByRole("heading", { name, exact: true }),
    ).toBeVisible();
  }
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: "test-results/preferencias-administracion.png",
    fullPage: true,
  });
  await page
    .getByRole("button", { name: "Cerrar sesión", exact: true })
    .click();
  await expect(page.getByLabel("Tu usuario")).toBeVisible();
  await page.goto(`/?sucursal=${branch}`);
  await page.locator(".counter-opening, .counter-live").first().waitFor();
  if (
    await page.getByLabel("Efectivo que hay ahora en la caja (Bs)").isVisible()
  ) {
    await page.getByLabel("Efectivo que hay ahora en la caja (Bs)").fill("100");
    await page.getByRole("button", { name: "Abrir caja", exact: true }).click();
  }
  await expect(
    page.getByText("Caja abierta · Atención sin usuario", { exact: true }),
  ).toBeVisible();
  await page.getByRole("button", { name: /^Agregar 1\/4 pollo,/ }).click();
  const preferences = page.getByRole("dialog");
  await preferences
    .getByRole("button", { name: "Pechuga", exact: true })
    .click();
  await preferences
    .getByRole("button", { name: "Agregar al pedido", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Agregar uno de 1/4 pollo", exact: true })
    .click();
  await expect(page.getByLabel("Cantidad de 1/4 pollo")).toHaveText("2");
  await page.getByRole("button", { name: "Separar una unidad" }).click();
  const rows = page.locator(".counter-basket-lines > li");
  await expect(rows).toHaveCount(2);
  await rows
    .nth(1)
    .getByRole("button", {
      name: "Modificar opciones de 1/4 pollo",
      exact: true,
    })
    .click();
  await preferences
    .getByRole("button", { name: "Pierna", exact: true })
    .click();
  await expect(
    preferences.getByRole("button", { name: "Pechuga", exact: true }),
  ).toHaveAttribute("aria-pressed", "false");
  await preferences
    .getByRole("button", { name: "Guardar cambios", exact: true })
    .click();
  await rows
    .nth(0)
    .getByRole("button", {
      name: "Modificar opciones de 1/4 pollo",
      exact: true,
    })
    .click();
  await preferences
    .getByRole("button", { name: "Papas bien doradas", exact: true })
    .click();
  await preferences
    .getByRole("button", { name: "Guardar cambios", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Finalizar pedido e imprimir" })
    .click();
  await page.getByLabel("¿Cómo paga?").selectOption("MIXED");
  await page.getByLabel("Parte en efectivo (Bs)").fill("50");
  await expect(page.getByLabel("Resto por QR (Bs)")).toHaveText("Bs 35,00");
  await page.getByRole("button", { name: "Bs 100", exact: true }).click();
  await page
    .getByLabel("Referencia del pago confirmado")
    .fill("QR-NAVEGADOR-" + crypto.randomUUID());
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: "test-results/cobro-mixto-escritorio.png",
    fullPage: true,
  });
  await page.setViewportSize({ width: 390, height: 844 });
  await page.addStyleTag({ content: ":root{font-size:40px!important}" });
  expect(
    await page
      .locator("dialog")
      .evaluate((el) => el.scrollWidth <= el.clientWidth + 1),
  ).toBe(true);
  await page.screenshot({
    path: "test-results/cobro-mixto-movil-200.png",
    fullPage: true,
  });
  await page.addStyleTag({ content: ":root{font-size:20px!important}" });
  await page.setViewportSize({ width: 1280, height: 900 });
  const response = page.waitForResponse(
    (r) =>
      r.url().endsWith("/api/v1/counter/checkout") &&
      r.request().method() === "POST",
  );
  await page.getByRole("button", { name: "Cobrar e imprimir ticket" }).click();
  const receipt = await (await response).json();
  await expect(
    page.getByRole("heading", { name: "Venta registrada", exact: true }),
  ).toBeVisible();
  expect(receipt.total).toBe("85.00");
  expect(receipt.change).toBe("50.00");
  expect(receipt.payments.map((p: { amount: string }) => p.amount)).toEqual([
    "50.00",
    "35.00",
  ]);
  await expect(page.locator(".ticket-sheet")).not.toContainText("Pechuga");
  await expect(page.locator(".ticket-sheet")).not.toContainText("Pierna");
  await page.screenshot({
    path: "test-results/ticket-mixto.png",
    fullPage: true,
  });
  await login(page, "duena");
  await page.goto("/inicio");
  await expect(
    page.getByRole("heading", { name: "Tu negocio, a mano" }),
  ).toBeVisible();
  await expect(
    page.getByRole("link", { name: /pedidos de cocina/i }),
  ).toHaveCount(0);
  const result = await page.request.get(
    `/api/v1/counter/operations/${receipt.operationId}`,
  );
  expect(result.ok()).toBe(true);
  expect((await result.json()).total).toBe("85.00");
});
