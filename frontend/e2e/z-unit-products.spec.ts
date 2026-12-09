import { selectRecord } from "./recordChoice";
import { test, expect, Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { randomUUID } from "node:crypto";
const demo = JSON.parse(
  readFileSync(
    resolve(
      process.env.SPIEDO_E2E_ACCESS_FILE ||
        "../backend/target/demo-access.json",
    ),
    "utf8",
  ),
) as { accounts: Record<string, { username: string; password: string }> };
async function post(page: Page, url: string, data: unknown) {
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const r = await page.request.post(url, {
    data,
    headers: { [csrf.headerName]: csrf.token },
  });
  expect(r.ok(), await r.text()).toBe(true);
  return r.json();
}
test("producto sin receta crea unidades reales, vende una y se puede quitar conservando la venta", async ({
  page,
  browser,
}, info) => {
  test.setTimeout(90000);
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(demo.accounts.duena.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(demo.accounts.duena.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await page.getByRole("button", { name: /Central/ }).click();
  await page
    .getByRole("link", { name: "Abrir productos", exact: true })
    .click();
  const me = await (await page.request.get("/api/v1/auth/me")).json(),
    branch = me.activeBranch.id as string,
    name = `Bebida por unidad ${randomUUID().slice(0, 8)}`;
  await page.getByRole("link", { name: "Nuevo producto", exact: true }).click();
  await page.getByLabel("Nombre del producto").fill(name);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    index: 0,
  });
  await page.getByLabel(/Precio en Central/).fill("6,00");
  await page
    .getByLabel("¿El producto necesita receta?")
    .selectOption("DIRECTA");
  await page.getByLabel("Anotar las unidades que ya tengo").check();
  await page.getByLabel("¿Cuántas unidades tienes?").fill("8");
  await page.getByLabel("¿Cuánto te costó cada unidad? (Bs)").fill("3,50");
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.setViewportSize({ width: 390, height: 844 });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: info.outputPath("crear-bebida-sin-receta.png"),
    fullPage: true,
  });
  let product = { id: "", saleMode: "", directIngredientId: "" };
  const creationUrl = `**/api/v1/catalog/${branch}/products`;
  await page.route(creationUrl, async (route) => {
    if (route.request().method() !== "POST") {
      await route.continue();
      return;
    }
    const response = await route.fetch();
    expect(response.ok(), await response.text()).toBe(true);
    product = await response.json();
    await route.abort("failed");
  });
  await page
    .getByRole("button", { name: "Guardar producto", exact: true })
    .dblclick();
  await expect(
    page.getByRole("button", { name: "Comprobar producto", exact: true }),
  ).toBeVisible();
  await page.unroute(creationUrl);
  await page.reload();
  await page
    .getByRole("button", { name: "Comprobar producto", exact: true })
    .click();
  expect(product.id).not.toBe("");
  await expect(page.getByRole("heading", { name, exact: true })).toBeVisible();
  expect(product.saleMode).toBe("DIRECTA");
  await expect(
    page.getByRole("link", { name: "Preparar receta", exact: true }),
  ).toHaveCount(0);
  const stock = async () => {
    const r = await page.request.get(`/api/v1/stock/${branch}`, {
      params: { q: name },
    });
    const data = await r.json();
    expect(
      data.items.filter((x: { name: string }) => x.name === name),
    ).toHaveLength(1);
    return data.items.find(
      (x: { id: string }) => x.id === product.directIngredientId,
    );
  };
  expect((await stock()).available).toBe("8.000000");
  const anonymous = await browser.newContext({
    baseURL: new URL(page.url()).origin,
  });
  const cashier = await anonymous.newPage();
  let sale;
  try {
    let ctx = await (
      await cashier.request.get(`/api/v1/counter/${branch}`)
    ).json();
    if (!ctx.turn) {
      await post(cashier, `/api/v1/counter/${branch}/open`, {
        operationId: randomUUID(),
        opening: "100.00",
      });
      ctx = await (
        await cashier.request.get(`/api/v1/counter/${branch}`)
      ).json();
    }
    const lineId = randomUUID(),
      quote = await post(cashier, "/api/v1/counter/quote", {
        branchId: branch,
        modality: "PARA_LLEVAR",
        lines: [{ productId: product.id, quantity: 1, lineId, optionIds: [] }],
      });
    const method = ctx.paymentMethods.find(
      (p: { group: string }) => p.group === "EFECTIVO",
    );
    sale = await post(cashier, "/api/v1/counter/checkout", {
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
          unitPrice: quote.lines[0].unitPrice,
          recipeId: quote.lines[0].recipeId,
        },
      ],
      payments: [
        {
          methodId: method.id,
          amount: "6.00",
          received: "10.00",
          reference: null,
        },
      ],
    });
  } finally {
    await anonymous.close();
  }
  expect((await stock()).available).toBe("7.000000");
  await page
    .getByRole("button", { name: "Quitar producto", exact: true })
    .click();
  await expect(
    page.getByRole("button", { name: "Sí, quitar producto" }),
  ).toBeVisible();
  await page.getByRole("button", { name: "Sí, quitar producto" }).dblclick();
  await expect(
    page.getByRole("heading", { name: "Productos y precios", exact: true }),
  ).toBeVisible();
  await page.getByLabel("Buscar producto").fill(name);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
  await expect(page.getByRole("heading", { name, exact: true })).toHaveCount(0);
  expect((await stock()).available).toBe("7.000000");
  const receipt = await page.request.get(
    `/api/v1/counter/operations/${sale.operationId}`,
  );
  expect(receipt.ok()).toBe(true);
  expect((await receipt.json()).total).toBe("6.00");
});
