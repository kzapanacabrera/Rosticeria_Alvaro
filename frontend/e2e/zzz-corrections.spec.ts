import { selectRecord } from "./recordChoice";
import { test, expect, Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { randomUUID } from "node:crypto";
import { businessToday } from "../src/shared/periods";
const demo = JSON.parse(
  readFileSync(
    resolve(
      process.env.SPIEDO_E2E_ACCESS_FILE ||
        "../backend/target/demo-access.json",
    ),
    "utf8",
  ),
) as { accounts: Record<string, { username: string; password: string }> };
async function post(page: Page, path: string, data: unknown) {
  const c = await (await page.request.get("/api/v1/auth/csrf")).json();
  const r = await page.request.post(path, {
    data,
    headers: { [c.headerName]: c.token },
  });
  expect(r.ok(), `${path}: ${await r.text()}`).toBe(true);
  return r.json();
}
async function save(page: Page) {
  await page
    .getByRole("button", { name: "Revisar operación", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Confirmar y guardar", exact: true })
    .click();
  await expect(page.getByText(/Operación registrada/)).toBeVisible();
}
async function accessible(page: Page) {
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
}

test("costos pendientes, compras corregidas, reintegros e inventario conservan stock y pagos", async ({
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
    page.getByRole("heading", { name: "Tu negocio, a mano" }),
  ).toBeVisible();
  const me = await (await page.request.get("/api/v1/auth/me")).json(),
    branch = me.activeBranch.id as string,
    name = `Bebida costo pendiente ${randomUUID().slice(0, 8)}`,
    day = businessToday();
  await page.goto("/productos/nuevo");
  await page.getByLabel("Nombre del producto").fill(name);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    index: 0,
  });
  await page.getByLabel(/Precio en Central/).fill("6");
  await page
    .getByLabel("¿El producto necesita receta?")
    .selectOption("DIRECTA");
  await page.getByLabel("Anotar las unidades que ya tengo").check();
  await page.getByLabel("¿Cuántas unidades tienes?").fill("8");
  await page.getByLabel("¿Conoces el costo por unidad?").selectOption("no");
  await accessible(page);
  const response = page.waitForResponse(
    (r) =>
      r.url().endsWith(`/api/v1/catalog/${branch}/products`) &&
      r.request().method() === "POST",
  );
  await page
    .getByRole("button", { name: "Guardar producto", exact: true })
    .click();
  const product = await (await response).json(),
    ingredient = product.directIngredientId as string;
  let ctx = await (await page.request.get(`/api/v1/counter/${branch}`)).json();
  if (!ctx.turn) {
    await post(page, `/api/v1/counter/${branch}/open`, {
      operationId: randomUUID(),
      opening: "100",
    });
    ctx = await (await page.request.get(`/api/v1/counter/${branch}`)).json();
  }
  const lineId = randomUUID(),
    q = await post(page, "/api/v1/counter/quote", {
      branchId: branch,
      modality: "PARA_LLEVAR",
      lines: [{ productId: product.id, quantity: 1, lineId, optionIds: [] }],
    });
  await post(page, "/api/v1/counter/checkout", {
    operationId: randomUUID(),
    branchId: branch,
    turnId: ctx.turn.id,
    modality: "PARA_LLEVAR",
    lines: [
      {
        productId: product.id,
        quantity: 1,
        lineId,
        optionIds: [],
        unitPrice: q.lines[0].unitPrice,
        recipeId: q.lines[0].recipeId,
      },
    ],
    payments: [
      {
        methodId: ctx.paymentMethods.find(
          (m: { group: string }) => m.group === "EFECTIVO",
        ).id,
        amount: "6",
        received: "10",
        reference: null,
      },
    ],
  });
  const dashboard = await (
    await page.request.get(
      `/api/v1/reports/dashboard/${branch}?from=${day}&to=${day}`,
    )
  ).json();
  expect(dashboard.totals.result).toBeNull();
  await page.goto("/inventario/costos");
  await selectRecord(
    page.getByLabel("¿Qué costo vas a completar?"),
    `STOCK:${ingredient}`,
  );
  await page.getByLabel(/Costo confirmado por/).fill("3");
  await page
    .getByLabel("Referencia que respalda el costo")
    .fill("Conteo y factura de compra");
  await save(page);
  const pending = await (
    await page.request.get(
      `/api/v1/stock/${branch}/costs?from=${day}&to=${day}`,
    )
  ).json();
  const consumed = pending.find(
    (x: { kind: string; ingredientId: string }) =>
      x.kind === "VENTA" && x.ingredientId === ingredient,
  );
  await selectRecord(
    page.getByLabel("¿Qué costo vas a completar?"),
    `VENTA:${consumed.id}`,
  );
  await page.getByLabel(/Costo confirmado por/).fill("3");
  await page
    .getByLabel("Referencia que respalda el costo")
    .fill("Costo de la botella vendida");
  // La respuesta se pierde DESPUES de confirmar; recargar recupera por UUID sin repetir.
  await page.route(`**/api/v1/stock/${branch}/costs`, async (route) => {
    if (route.request().method() !== "POST") {
      await route.continue();
      return;
    }
    const r = await route.fetch();
    expect(r.ok()).toBe(true);
    await route.abort("failed");
  });
  await page
    .getByRole("button", { name: "Revisar operación", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Confirmar y guardar", exact: true })
    .click();
  await expect(
    page.getByRole("button", { name: "Comprobar resultado" }),
  ).toBeVisible();
  await page.reload();
  await page.getByRole("button", { name: "Comprobar resultado" }).click();
  await expect(page.getByText(/Operación registrada/)).toBeVisible();
  await page.unroute(`**/api/v1/stock/${branch}/costs`);
  await accessible(page);
  await page.screenshot({
    path: info.outputPath("costos-pendientes.png"),
    fullPage: true,
  });

  const packs = await (
    await page.request.get(
      `/api/v1/ingredients/${branch}/${ingredient}/presentations`,
    )
  ).json();
  const purchase = await post(page, `/api/v1/purchasing/${branch}`, {
    operationId: randomUUID(),
    document: null,
    date: day,
    notes: null,
    lines: [
      {
        ingredientId: ingredient,
        presentationId: packs.items[0].id,
        quantity: "10",
        unitPrice: "3",
        factor: "1",
      },
    ],
  });
  await post(page, `/api/v1/payments/administration/${branch}`, {
    operationId: randomUUID(),
    kind: "PURCHASE",
    targetId: purchase.id,
    amount: "30",
    mode: "BANCO",
    reference: "Pago aislado",
    reason: "Pago de compra",
    beneficiary: null,
  });
  await page.goto(`/compras/${purchase.id}/corregir`);
  await selectRecord(
    page.getByLabel("Producto de esta compra"),
    purchase.lines[0].id,
  );
  await page.getByLabel(/Cantidad que se resta/).fill("4");
  await page
    .getByLabel("Motivo de la corrección")
    .fill("Cuatro botellas devueltas de la compra");
  await save(page);
  let detail = await (
    await page.request.get(
      `/api/v1/purchasing/${branch}/corrections/${purchase.id}`,
    )
  ).json();
  expect(detail.currentTotal).toBe("18.00");
  expect(detail.credit).toBe("12.00");
  await page.setViewportSize({ width: 390, height: 844 });
  await accessible(page);
  await page.screenshot({
    path: info.outputPath("correccion-compra-movil.png"),
    fullPage: true,
  });
  await page.goto("/pagos/correcciones");
  await page.getByLabel("¿Qué vas a registrar?").selectOption("REFUND");
  await selectRecord(page.getByLabel("Compra con saldo a favor"), purchase.id);
  await page.getByLabel("Importe que realmente recibiste (Bs)").fill("12");
  await page.getByLabel("¿Cómo se refleja el dinero?").selectOption("BANCO");
  await page
    .getByLabel("Motivo y comprobación de la corrección")
    .fill("Se recuperaron doce bolivianos");
  await page.getByLabel("Referencia obligatoria").fill("Devolución aislada");
  await save(page);
  detail = await (
    await page.request.get(
      `/api/v1/purchasing/${branch}/corrections/${purchase.id}`,
    )
  ).json();
  expect(detail.credit).toBe("0.00");
  expect(detail.paid).toBe("18.00");
  await page.getByLabel("¿Qué vas a registrar?").selectOption("REVERSE");
  const payments = await (
    await page.request.get(
      `/api/v1/payments/administration/${branch}/corrections/payments?from=${day}&to=${day}`,
    )
  ).json();
  const payment = payments.find(
    (x: { targetId: string }) => x.targetId === purchase.id,
  );
  // Un reintegro ya recibido impide recuperar de nuevo el pago completo.
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const over = await page.request.post(
    `/api/v1/payments/administration/${branch}/corrections`,
    {
      data: {
        operationId: randomUUID(),
        kind: "REVERSE",
        targetId: payment.id,
        amount: null,
        mode: "BANCO",
        reason: "No duplicar devolución",
        reference: "Comprobante",
      },
      headers: { [csrf.headerName]: csrf.token },
    },
  );
  expect(over.status()).toBe(409);
  await accessible(page);
  await page.addStyleTag({ content: "html {font-size:200% !important;}" });
  await accessible(page);
  await page.screenshot({
    path: info.outputPath("correcciones-pagos-texto-grande.png"),
    fullPage: true,
  });
  expect(
    (await page.request.get(`/api/v1/production/${branch}`)).status(),
  ).toBe(403);
});
