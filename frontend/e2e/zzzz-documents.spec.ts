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
);
async function write(page: Page, url: string, data: unknown, method = "POST") {
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const r = await page.request.fetch(url, {
    method,
    data,
    headers: { "X-CSRF-TOKEN": csrf.token },
  });
  expect(r.ok(), await r.text()).toBe(true);
  return r.json();
}
test("dueño personaliza ticket, consulta historial y descarga reportes y menú actualizado", async ({
  page,
}, info) => {
  test.setTimeout(180000);
  await page.addInitScript(() => {
    window.print = () => {
      document.documentElement.dataset.menuPrinted = "yes";
    };
  });
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(demo.accounts.duena.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(demo.accounts.duena.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await page.getByRole("button", { name: /Central/ }).click();
  await expect(page.locator(".task-card h3")).toHaveCount(11);
  await expect(
    page.locator(".task-card").filter({ hasText: "Nueva venta" }),
  ).toHaveCount(0);
  await expect(
    page.getByRole("link", { name: "Caja", exact: true }),
  ).toBeVisible();
  const session = await (await page.request.get("/api/v1/auth/me")).json();
  const branch = session.activeBranch.id;
  const catalog = await (
    await page.request.get(`/api/v1/catalog/${branch}/products`)
  ).json();
  const category = catalog.items[0].categoryId;
  const stock = await (
    await page.request.get(`/api/v1/stock/${branch}`)
  ).json();
  const chicken = stock.items.find(
    (i: { name: string }) => i.name === "Pollo cocido",
  );
  if (chicken.canInitialize)
    await write(page, `/api/v1/stock/${branch}/opening`, {
      operationId: randomUUID(),
      ingredientId: chicken.id,
      quantity: "20",
      unitCost: "40",
      reason: "Existencias aisladas para comprobar documentos",
    });
  let first = { id: "", name: "" };
  const names = [
    "Cuarto clásico",
    "Combo pechuga",
    "Combo pierna",
    "Medio pollo familiar",
    "Pollo entero",
    "Porción especial",
    "Octavo económico",
    "Combo con arroz",
    "Combo con papas",
    "Plato de la casa",
  ];
  for (let n = 0; n < 10; n++) {
    const product = await write(page, `/api/v1/catalog/${branch}/products`, {
      product: {
        code: `DOC-${randomUUID().slice(0, 8)}`,
        name: names[n] + " · carta",
        description: "Pollo al spiedo con guarnición. Preparado al momento.",
        categoryId: category,
        active: true,
        revision: null,
      },
      price: "25.00",
      saleMode: "RECETA",
    });
    const draft = await write(
      page,
      `/api/v1/catalog/${branch}/products/${product.id}/recipes`,
      {},
    );
    const recipe = await write(
      page,
      `/api/v1/catalog/${branch}/products/${product.id}/recipes/${draft.id}`,
      {
        description: "Porción para recorrido aislado",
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
    await write(
      page,
      `/api/v1/catalog/${branch}/products/${product.id}/recipes/${recipe.id}/publish`,
      { revision: recipe.revision },
    );
    if (n === 0) first = product;
  }
  await page.goto("/negocio");
  const title = page.getByLabel("Título del ticket");
  await expect(title).toBeVisible();
  await title.fill("Tu pedido en Alvaro");
  await page
    .getByLabel("Mensaje de despedida")
    .fill("Gracias por visitarnos. ¡Buen provecho!");
  await page.getByLabel("Ancho habitual del papel").selectOption("58");
  await expect(
    page.getByRole("heading", { name: "Tu pedido en Alvaro", exact: true }),
  ).toBeVisible();
  await page.getByRole("button", { name: "Guardar diseño del ticket" }).click();
  await expect(
    page.getByRole("status").filter({ hasText: "Diseño guardado" }),
  ).toBeVisible();
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: info.outputPath("disenador-ticket.png"),
    fullPage: true,
  });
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
  const quote = await write(page, "/api/v1/counter/quote", {
    branchId: branch,
    modality: "SALON",
    lines: [{ productId: first.id, quantity: 1, lineId: randomUUID() }],
  });
  const sale = await write(page, "/api/v1/counter/checkout", {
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
  await page.goto(`/ticket/${sale.operationId}`);
  await expect(
    page.getByText("Tu pedido en Alvaro", { exact: true }),
  ).toBeVisible();
  await expect(page.locator(".ticket-sheet")).toHaveCSS("width", /219/);
  await page.goto("/vendido");
  await page.getByLabel("Buscar número de ticket").fill(sale.number);
  await expect(page.locator(".ticket-history li")).toHaveCount(1);
  await page.getByRole("button", { name: "Ver detalle", exact: true }).click();
  await expect(
    page
      .getByRole("region", { name: "Detalle del ticket" })
      .getByRole("cell")
      .filter({ hasText: first.name }),
  ).toBeVisible();
  const soldDownload = page.waitForEvent("download");
  await page
    .getByRole("button", { name: "Descargar PDF", exact: true })
    .click();
  await (await soldDownload).saveAs(info.outputPath("vendido.pdf"));
  await page.goto("/resumen");
  await expect(
    page.getByRole("heading", { name: "Lo que más se vendió" }),
  ).toBeVisible();
  const summaryDownload = page.waitForEvent("download");
  await page
    .getByRole("button", { name: "Descargar PDF", exact: true })
    .click();
  await (await summaryDownload).saveAs(info.outputPath("resumen.pdf"));
  const product = await (
    await page.request.get(`/api/v1/catalog/${branch}/products/${first.id}`)
  ).json();
  await write(
    page,
    `/api/v1/catalog/${branch}/products/${first.id}/price`,
    { price: "38.00", offered: true, revision: product.priceRevision },
    "PUT",
  );
  await page.goto("/menu");
  const menu = page.getByRole("article", { name: "Menú para clientes" });
  await expect(
    menu
      .locator(".menu-item")
      .filter({ hasText: first.name })
      .getByText("Bs 38,00", { exact: true }),
  ).toBeVisible();
  await expect(menu.locator("img")).toHaveCount(2);
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  const current = await (
    await page.request.get(`/api/v1/catalog/${branch}/products/${first.id}`)
  ).json();
  await write(
    page,
    `/api/v1/catalog/${branch}/products/${first.id}/price`,
    { price: "39.00", offered: true, revision: current.priceRevision },
    "PUT",
  );
  await page
    .getByRole("button", { name: "Imprimir menú", exact: true })
    .click();
  await expect(
    page
      .getByRole("article", { name: "Menú para clientes" })
      .locator(".menu-item")
      .filter({ hasText: first.name })
      .getByText("Bs 39,00", { exact: true }),
  ).toBeVisible();
  await expect(page.locator("html")).toHaveAttribute(
    "data-menu-printed",
    "yes",
  );
  await page.screenshot({
    path: info.outputPath("menu-escritorio.png"),
    fullPage: true,
  });
  const menuDownload = page.waitForEvent("download");
  await page
    .getByRole("button", { name: "Descargar menú PDF", exact: true })
    .click();
  await (await menuDownload).saveAs(info.outputPath("menu.pdf"));
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/menu");
  await expect(
    page.getByRole("article", { name: "Menú para clientes" }),
  ).toBeVisible();
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: info.outputPath("menu-movil.png"),
    fullPage: true,
  });
  for (const file of ["menu.pdf", "resumen.pdf", "vendido.pdf"])
    expect(readFileSync(info.outputPath(file)).subarray(0, 5).toString()).toBe(
      "%PDF-",
    );
});
