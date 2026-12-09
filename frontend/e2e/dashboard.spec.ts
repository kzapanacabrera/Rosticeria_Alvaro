import { selectRecord } from "./recordChoice";
import { test, expect, Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync, writeFileSync } from "node:fs";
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
async function login(page: Page, role = "duena") {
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
async function post(page: Page, path: string, data: unknown) {
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const result = await page.request.post(path, {
    data,
    headers: { [csrf.headerName]: csrf.token },
  });
  expect(result.ok(), `${path}: ${await result.text()}`).toBe(true);
  return result.json();
}
async function noOverflow(page: Page) {
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
}
async function accessible(page: Page) {
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
}

test.describe.serial("Resumen del dueño y gastos conectados", () => {
  test("panel vacío, gasto por banco, inventario, pago mixto, compra y gasto de caja conservan sus importes", async ({
    page,
  }) => {
    test.setTimeout(150000);
    await login(page);
    const initialSession = await (
      await page.request.get("/api/v1/auth/me")
    ).json();
    const isolatedBranch = initialSession.branches.find(
      (b: { name: string }) => b.name === "Segunda sucursal",
    );
    expect(isolatedBranch).toBeTruthy();
    await post(page, "/api/v1/auth/branch", { branchId: isolatedBranch.id });
    await page.goto("/inicio");
    await page.getByRole("link", { name: "Resumen", exact: true }).click();
    await expect(
      page.getByText(/No hay ventas registradas en estas fechas/),
    ).toBeVisible();
    await accessible(page);
    const me = await (await page.request.get("/api/v1/auth/me")).json(),
      branch = me.activeBranch.id as string;
    await page
      .getByRole("link", { name: "Gastos del negocio", exact: true })
      .click();
    await page
      .getByRole("button", { name: "Registrar gasto", exact: true })
      .click();
    await selectRecord(page.getByLabel("Tipo de gasto"), {
      label: "Servicios",
    });
    await page
      .getByLabel("¿En qué se gastó?")
      .fill("Luz de prueba del negocio");
    await page.getByLabel("Importe del gasto (Bs)").fill("5,25");
    await page.getByRole("button", { name: "Revisar gasto" }).click();
    await accessible(page);
    await page.getByRole("button", { name: "Confirmar gasto" }).dblclick();
    await expect(
      page.getByRole("heading", { name: "Gasto registrado", exact: true }),
    ).toBeVisible();
    const stock = await (
      await page.request.get(`/api/v1/stock/${branch}`)
    ).json();
    for (const [name, quantity, unitCost] of [
      ["Pollo cocido", "8", "40"],
      ["Papas", "10", "4"],
      ["Caja para llevar", "20", "1"],
    ]) {
      const ingredient = stock.items.find(
        (i: { name: string }) => i.name === name,
      );
      expect(ingredient).toBeTruthy();
      await post(page, `/api/v1/stock/${branch}/opening`, {
        operationId: randomUUID(),
        ingredientId: ingredient.id,
        quantity,
        unitCost,
        reason: "Conteo aislado de prueba",
      });
    }
    const turn = await post(page, `/api/v1/counter/${branch}/open`, {
      operationId: randomUUID(),
      opening: "100.00",
    });
    const context = await (
      await page.request.get(`/api/v1/counter/${branch}`)
    ).json();
    const menu = await (
      await page.request.get(`/api/v1/counter/${branch}/menu`)
    ).json();
    const product = menu.items.find(
      (p: { name: string }) => p.name === "1/4 pollo",
    );
    const lineId = randomUUID();
    const quote = await post(page, "/api/v1/counter/quote", {
      branchId: branch,
      modality: "PARA_LLEVAR",
      lines: [{ productId: product.id, quantity: 2, lineId, optionIds: [] }],
    });
    expect(quote.total).toBe("50.00");
    const cash = context.paymentMethods.find(
        (m: { group: string }) => m.group === "EFECTIVO",
      ),
      qr = context.paymentMethods.find(
        (m: { group: string }) => m.group === "QR",
      );
    await post(page, "/api/v1/counter/checkout", {
      operationId: randomUUID(),
      branchId: branch,
      turnId: turn.id,
      modality: "PARA_LLEVAR",
      lines: [
        {
          productId: product.id,
          quantity: 2,
          unitPrice: quote.lines[0].unitPrice,
          recipeId: quote.lines[0].recipeId,
          lineId,
          optionIds: [],
        },
      ],
      payments: [
        {
          methodId: cash.id,
          amount: "25.00",
          received: "50.00",
          reference: null,
        },
        {
          methodId: qr.id,
          amount: "25.00",
          received: "25.00",
          reference: `TEST-${randomUUID()}`,
        },
      ],
    });

    const potato = stock.items.find(
      (i: { name: string }) => i.name === "Papas",
    );
    const packs = await (
      await page.request.get(
        `/api/v1/ingredients/${branch}/${potato.id}/presentations`,
      )
    ).json();
    const pack = packs.items.find(
      (p: { factor: string }) => Number(p.factor) === 1,
    );
    await post(page, `/api/v1/purchasing/${branch}`, {
      operationId: randomUUID(),
      document: null,
      date: businessToday(),
      notes: null,
      lines: [
        {
          ingredientId: potato.id,
          presentationId: pack.id,
          quantity: "1",
          factor: pack.factor,
          unitPrice: "6.00",
        },
      ],
    });
    await page
      .getByRole("button", { name: "Registrar otro gasto", exact: true })
      .click();
    await page.getByLabel("¿En qué se gastó?").fill("Gasto de caja de prueba");
    await page.getByLabel("Importe del gasto (Bs)").fill("3,25");
    await page.getByLabel("¿Cómo se pagó?").selectOption("CAJA");
    await page.getByRole("button", { name: "Revisar gasto" }).click();
    await page.getByRole("button", { name: "Confirmar gasto" }).click();
    await expect(
      page.getByRole("heading", { name: "Gasto registrado", exact: true }),
    ).toBeVisible();
    await page.goto("/resumen");
    await expect(page.locator(".dashboard-result")).toContainText("Bs 18,06");
    const dates = `from=${businessToday()}&to=${businessToday()}`;
    for (const [path, file] of [
      [
        `/api/v1/reports/dashboard/${branch}?${dates}`,
        "dashboard-response.json",
      ],
      [`/api/v1/expenses/${branch}?${dates}`, "expenses-response.json"],
      [`/api/v1/expenses/${branch}/metadata`, "expenses-metadata.json"],
    ]) {
      const response = await page.request.get(path);
      expect(response.ok()).toBe(true);
      writeFileSync(
        resolve("test-results", file),
        JSON.stringify(await response.json()),
      );
    }
    await expect(page.locator(".dashboard-metrics")).toContainText("Bs 50,00");
    await expect(page.locator(".dashboard-metrics")).toContainText("Bs 6,00");
    await expect(page.locator(".dashboard-metrics")).toContainText("Bs 8,50");
    await expect(
      page.getByText("No hay cierres registrados en estas fechas."),
    ).toBeVisible();
    await accessible(page);
    await noOverflow(page);
    await page.screenshot({
      path: "test-results/dashboard-desktop.png",
      fullPage: true,
    });
    await page
      .getByRole("button", { name: "Esta semana", exact: true })
      .click();
    await expect(page.locator(".dashboard-result")).toContainText("Bs 18,06");
    await page.getByRole("button", { name: "Este mes", exact: true }).click();
    await expect(page.locator(".dashboard-result")).toContainText("Bs 18,06");
    await page.getByRole("button", { name: "Hoy", exact: true }).click();
    await expect(page.locator(".dashboard-result")).toContainText("Bs 18,06");
    await page.setViewportSize({ width: 390, height: 844 });
    await noOverflow(page);
    await accessible(page);
    await page.screenshot({
      path: "test-results/dashboard-mobile.png",
      fullPage: true,
    });
    await page.evaluate(() => {
      document.documentElement.style.fontSize = "40px";
    });
    await noOverflow(page);
    await page.screenshot({
      path: "test-results/dashboard-texto-grande.png",
      fullPage: true,
    });
  });
  test("un cajero no recibe costos del panel ni acceso a gastos", async ({
    page,
  }) => {
    await login(page, "caja");
    await page.goto("/resumen");
    await expect(page.getByRole("alert")).toContainText("no tiene permiso");
    const me = await (await page.request.get("/api/v1/auth/me")).json(),
      branch = me.activeBranch.id;
    const response = await page.request.get(
      `/api/v1/reports/dashboard/${branch}?from=${businessToday()}&to=${businessToday()}`,
    );
    expect(response.status()).toBe(403);
    expect(await response.text()).not.toContain("supplyCost");
    expect(
      (await page.request.get(`/api/v1/expenses/${branch}/metadata`)).status(),
    ).toBe(403);
  });
});

test("gastos en celular recupera una respuesta perdida sin duplicar el registro", async ({
  page,
}) => {
  await login(page);
  const me = await (await page.request.get("/api/v1/auth/me")).json();
  const branch = me.activeBranch.id as string;
  const path = `/api/v1/expenses/${branch}`,
    dates = `from=${businessToday()}&to=${businessToday()}`;
  const before = await (await page.request.get(`${path}?${dates}`)).json();
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/gastos");
  await page
    .getByRole("button", { name: "Registrar gasto", exact: true })
    .click();
  await selectRecord(page.getByLabel("Tipo de gasto"), { label: "Servicios" });
  await page
    .getByLabel("¿En qué se gastó?")
    .fill("Servicio de prueba con recuperación");
  await page.getByLabel("Importe del gasto (Bs)").fill("5,01");
  await noOverflow(page);
  await accessible(page);
  await page.screenshot({
    path: "test-results/gastos-mobile.png",
    fullPage: true,
  });
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "40px";
  });
  await noOverflow(page);
  await page.evaluate(() => {
    document.documentElement.style.fontSize = "20px";
  });
  await page.getByRole("button", { name: "Revisar gasto" }).click();
  await noOverflow(page);
  await accessible(page);
  let requests = 0;
  await page.route(`**/api/v1/expenses/${branch}`, async (route) => {
    if (route.request().method() !== "POST") {
      await route.continue();
      return;
    }
    requests++;
    const saved = await route.fetch();
    expect(saved.ok()).toBe(true);
    await route.abort("failed");
  });
  await page.getByRole("button", { name: "Confirmar gasto" }).click();
  await expect(
    page.getByRole("button", { name: "Reintentar el mismo gasto" }),
  ).toBeDisabled();
  await page.reload();
  await expect(page.getByLabel("Tipo de gasto")).toBeDisabled();
  await page.getByRole("button", { name: "Comprobar gasto" }).click();
  await expect(
    page.getByRole("heading", { name: "Gasto registrado", exact: true }),
  ).toBeVisible();
  expect(requests).toBe(1);
  const after = await (await page.request.get(`${path}?${dates}`)).json();
  expect(BigInt(after.total) - BigInt(before.total)).toBe(1n);
});
