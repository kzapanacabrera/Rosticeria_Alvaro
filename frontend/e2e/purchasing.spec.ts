import { selectRecord } from "./recordChoice";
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
async function login(page: Page) {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(demo.accounts.duena.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(demo.accounts.duena.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await page.getByRole("button", { name: /Central/ }).click();
  await expect(
    page.getByRole("heading", { name: "Tu negocio, a mano", exact: true }),
  ).toBeVisible();
}
async function purchase(
  page: Page,
  branch: string,
  ingredient: string,
  count: string,
  price: string,
) {
  await page.goto(`/compras/nueva?insumo=${ingredient}`);
  await expect(page.getByLabel("Proveedor que entrega")).toHaveCount(0);
  await expect(
    page.getByRole("link", { name: "Proveedores", exact: true }),
  ).toHaveCount(0);
  await expect(page.getByLabel("¿En qué presentación llegó?")).toHaveCount(0);
  await expect(
    page.getByRole("button", { name: "Agregar a la compra", exact: true }),
  ).toHaveCount(0);
  await expect(
    page.getByRole("link", { name: "Configurar docena, caja, saco o quintal" }),
  ).toHaveCount(0);
  await page.getByLabel(/Cantidad recibida de/).fill(count);
  await page
    .getByLabel("Precio total de esta llegada (Bs)", { exact: true })
    .fill(price);
  await page
    .getByRole("button", { name: "Revisar compra", exact: true })
    .click();
  await expect(
    page.getByRole("heading", {
      name: "Comprueba antes de registrar la llegada",
    }),
  ).toBeVisible();
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: "test-results/compra-revision.png",
    fullPage: true,
  });
  await page
    .getByRole("button", {
      name: "Confirmar llegada",
      exact: true,
    })
    .click();
  await expect(
    page.getByRole("heading", { name: "Compra recibida", exact: true }),
  ).toBeVisible();
  expect((await page.request.get(`/api/v1/purchasing/${branch}`)).ok()).toBe(
    true,
  );
}

