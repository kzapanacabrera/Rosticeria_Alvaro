import { test, expect, Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { randomUUID } from "node:crypto";
import { selectRecord } from "./recordChoice";
import { cents, bolivianos } from "../src/shared/exact";
const demo = JSON.parse(
  readFileSync(
    resolve(
      process.env.SPIEDO_E2E_ACCESS_FILE ||
        "../backend/target/demo-access.json",
    ),
    "utf8",
  ),
);
async function write(page: Page, url: string, data: unknown) {
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const r = await page.request.post(url, {
    data,
    headers: { "X-CSRF-TOKEN": csrf.token },
  });
  expect(r.ok(), await r.text()).toBe(true);
  return r.json();
}
test("arroz: compras variables en kg, recetas en gramos y calculadora opcional conservan inventario", async ({
  page,
}, info) => {
  test.setTimeout(150000);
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
  const me = await (await page.request.get("/api/v1/auth/me")).json(),
    branch = me.activeBranch.id;
  const parts = new Intl.DateTimeFormat("en", {
    timeZone: "America/La_Paz",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(new Date());
  const day = ["year", "month", "day"]
    .map((k) => parts.find((p) => p.type === k)!.value)
    .join("-");
  const summary = async () =>
    (
      await page.request.get(`/api/v1/reports/dashboard/${branch}`, {
        params: { from: day, to: day },
      })
    ).json();
  const before = await summary();
  const name = `Arroz para platos ${randomUUID().slice(0, 7)}`;
  await page.goto("/ingredientes/nuevo");
  await page.getByLabel("Nombre del ingrediente", { exact: true }).fill(name);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: "Alimentos y envases",
  });
  await selectRecord(
    page.getByLabel("Unidad para contar o medir", { exact: true }),
    { label: "Kilogramo (kg)" },
  );
  const creation = page.waitForResponse(
    (r) =>
      r.url().endsWith(`/api/v1/ingredients/${branch}`) &&
      r.request().method() === "POST",
  );
  await page
    .getByRole("button", { name: "Guardar ingrediente", exact: true })
    .click();
  const ingredient = (await (await creation).json()).id;
  const balance = async () => {
    const r = await (
      await page.request.get(`/api/v1/stock/${branch}`, { params: { q: name } })
    ).json();
    return r.items.find((i: { id: string }) => i.id === ingredient)
      .available as string;
  };
  expect(await balance()).toMatch(/^0(?:\.0*)?$/);
  async function arrival(quantity: string, price: string, calculator = false) {
    await page.goto(`/compras/nueva?insumo=${ingredient}`);
    await expect(page.getByLabel("¿En qué presentación llegó?")).toHaveCount(0);
    await page
      .getByLabel(`Cantidad recibida de ${name} (kg)`, { exact: true })
      .fill(quantity);
    await page
      .getByLabel("Precio total de esta llegada (Bs)", { exact: true })
      .fill(price);
    if (calculator) {
      expect(await page.getByLabel("Cantidad a convertir").count()).toBe(0);
      await page
        .getByRole("button", { name: "Calculadora de conversión", exact: true })
        .click();
      await page.getByLabel("De", { exact: true }).selectOption("g");
      await page.getByLabel("A", { exact: true }).selectOption("kg");
      await page.getByLabel("Cantidad a convertir").fill("60");
      await expect(page.getByRole("status")).toHaveText("0,06 kg");
      await page.getByLabel("Cantidad a convertir").press("Enter");
      await expect(
        page.getByRole("heading", {
          name: "Comprueba antes de registrar la llegada",
        }),
      ).toHaveCount(0);
      await page.getByRole("button", { name: "Cerrar calculadora" }).click();
      await expect(page.getByLabel("Cantidad a convertir")).toHaveCount(0);
    }
    await expect(
      page.getByText(`Entrarán ${quantity} kg al inventario.`, { exact: true }),
    ).toBeVisible();
    expect(
      (
        await new AxeBuilder({ page })
          .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
          .analyze()
      ).violations,
    ).toEqual([]);
    await page.screenshot({
      path: info.outputPath(`compra-${quantity}kg.png`),
      fullPage: true,
    });
    await page
      .getByRole("button", { name: "Revisar compra", exact: true })
      .click();
    await page
      .getByRole("button", {
        name: "Confirmar llegada",
        exact: true,
      })
      .click();
    await expect(
      page.getByRole("heading", { name: "Compra recibida", exact: true }),
    ).toBeVisible();
  }
  await arrival("20", "160", true);
  expect(await balance()).toMatch(/^20(?:\.0*)?$/);
  const categories = await (
    await page.request.get(`/api/v1/catalog/${branch}/categories`)
  ).json();
  const product = await write(page, `/api/v1/catalog/${branch}/products`, {
    product: {
      code: `ARR-${randomUUID().slice(0, 8)}`,
      name: `Plato de arroz ${randomUUID().slice(0, 7)}`,
      description: "Porción para comprobar unidades",
      categoryId: categories[0].id,
      active: true,
      revision: null,
    },
    price: "25.00",
    saleMode: "RECETA",
  });
  async function recipe(grams: string, initial = false) {
    await page.goto(`/productos/${product.id}/receta`);
    await page
      .getByRole("button", {
        name: initial ? "Preparar receta" : "Crear nueva versión",
        exact: true,
      })
      .click();
    if (initial)
      await selectRecord(
        page.getByLabel("Buscar ingrediente", { exact: true }),
        { label: `${name} (kg)` },
      );
    await page.getByRole("button", { name: `${grams} g`, exact: true }).click();
    await expect(
      page.getByLabel(`Cantidad de ${name} (g)`, { exact: true }),
    ).toHaveValue(grams);
    await page.screenshot({
      path: info.outputPath(`receta-${grams}g.png`),
      fullPage: true,
    });
    await page
      .getByRole("button", { name: "Guardar y publicar", exact: true })
      .click();
    await expect(page.getByRole("status")).toHaveText(/Receta publicada/);
  }
  await recipe("60", true);
  async function sell() {
    let context = await (
      await page.request.get(`/api/v1/counter/${branch}`)
    ).json();
    if (!context.turn) {
      await write(page, `/api/v1/counter/${branch}/open`, {
        operationId: randomUUID(),
        opening: "100",
      });
      context = await (
        await page.request.get(`/api/v1/counter/${branch}`)
      ).json();
    }
    const lineId = randomUUID();
    const quote = await write(page, "/api/v1/counter/quote", {
      branchId: branch,
      modality: "SALON",
      lines: [{ productId: product.id, quantity: 1, lineId }],
    });
    await write(page, "/api/v1/counter/checkout", {
      operationId: randomUUID(),
      branchId: branch,
      turnId: context.turn.id,
      modality: "SALON",
      lines: quote.lines.map(
        (l: {
          productId: string;
          quantity: number;
          unitPrice: string;
          recipeId: string;
          lineId: string;
        }) => ({
          productId: l.productId,
          quantity: l.quantity,
          unitPrice: l.unitPrice,
          recipeId: l.recipeId,
          lineId: l.lineId,
        }),
      ),
      paymentMethodId: context.paymentMethods.find(
        (m: { group: string }) => m.group === "EFECTIVO",
      ).id,
      received: "50",
      reference: null,
    });
  }
  await sell();
  expect(await balance()).toMatch(/^19\.940*$/);
  await recipe("100");
  expect(await balance()).toMatch(/^19\.940*$/);
  await sell();
  expect(await balance()).toMatch(/^19\.840*$/);
  await arrival("10", "100");
  expect(await balance()).toMatch(/^29\.840*$/);
  await arrival("50", "500");
  expect(await balance()).toMatch(/^79\.840*$/);
  const after = await summary();
  expect(cents(after.totals.purchases) - cents(before.totals.purchases)).toBe(
    76000n,
  );
  expect(after.totals.expenses).toBe(before.totals.expenses);
  expect(after.moneyFlow.purchasesPaid).toBe(before.moneyFlow.purchasesPaid);
  await page.goto("/resumen");
  await expect(
    page.getByRole("heading", { name: "Resumen del negocio", exact: true }),
  ).toBeVisible();
  await expect(
    page.locator(".dashboard-metric").filter({ hasText: "Compras pagadas" }),
  ).toContainText(bolivianos(before.moneyFlow.purchasesPaid));
  await page.screenshot({
    path: info.outputPath("compras-en-resumen.png"),
    fullPage: true,
  });
  const packs = await (
    await page.request.get(
      `/api/v1/ingredients/${branch}/${ingredient}/presentations`,
    )
  ).json();
  expect(packs.items).toHaveLength(1);
  await page.goto(`/compras/nueva?insumo=${ingredient}`);
  await page
    .getByLabel(`Cantidad recibida de ${name} (kg)`, { exact: true })
    .fill("10");
  await page
    .getByLabel("Precio total de esta llegada (Bs)", { exact: true })
    .fill("100");
  await page.setViewportSize({ width: 390, height: 844 });
  await page.addStyleTag({ content: "html{font-size:200%!important}" });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: info.outputPath("compra-directa-movil-200.png"),
    fullPage: true,
  });
  await page.setViewportSize({ width: 1280, height: 900 });
  await page.goto("/inventario");
  await page.getByLabel("Buscar ingrediente o envase").fill(name);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
  await expect(
    page
      .locator(".stock-card")
      .filter({ hasText: name })
      .locator(".stock-amount"),
  ).toContainText("79,84");
  await page
    .getByRole("button", { name: "Calculadora de conversión", exact: true })
    .click();
  await page.getByLabel("¿Qué quieres convertir?").selectOption("packages");
  await page.getByLabel("Cantidad de sacos o cajas").fill("2");
  await page.getByLabel("Contenido de cada saco o caja").fill("50");
  await expect(page.getByRole("status")).toHaveText("100 kg");
  expect(await balance()).toMatch(/^79\.840*$/);
  await page.setViewportSize({ width: 390, height: 844 });
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.addStyleTag({ content: "html{font-size:200%!important}" });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: info.outputPath("inventario-calculadora-movil.png"),
    fullPage: true,
  });
});
