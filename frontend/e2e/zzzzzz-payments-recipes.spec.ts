import { test, expect, Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { randomUUID } from "node:crypto";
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
test("dueño adjunta comprobante, separa cuatro orígenes y edita o elimina versiones conservando receta anterior", async ({
  page,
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
  const meta = await (
    await page.request.get(`/api/v1/expenses/${branch}/metadata`)
  ).json();
  const name = `Compra documentada ${randomUUID().slice(0, 7)}`;
  const doc = await write(page, `/api/v1/expenses/${branch}`, {
    operationId: randomUUID(),
    categoryId: meta.categories[0].id,
    date: new Intl.DateTimeFormat("en-CA", {
      timeZone: "America/La_Paz",
      year: "numeric",
      month: "2-digit",
      day: "2-digit",
    }).format(new Date()),
    concept: name,
    amount: "40",
    disbursement: "PENDIENTE",
    receipt: null,
  });
  await page.goto("/pagos");
  const item = page.locator(".admin-records>li").filter({ hasText: name });
  await item
    .getByRole("button", { name: "Registrar pago", exact: true })
    .click();
  await expect(
    page.getByLabel("¿De dónde salió el dinero?").locator("option"),
  ).toHaveCount(4);
  await page.getByLabel("¿De dónde salió el dinero?").selectOption("BANK_BOX");
  await page.getByLabel("Importe (Bs)", { exact: true }).fill("10");
  await page.getByLabel("Adjuntar comprobante (opcional)").setInputFiles({
    name: "comprobante.pdf",
    mimeType: "application/pdf",
    buffer: Buffer.from("%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\n%%EOF"),
  });
  await expect(
    page.getByText("Adjunto: comprobante.pdf", { exact: false }),
  ).toBeVisible();
  await page
    .getByRole("button", { name: "Revisar operación", exact: true })
    .click();
  await expect(page.getByText(/Se reflejará en el saldo QR/)).toBeVisible();
  await page
    .getByRole("button", { name: "Confirmar y guardar", exact: true })
    .click();
  await expect(
    page.getByRole("status").filter({ hasText: "Operación registrada" }),
  ).toBeVisible();
  const download = page.waitForEvent("download");
  await page
    .getByRole("button", { name: "Descargar comprobante", exact: true })
    .first()
    .click();
  await (await download).saveAs(info.outputPath("comprobante-descargado.pdf"));
  await expect(
    page
      .locator(".admin-records>li")
      .filter({ hasText: name })
      .getByText("Origen: Cuenta bancaria de la caja — QR", { exact: true }),
  ).toBeVisible();
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: info.outputPath("pagos-con-comprobante.png"),
    fullPage: true,
  });
  await page.goto("/pagos");
  await page
    .locator(".admin-records>li")
    .filter({ hasText: name })
    .getByRole("button", { name: "Registrar pago", exact: true })
    .click();
  await page
    .getByLabel("¿De dónde salió el dinero?")
    .selectOption("CASH_EXTERNAL");
  await page.getByLabel("Importe (Bs)", { exact: true }).fill("5");
  await expect(page.getByLabel(/Referencia o comprobante/)).toHaveValue(
    "Efectivo",
  );
  await page
    .getByRole("button", { name: "Revisar operación", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Confirmar y guardar", exact: true })
    .click();
  await expect(
    page.getByRole("status").filter({ hasText: "Operación registrada" }),
  ).toBeVisible();
  const pending = await (
    await page.request.get(`/api/v1/payments/administration/${branch}/pending`)
  ).json();
  expect(
    pending.items.find(
      (x: { id: string; kind: string }) =>
        x.id === doc.id && x.kind === "EXPENSE",
    ).pending,
  ).toBe("25.00");
  const choices = await (
    await page.request.get(`/api/v1/ingredients/${branch}/options`)
  ).json();
  const chicken = await write(page, `/api/v1/ingredients/${branch}`, {
    code: `FRAC-${randomUUID().slice(0, 8)}`,
    name: `Pollo fraccionado ${randomUUID().slice(0, 7)}`,
    categoryId: choices.categories[0].id,
    unitId: choices.units.find((u: { symbol: string }) => u.symbol === "u").id,
    nature: "CRUDO",
    active: true,
    revision: null,
  });
  const categories = await (
    await page.request.get(`/api/v1/catalog/${branch}/categories`)
  ).json();
  const product = await write(page, `/api/v1/catalog/${branch}/products`, {
    product: {
      code: `REC-${randomUUID().slice(0, 8)}`,
      name: `Fracciones ${randomUUID().slice(0, 7)}`,
      categoryId: categories[0].id,
      active: true,
      revision: null,
    },
    price: "25",
    saleMode: "RECETA",
  });
  const base = `/api/v1/catalog/${branch}/products/${product.id}`;
  const draft = await write(page, `${base}/recipes`, {});
  const saved = await write(
    page,
    `${base}/recipes/${draft.id}`,
    {
      description: "Cuarto",
      revision: draft.revision,
      lines: [
        {
          ingredientId: chicken.id,
          quantity: "0.25",
          waste: "0",
          modality: "TODAS",
        },
      ],
    },
    "PUT",
  );
  await write(page, `${base}/recipes/${draft.id}/publish`, {
    revision: saved.revision,
  });
  await page.goto(`/productos/${product.id}/receta`);
  await page
    .getByRole("button", { name: "Crear nueva versión", exact: true })
    .click();
  await expect(
    page.locator(".recipe-editor").getByRole("button", { name: /Eliminar/ }),
  ).toHaveCount(0);
  await page
    .getByRole("button", { name: `1/2 de ${chicken.name}`, exact: true })
    .click();
  await expect(
    page.getByLabel(`Cantidad de ${chicken.name} (u)`, { exact: true }),
  ).toHaveValue("0.5");
  await page
    .getByRole("button", { name: "Guardar y publicar", exact: true })
    .click();
  await expect(page.getByRole("status")).toContainText("Receta publicada");
  const first = page
    .locator(".recipe-history details")
    .filter({ hasText: "Versión 1" });
  await first.locator("summary").click();
  await first
    .getByRole("button", { name: "Editar versión 1", exact: true })
    .click();
  await expect(
    page.getByLabel(`Cantidad de ${chicken.name} (u)`, { exact: true }),
  ).toHaveValue("0.25");
  await page
    .getByRole("button", { name: `1/8 de ${chicken.name}`, exact: true })
    .click();
  await page
    .getByRole("button", { name: "Guardar borrador", exact: true })
    .click();
  await expect(page.getByRole("status")).toContainText("Borrador guardado");
  const third = page
    .locator(".recipe-history details")
    .filter({ hasText: "Versión 3" });
  await third.locator("summary").click();
  await third.getByRole("button", { name: /Eliminar/ }).click();
  await page
    .getByRole("alertdialog")
    .getByRole("button", { name: "Sí, eliminar", exact: true })
    .click();
  await expect(third).toHaveCount(0);
  await expect(page.locator(".recipe-history")).toContainText("Versión 2");
  const recipes = await (await page.request.get(`${base}/recipes`)).json();
  expect(
    recipes.find((r: { version: number }) => r.version === 1).lines[0].quantity,
  ).toMatch(/^0\.250*$/);
  expect(
    recipes.find((r: { version: number }) => r.version === 2).lines[0].quantity,
  ).toMatch(/^0\.50*$/);
  await page.setViewportSize({ width: 390, height: 844 });
  await page.addStyleTag({ content: "html{font-size:200%!important}" });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: info.outputPath("recetas-movil-200.png"),
    fullPage: true,
  });
  await page.goto("/pagos");
  await page.addStyleTag({ content: "html{font-size:200%!important}" });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  await expect(
    page.getByLabel("Adjuntar comprobante (opcional)"),
  ).toBeVisible();
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: info.outputPath("pagos-movil-200.png"),
    fullPage: true,
  });
});