test("compras por cantidad y total, sin proveedor ni presentación, costo promedio, venta por unidad e inventario conectado", async ({
  page,
}) => {
  test.setTimeout(180000);
  await page.addInitScript(() => {
    window.print = () => {};
  });
  await login(page);
  const me = await (await page.request.get("/api/v1/auth/me")).json();
  const branch = me.activeBranch.id as string;
  const suffix = Date.now().toString();
  const name = `Coca-Cola 500 ml ${suffix}`;
  await page.goto("/ingredientes/nuevo");
  await page.getByLabel("Nombre del ingrediente", { exact: true }).fill(name);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: "Alimentos y envases",
  });
  await selectRecord(
    page.getByLabel("Unidad para contar o medir", { exact: true }),
    { label: "Unidad (u)" },
  );
  await page
    .getByLabel("Tipo de ingrediente", { exact: true })
    .selectOption("BEBIDA");
  const creation = page.waitForResponse(
    (r) =>
      r.url().endsWith(`/api/v1/ingredients/${branch}`) &&
      r.request().method() === "POST",
  );
  await page
    .getByRole("button", { name: "Guardar ingrediente", exact: true })
    .click();
  const ingredient = (await (await creation).json()).id as string;
  await expect(
    page.getByRole("heading", { name: "Ingredientes y envases", exact: true }),
  ).toBeVisible();
  await page
    .getByRole("link", { name: `Foto de ${name}`, exact: true })
    .click();
  const image = await page.evaluate(() => {
    const canvas = document.createElement("canvas");
    canvas.width = 600;
    canvas.height = 400;
    const ctx = canvas.getContext("2d")!;
    ctx.fillStyle = "#ba3816";
    ctx.fillRect(0, 0, 600, 400);
    return canvas.toDataURL("image/png").split(",")[1];
  });
  await page.getByLabel("Elegir foto").setInputFiles({
    name: "bebida.png",
    mimeType: "image/png",
    buffer: Buffer.from(image, "base64"),
  });
  await page.getByRole("button", { name: "Guardar foto", exact: true }).click();
  await expect(
    page.getByRole("status").filter({ hasText: "Foto guardada." }),
  ).toBeVisible();
  await page.goto(`/inventario/${ingredient}/presentaciones`);
  await expect(page).toHaveURL(/\/inventario$/);
  await expect(
    page.getByRole("heading", { name: "Inventario", exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole("heading", { name: "Unidades de compra", exact: true }),
  ).toHaveCount(0);
  await page.getByLabel("Buscar ingrediente o envase").fill(name);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
  const emptyCard = page
    .locator(".stock-card")
    .filter({ has: page.getByRole("heading", { name, exact: true }) });
  await expect(emptyCard.locator(".stock-amount")).toHaveText("0 u");
  await expect(emptyCard.locator(".stock-photo img")).toBeVisible();
  await expect(
    emptyCard.getByRole("link", {
      name: /Cambiar foto|Unidades de compra|Cargar cantidad inicial/,
    }),
  ).toHaveCount(0);
  await expect(
    emptyCard.getByRole("link", { name: "Entradas y salidas", exact: true }),
  ).toBeVisible();
  await expect(
    emptyCard.getByRole("link", { name: "Comprar más", exact: true }),
  ).toBeVisible();
  await expect(emptyCard).not.toContainText("Costo promedio");
  await page.screenshot({
    path: "test-results/inventario-simple-sin-existencias.png",
    fullPage: true,
  });
  // El servidor confirma la compra y se pierde la respuesta: debe recuperarse sin registrar otra.
  let lost = false;
  await page.route(`**/api/v1/purchasing/${branch}`, async (route) => {
    if (!lost && route.request().method() === "POST") {
      lost = true;
      const response = await route.fetch();
      expect(route.request().postDataJSON()).not.toHaveProperty("supplierId");
      expect(response.ok()).toBe(true);
      await route.abort("failed");
    } else await route.continue();
  });
  await purchase(page, branch, ingredient, "24", "120");
  expect(lost).toBe(true);
  await expect(page.getByText("Entraron", { exact: false })).toContainText(
    "24 u",
  );
  const history = await (
    await page.request.get(`/api/v1/purchasing/${branch}`)
  ).json();
  expect(
    history.items.filter(
      (p: { id: string }) => p.id === page.url().split("/").at(-1),
    ),
  ).toHaveLength(1);
  await purchase(page, branch, ingredient, "6", "36");
  await page.goto("/inventario");
  await page.getByLabel("Buscar ingrediente o envase").fill(name);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
  const card = page
    .locator(".stock-card")
    .filter({ has: page.getByRole("heading", { name, exact: true }) });
  await expect(card.locator(".stock-amount")).toHaveText("30 u");
  await expect(card).not.toContainText("Costo promedio");
  await expect(
    card.getByRole("link", {
      name: /Cambiar foto|Unidades de compra|Cargar cantidad inicial/,
    }),
  ).toHaveCount(0);
  const stock = await (
    await page.request.get(`/api/v1/stock/${branch}`, { params: { q: name } })
  ).json();
  expect(
    stock.items.find((i: { id: string }) => i.id === ingredient).averageCost,
  ).toMatch(/^5\.20*$/);
  await page.screenshot({
    path: "test-results/inventario-simple-escritorio.png",
    fullPage: true,
  });
  await page.setViewportSize({ width: 390, height: 844 });
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.addStyleTag({ content: ":root{font-size:40px!important}" });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: "test-results/inventario-compras-movil-200.png",
    fullPage: true,
  });
  await page.addStyleTag({ content: ":root{font-size:20px!important}" });
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto("/productos/nuevo");
  await page.getByLabel("Nombre del producto", { exact: true }).fill(name);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: "Pollos",
  });
  await page.getByLabel(/^Precio en Central/).fill("8");
  await page
    .getByRole("button", { name: "Guardar producto", exact: true })
    .click();
  await page
    .getByRole("link", {
      name: "Cómo se descuenta del inventario",
      exact: true,
    })
    .click();
  await page
    .getByLabel("¿Cómo se vende?", { exact: true })
    .selectOption("DIRECTA");
  await selectRecord(
    page.getByLabel("Existencia o ingrediente", { exact: true }),
    { label: `${name} (u)` },
  );
  await page.getByLabel(/^Cantidad por cada producto vendido/).fill("1");
  await page
    .getByRole("button", { name: "Guardar forma de venta", exact: true })
    .click();
  await expect(
    page.getByRole("status").filter({ hasText: "Forma de venta guardada" }),
  ).toBeVisible();
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: "test-results/venta-unidad-configurada.png",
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
  await page.getByLabel("¿Qué va a llevar?", { exact: true }).fill(name);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
  const bottle = page.getByRole("button", {
    name: new RegExp(`^Agregar ${name},`),
  });
  await expect(bottle).toBeEnabled();
  await bottle.click();
  await bottle.click();
  await bottle.click();
  await page
    .getByRole("button", { name: "Finalizar pedido e imprimir", exact: true })
    .click();
  await page.getByRole("button", { name: "Monto exacto", exact: true }).click();
  await page
    .getByRole("button", { name: "Cobrar e imprimir ticket", exact: true })
    .click();
  await expect(
    page.getByRole("heading", { name: "Venta registrada", exact: true }),
  ).toBeVisible();
  await login(page);
  await page.goto(`/inventario/${ingredient}/movimientos`);
  await expect(
    page.getByRole("heading", { name: "Venta", exact: true }),
  ).toBeVisible();
  await expect(page.getByText("−3 u", { exact: true })).toBeVisible();
  await expect(page.getByText("27 u", { exact: true })).toBeVisible();
  await page.screenshot({
    path: "test-results/inventario-entradas-salidas.png",
    fullPage: true,
  });
});
