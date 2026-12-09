import { test, expect, Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { randomUUID } from "node:crypto";
import { selectRecord } from "./recordChoice";
const accounts = JSON.parse(
  readFileSync(
    resolve(
      process.env.SPIEDO_E2E_ACCESS_FILE ||
        "../backend/target/demo-access.json",
    ),
    "utf8",
  ),
).accounts;
async function write(page: Page, url: string, data: unknown, method = "POST") {
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const r = await page.request.fetch(url, {
    method,
    data,
    headers: { [csrf.headerName]: csrf.token },
  });
  expect(r.ok(), await r.text()).toBe(true);
  return r.json();
}
test("inventario por ingrediente, compra sin stock, pago efectivo y venta sin receta llegan al menú y al resumen", async ({
  page,
  browser,
}, info) => {
  test.setTimeout(240000);
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(accounts.duena.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(accounts.duena.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await page.getByRole("button", { name: /Central/ }).click();
  await expect(
    page.getByRole("heading", { name: "Tu negocio, a mano", exact: true }),
  ).toBeVisible();
  const me = await (await page.request.get("/api/v1/auth/me")).json(),
    branch = me.activeBranch.id;
  const opts = await (
    await page.request.get(`/api/v1/ingredients/${branch}/options`)
  ).json();
  const suffix = randomUUID().slice(0, 7),
    riceName = `Arroz manual ${suffix}`;
  await page.goto("/ingredientes/nuevo");
  await page
    .getByLabel("Nombre del ingrediente", { exact: true })
    .fill(riceName);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: opts.categories[0].name,
  });
  await selectRecord(
    page.getByLabel("Unidad para contar o medir", { exact: true }),
    { label: "Kilogramo (kg)" },
  );
  await page
    .getByLabel("¿Cómo controlar sus existencias?")
    .selectOption("MANUAL");
  const made = page.waitForResponse(
    (r) =>
      r.url().endsWith(`/api/v1/ingredients/${branch}`) &&
      r.request().method() === "POST",
  );
  await page
    .getByRole("button", { name: "Guardar ingrediente", exact: true })
    .click();
  const rice = await (await made).json();
  const untracked = await write(page, `/api/v1/ingredients/${branch}`, {
    name: `Sal sin existencias ${suffix}`,
    code: `SAL-${suffix}`,
    categoryId: opts.categories[0].id,
    unitId: opts.units.find((u: { symbol: string }) => u.symbol === "kg").id,
    nature: "CRUDO",
    active: true,
    stockControl: "SIN_CONTROL",
  });
  const day = new Intl.DateTimeFormat("en-CA", {
    timeZone: "America/La_Paz",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(new Date());
  const summary = async () =>
    (
      await page.request.get(`/api/v1/reports/dashboard/${branch}`, {
        params: { from: day, to: day },
      })
    ).json();
  const before = await summary();
  async function arrival(id: string, q: string, total: string) {
    await page.goto(`/compras/nueva?insumo=${id}`);
    await page.getByLabel(/Cantidad recibida de/).fill(q);
    await page
      .getByLabel("Precio total de esta llegada (Bs)", { exact: true })
      .fill(total);
    await page
      .getByRole("button", { name: "Revisar compra", exact: true })
      .click();
    const rec = page.waitForResponse(
      (r) =>
        r.url().endsWith(`/api/v1/purchasing/${branch}`) &&
        r.request().method() === "POST",
    );
    await page
      .getByRole("button", { name: "Confirmar llegada", exact: true })
      .click();
    await expect(
      page.getByRole("heading", { name: "Compra recibida", exact: true }),
    ).toBeVisible();
    return (await rec).json();
  }
  await arrival(rice.id, "20", "160");
  const free = await arrival(untracked.id, "2", "10");
  await expect(
    page.getByText("sin modificar existencias.", { exact: false }),
  ).toBeVisible();
  expect(free.lines[0].addsInventory).toBe(false);
  const after = await summary();
  expect(after.moneyFlow.purchasesPaid).toBe(before.moneyFlow.purchasesPaid);
  await write(page, `/api/v1/payments/administration/${branch}`, {
    operationId: randomUUID(),
    kind: "PURCHASE",
    targetId: free.id,
    amount: "10",
    mode: "CASH_EXTERNAL",
    reason: "Pago de compra sin stock",
    reference: "Efectivo",
  });
  expect(
    Number((await summary()).moneyFlow.purchasesPaid) -
      Number(before.moneyFlow.purchasesPaid),
  ).toBe(10);
  await page.goto("/productos/nuevo");
  const name = `Producto sin receta ${suffix}`;
  await page.getByLabel("Nombre del producto").fill(name);
  const cats = await (
    await page.request.get(`/api/v1/catalog/${branch}/categories`)
  ).json();
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: cats[0].name,
  });
  await page.getByLabel("Precio en Central (Bs)", { exact: true }).fill("15");
  await expect(page.getByText("Para empezar con pollo")).toHaveCount(0);
  const productResponse = page.waitForResponse(
    (r) =>
      r.url().endsWith(`/api/v1/catalog/${branch}/products`) &&
      r.request().method() === "POST",
  );
  await page
    .getByRole("button", { name: "Guardar producto", exact: true })
    .click();
  const product = await (await productResponse).json();
  expect(product.id).toBeTruthy();
  await expect(
    page.getByText(/Pendiente de configurar inventario/),
  ).toBeVisible();
  await page.goto("/menu");
  await expect(page.getByText(name, { exact: true })).toBeVisible();
  const menuDownload = page.waitForEvent("download");
  await page.getByRole("button", { name: "Descargar menú PDF" }).click();
  await (await menuDownload).saveAs(info.outputPath("menu-sin-receta.pdf"));
  const ctx = await browser.newContext();
  const counter = await ctx.newPage();
  await counter.addInitScript(() => {
    window.print = () => {};
  });
  try {
    await counter.goto(`/?sucursal=${branch}`);
    await counter.locator(".counter-opening,.counter-live").first().waitFor();
    if (
      await counter
        .getByLabel("Efectivo que hay ahora en la caja (Bs)")
        .isVisible()
    ) {
      await counter
        .getByLabel("Efectivo que hay ahora en la caja (Bs)")
        .fill("100");
      await counter
        .getByRole("button", { name: "Abrir caja", exact: true })
        .click();
    }
    await counter.getByLabel("¿Qué va a llevar?", { exact: true }).fill(name);
    await counter.getByRole("button", { name: "Buscar", exact: true }).click();
    await counter
      .getByRole("button", { name: new RegExp(`^Agregar ${name},`) })
      .click();
    await counter
      .getByRole("button", { name: "Finalizar pedido e imprimir", exact: true })
      .click();
    await counter
      .getByRole("button", { name: "Monto exacto", exact: false })
      .click();
    const sold = counter.waitForResponse(
      (r) =>
        r.url().endsWith("/api/v1/counter/checkout") &&
        r.request().method() === "POST",
    );
    await counter
      .getByRole("button", { name: "Cobrar e imprimir ticket", exact: true })
      .click();
    const receipt = await (await sold).json();
    expect(receipt.lines[0].recipeId).toBeNull();
    expect(receipt.total).toBe("15.00");
    await expect(
      counter.getByRole("heading", { name: "Venta registrada", exact: true }),
    ).toBeVisible();
    await expect(counter.locator(".ticket-sheet")).toContainText(name);
  } finally {
    await ctx.close();
  }
  await page.goto("/inventario/movimiento");
  await selectRecord(page.getByLabel("¿Qué producto del inventario?"), {
    label: `${riceName} · 20 kg disponibles`,
  });
  await page.getByLabel("¿Qué ocurrió?").selectOption("COUNT");
  await page.getByLabel(/Cantidad que contaste físicamente/).fill("18,5");
  await page
    .getByLabel("Motivo o explicación")
    .fill("Conteo de arroz al terminar el día");
  await page
    .getByRole("button", { name: "Revisar operación", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Confirmar y guardar", exact: true })
    .click();
  await expect(
    page.getByRole("status").filter({ hasText: "Operación registrada" }),
  ).toBeVisible();
  const stock = await (
    await page.request.get(`/api/v1/stock/${branch}`, {
      params: { q: riceName },
    })
  ).json();
  expect(Number(stock.items[0].available)).toBe(18.5);
  await page.goto("/resumen");
  await expect(
    page.getByText("Resultado de dinero", { exact: true }).first(),
  ).toBeVisible();
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: info.outputPath("resumen-dinero.png"),
    fullPage: true,
  });
  const pdf = page.waitForEvent("download");
  await page.getByRole("button", { name: /Descargar.*PDF/ }).click();
  await (await pdf).saveAs(info.outputPath("resumen-dinero.pdf"));
  await page.setViewportSize({ width: 390, height: 844 });
  await page.addStyleTag({ content: "html{font-size:200%!important}" });
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: info.outputPath("resumen-movil-200.png"),
    fullPage: true,
  });
  const overflow = await page.evaluate(() =>
    Array.from(document.querySelectorAll("body *"))
      .filter((e) => {
        const r = e.getBoundingClientRect();
        return (
          r.width > 0 &&
          r.right > innerWidth + 1 &&
          getComputedStyle(e.parentElement!).overflowX !== "auto"
        );
      })
      .slice(0, 12)
      .map((e) => ({
        tag: e.tagName,
        cls: e.className,
        text: e.textContent?.slice(0, 80),
        right: e.getBoundingClientRect().right,
      })),
  );
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
    JSON.stringify(overflow),
  ).toBe(true);
  await page.screenshot({
    path: info.outputPath("resumen-movil-200.png"),
    fullPage: true,
  });
});
