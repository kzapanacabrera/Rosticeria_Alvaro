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
  const token = await (await page.request.get("/api/v1/auth/csrf")).json();
  const r = await page.request.post(path, {
    data,
    headers: { [token.headerName]: token.token },
  });
  expect(r.ok(), `${path}: ${await r.text()}`).toBe(true);
  return r.json();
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
test("devoluciones, pérdidas, pagos y correcciones se conectan y conservan su identificación", async ({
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
  const session = await (await page.request.get("/api/v1/auth/me")).json();
  const branch = session.branches.find(
    (b: { name: string }) => b.name === "Segunda sucursal",
  ).id as string;
  await post(page, "/api/v1/auth/branch", { branchId: branch });
  const stock = await (
    await page.request.get(`/api/v1/stock/${branch}`)
  ).json();
  const cooked = stock.items.find(
    (item: { name: string }) => item.name === "Pollo cocido",
  );
  for (const [name, quantity, unitCost] of [
    ["Pollo cocido", "8", "40"],
    ["Papas", "10", "4"],
    ["Caja para llevar", "20", "1"],
  ]) {
    const i = stock.items.find((x: { name: string }) => x.name === name);
    if (i.canInitialize)
      await post(page, `/api/v1/stock/${branch}/opening`, {
        operationId: randomUUID(),
        ingredientId: i.id,
        quantity,
        unitCost,
        reason: "Preparación aislada",
      });
  }
  let context = await (
    await page.request.get(`/api/v1/counter/${branch}`)
  ).json();
  if (!context.turn) {
    await post(page, `/api/v1/counter/${branch}/open`, {
      operationId: randomUUID(),
      opening: "100.00",
    });
    context = await (
      await page.request.get(`/api/v1/counter/${branch}`)
    ).json();
  }
  const menu = await (
      await page.request.get(`/api/v1/counter/${branch}/menu`)
    ).json(),
    product = menu.items.find((p: { name: string }) => p.name === "1/4 pollo"),
    lineId = randomUUID();
  const quote = await post(page, "/api/v1/counter/quote", {
    branchId: branch,
    modality: "PARA_LLEVAR",
    lines: [{ productId: product.id, quantity: 1, lineId, optionIds: [] }],
  });
  const cash = context.paymentMethods.find(
      (m: { group: string }) => m.group === "EFECTIVO",
    ),
    qr = context.paymentMethods.find(
      (m: { group: string }) => m.group === "QR",
    );
  const sale = await post(page, "/api/v1/counter/checkout", {
    operationId: randomUUID(),
    branchId: branch,
    turnId: context.turn.id,
    modality: "PARA_LLEVAR",
    lines: [
      {
        productId: product.id,
        quantity: 1,
        unitPrice: quote.lines[0].unitPrice,
        recipeId: quote.lines[0].recipeId,
        lineId,
        optionIds: [],
      },
    ],
    payments: [
      {
        methodId: cash.id,
        amount: "10.00",
        received: "10.00",
        reference: null,
      },
      {
        methodId: qr.id,
        amount: "15.00",
        received: "15.00",
        reference: `TEST-${randomUUID()}`,
      },
    ],
  });
  await page.goto(`/ventas/${sale.orderId}`);
  await page.getByLabel("¿Qué necesitas hacer?").selectOption("CANCEL");
  await page
    .getByLabel(/Referencia de devolución por/)
    .fill(`DEV-${randomUUID()}`);
  await page
    .getByLabel("Motivo", { exact: true })
    .fill("Pedido cancelado por el cliente");
  await accessible(page);
  await page.getByRole("button", { name: "Revisar operación" }).click();
  await page.screenshot({
    path: info.outputPath("anular-venta.png"),
    fullPage: true,
  });
  await page.getByRole("button", { name: "Confirmar y guardar" }).dblclick();
  await expect(page.getByText("Venta anulada", { exact: false })).toBeVisible();
  const detail = await (
    await page.request.get(`/api/v1/sales/management/${branch}/${sale.orderId}`)
  ).json();
  expect(detail.sale.refunded).toBe("25.00");
  expect(detail.refunds).toHaveLength(2);
  await page.goto("/perdidas");
  await selectRecord(
    page.getByLabel("¿Qué producto del inventario?"),
    cooked.id,
  );
  const metadata = await (
    await page.request.get(
      `/api/v1/stock/${branch}/actions/metadata?ingredient=${cooked.id}`,
    )
  ).json();
  await selectRecord(
    page.getByLabel("Tipo de pérdida"),
    metadata.wasteTypes[0].id,
  );
  await page.getByLabel(/Cantidad de este movimiento/).fill("0,25");
  await page
    .getByLabel("Motivo o explicación")
    .fill("Porción que no se pudo aprovechar");
  await page.setViewportSize({ width: 390, height: 844 });
  await accessible(page);
  await page.screenshot({
    path: info.outputPath("perdida-movil.png"),
    fullPage: true,
  });
  await page.getByRole("button", { name: "Revisar operación" }).click();
  await page.getByRole("button", { name: "Confirmar y guardar" }).click();
  await expect(page.getByText(/Operación registrada/)).toBeVisible();
  const expenseMeta = await (
    await page.request.get(`/api/v1/expenses/${branch}/metadata`)
  ).json();
  const concept = `Gasto para corregir ${randomUUID()}`;
  const expense = await post(page, `/api/v1/expenses/${branch}`, {
    operationId: randomUUID(),
    categoryId: expenseMeta.categories[0].id,
    date: businessToday(),
    concept,
    amount: "5.00",
    disbursement: "PENDIENTE",
    receipt: null,
  });
  await page.goto("/pagos");
  await page
    .locator("li")
    .filter({ hasText: concept })
    .getByRole("button", { name: "Registrar pago" })
    .click();
  await page.getByLabel("¿De dónde salió el dinero?").selectOption("CAJA");
  await accessible(page);
  await page.getByRole("button", { name: "Revisar operación" }).click();
  await page.getByRole("button", { name: "Confirmar y guardar" }).click();
  await expect(page.getByText(/Operación registrada/)).toBeVisible();
  const paid = await (
    await page.request.get(`/api/v1/expenses/${branch}/${expense.id}`)
  ).json();
  expect(paid.paid).toBe("5.00");
  expect(paid.outstanding).toBe("0.00");
  await page.goto(`/gastos/${expense.id}/corregir`);
  await page.getByLabel(/Confirmo que ya recuperé/).check();
  await page
    .getByLabel("Motivo de la corrección")
    .fill("Se registró por error");
  await page.getByRole("button", { name: "Revisar operación" }).click();
  await page.getByRole("button", { name: "Confirmar y guardar" }).click();
  await expect(page.getByText(/Este gasto está anulado/)).toBeVisible();
  await page.goto("/pagos");
  await page
    .getByRole("heading", { name: "Dinero pagado y retirado" })
    .waitFor();
  await accessible(page);
  await page.addStyleTag({ content: "html {font-size:200% !important;}" });
  await accessible(page);
  await page.screenshot({
    path: info.outputPath("pagos-movil-texto-grande.png"),
    fullPage: true,
  });
  await page.goto("/negocio");
  await page.getByLabel("Nombre que aparece en pedidos y tickets").waitFor();
  await accessible(page);
});
