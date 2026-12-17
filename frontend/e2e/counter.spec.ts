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
async function central(page: Page) {
  await page.goto("/");
  await expect(
    page.getByRole("heading", { name: "Nuevo pedido", exact: true }),
  ).toBeVisible();
  await page.getByRole("button", { name: "Central", exact: true }).click();
}
async function initial(
  page: Page,
  name: string,
  quantity: string,
  cost: string,
) {
  await page.goto("/existencias");
  const card = page
    .locator(".stock-card")
    .filter({ has: page.getByRole("heading", { name, exact: true }) });
  // Comprueba compatibilidad de la carga inicial especializada; ya no es un acceso de las tarjetas.
  const movements = await card
    .getByRole("link", { name: "Entradas y salidas", exact: true })
    .getAttribute("href");
  const ingredientId = movements!.split("/")[2];
  await page.goto(`/inventario/${ingredientId}/inicio`);
  await page.getByLabel(/Cantidad inicial/).fill(quantity);
  await page.getByLabel(/^Costo por/).fill(cost);
  await page
    .getByRole("button", { name: "Guardar existencias iniciales" })
    .click();
  await expect(
    page.getByRole("heading", { name: "Existencias iniciales guardadas" }),
  ).toBeVisible();
}
async function disablePrinter(page: Page) {
  await page.addInitScript(() => {
    window.print = () => {
      document.documentElement.dataset.printCalls = String(
        Number(document.documentElement.dataset.printCalls || "0") + 1,
      );
    };
  });
}

test.describe.serial("Mostrador conectado a PostgreSQL desechable", () => {
  test("admin prepara fotos y existencias; mostrador cobra sin usuario y cajero cierra identificado", async ({
    page,
  }) => {
    test.setTimeout(120000);
    await disablePrinter(page);
    await login(page, "duena");
    await initial(page, "Pollo crudo", "4", "40");
    await initial(page, "Papas", "10", "4");
    await initial(page, "Caja para llevar", "20", "1");
    await page.goto("/productos");
    await page
      .getByRole("link", { name: "Subir foto de 1/4 pollo", exact: true })
      .click();
    const image = await page.evaluate(() => {
      const canvas = document.createElement("canvas");
      canvas.width = 600;
      canvas.height = 400;
      const ctx = canvas.getContext("2d")!;
      ctx.fillStyle = "#ddac63";
      ctx.fillRect(0, 0, 600, 400);
      ctx.fillStyle = "#5a2d16";
      ctx.font = "bold 48px sans-serif";
      ctx.fillText("POLLO · PRUEBA", 70, 220);
      return canvas.toDataURL("image/png").split(",")[1];
    });
    await page.getByLabel("Elegir foto").setInputFiles({
      name: "pollo-prueba.png",
      mimeType: "image/png",
      buffer: Buffer.from(image, "base64"),
    });
    await page
      .getByRole("button", { name: "Guardar foto", exact: true })
      .click();
    await expect(
      page.getByRole("status").filter({ hasText: "Foto guardada." }),
    ).toBeVisible();
    await initial(page, "Pollo cocido", "8", "40");
    expect(
      (
        await page.request.get(
          `/api/v1/production/${(await (await page.request.get("/api/v1/auth/me")).json()).activeBranch.id}`,
        )
      ).status(),
    ).toBe(403);
    await page
      .getByRole("button", { name: "Cerrar sesión", exact: true })
      .click();
    await expect(page.getByLabel("Tu usuario")).toBeVisible();
    await central(page);
    await expect(page.getByLabel("Tu usuario")).toHaveCount(0);
    await page.getByLabel("Efectivo que hay ahora en la caja (Bs)").fill("100");
    await page.getByRole("button", { name: "Abrir caja", exact: true }).click();
    await expect(
      page.getByText("Caja abierta · Atención sin usuario", { exact: true }),
    ).toBeVisible();
    const product = page.getByRole("button", { name: /^Agregar 1\/4 pollo,/ });
    await expect(product.locator("img")).toBeVisible();
    await product.click();
    await product.click();
    await expect(page.getByLabel("Cantidad de 1/4 pollo")).toHaveText("2");
    await page.screenshot({
      path: "test-results/mostrador-escritorio.png",
      fullPage: true,
    });
    expect(
      (
        await new AxeBuilder({ page })
          .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
          .analyze()
      ).violations,
    ).toEqual([]);
    await page
      .getByRole("button", { name: "Finalizar pedido e imprimir" })
      .click();
    await page.getByLabel("Dinero recibido (Bs)").fill("100");
    await expect(page.locator(".counter-change")).toHaveText(/50,00/);
    await page.screenshot({
      path: "test-results/cobrar-pedido.png",
      fullPage: true,
    });
    await page
      .getByRole("button", { name: "Cobrar e imprimir ticket" })
      .click();
    await expect(
      page.getByRole("heading", { name: "Venta registrada", exact: true }),
    ).toBeVisible();
    await expect
      .poll(() =>
        page.evaluate(() => document.documentElement.dataset.printCalls),
      )
      .toBe("1");
    await expect(page.locator(".ticket-total")).toContainText("50,00");
    await page
      .getByRole("button", { name: "Imprimir ticket", exact: true })
      .click();
    await expect(
      page.getByText("COPIA · REIMPRESIÓN", { exact: true }),
    ).toBeVisible();
    await page.emulateMedia({ media: "print" });
    await expect(page.locator(".ticket-toolbar")).toBeHidden();
    for (const selector of [".ticket-sheet", ".order-slip"]) {
      await expect(page.locator(selector)).toHaveAttribute(
        "style",
        /width: 80mm/,
      );
    }
    await page.screenshot({
      path: "test-results/ticket-termico-80.png",
      fullPage: true,
    });
    await page.emulateMedia({ media: "screen" });
    await login(page, "duena");
    await page
      .getByRole("link")
      .filter({
        has: page.getByRole("heading", { name: "Lo vendido", exact: true }),
      })
      .click();
    await expect(page.locator(".counter-report-totals")).toContainText("50,00");
    await expect(page.getByText("2 vendidos", { exact: true })).toBeVisible();
    await page.goto("/existencias");
    await expect(
      page
        .locator(".stock-card")
        .filter({
          has: page.getByRole("heading", { name: "Pollo cocido", exact: true }),
        })
        .locator(".stock-amount"),
    ).toContainText("7,5");
    await page
      .getByRole("button", { name: "Cerrar sesión", exact: true })
      .click();
    await expect(page.getByLabel("Tu usuario")).toBeVisible();
    await central(page);
    await page.getByRole("link", { name: "Cerrar caja", exact: true }).click();
    await page.getByLabel("Tu usuario").fill(demo.accounts.caja.username);
    await page
      .getByLabel("Tu contraseña", { exact: true })
      .fill(demo.accounts.caja.password);
    await page.getByRole("button", { name: "Entrar", exact: true }).click();
    await expect(
      page.getByRole("heading", { name: "Cerrar caja", exact: true }),
    ).toBeVisible();
    await page.getByLabel("Efectivo contado (Bs)").fill("150,00");
    await page.getByLabel("Total QR confirmado (Bs)").fill("0");
    await page.getByLabel("Total tarjeta confirmado (Bs)").fill("0");
    await page.getByLabel("Otros medios confirmados (Bs)").fill("0");
    await page.screenshot({
      path: "test-results/cierre-identificado.png",
      fullPage: true,
    });
    await page
      .getByRole("button", { name: "Confirmar cierre de caja" })
      .click();
    await expect(
      page.getByRole("heading", { name: "Caja cerrada", exact: true }),
    ).toBeVisible();
    await page
      .getByRole("link", { name: "Salir de mi usuario y volver al mostrador" })
      .click();
    await expect(
      page.getByRole("heading", { name: "Abrir caja para empezar" }),
    ).toBeVisible();
    expect((await page.request.get("/api/v1/auth/me")).status()).toBe(401);
  });

  test("móvil y texto ampliado; una caída conserva la operación al recargar y permite reintentar sin duplicarla", async ({
    page,
  }) => {
    test.setTimeout(90000);
    await disablePrinter(page);
    await page.setViewportSize({ width: 390, height: 844 });
    await central(page);
    await page.getByLabel("Efectivo que hay ahora en la caja (Bs)").fill("0");
    await page.getByRole("button", { name: "Abrir caja", exact: true }).click();
    await expect(
      page.getByText("Caja abierta · Atención sin usuario", { exact: true }),
    ).toBeVisible();
    await page.screenshot({
      path: "test-results/mostrador-movil.png",
      fullPage: true,
    });
    expect(
      (
        await new AxeBuilder({ page })
          .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
          .analyze()
      ).violations,
    ).toEqual([]);
    await page.addStyleTag({ content: ":root { font-size:40px!important }" });
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= window.innerWidth,
      ),
    ).toBe(true);
    await page.screenshot({
      path: "test-results/mostrador-texto-200.png",
      fullPage: true,
    });
    await page.addStyleTag({ content: ":root { font-size:20px!important }" });
    await page.getByRole("button", { name: /^Agregar 1\/4 pollo,/ }).click();
    await page
      .getByRole("button", { name: "Finalizar pedido e imprimir" })
      .click();
    let blocked = false;
    await page.route("**/api/v1/counter/checkout", async (route) => {
      if (!blocked) {
        blocked = true;
        await route.abort("failed");
      } else await route.continue();
    });
    await page
      .getByRole("button", { name: "Cobrar e imprimir ticket" })
      .click();
    await expect(
      page.getByRole("heading", {
        name: "Comprobar venta pendiente",
        exact: true,
      }),
    ).toBeVisible();
    const original = await page.evaluate(() =>
      sessionStorage.getItem("spiedo:mostrador:pendiente"),
    );
    expect(original).toBeTruthy();
    await page.reload();
    await expect(
      page.getByRole("heading", {
        name: "Comprobar venta pendiente",
        exact: true,
      }),
    ).toBeVisible();
    await page.getByRole("button", { name: "Reintentar misma venta" }).click();
    await expect(
      page.getByRole("heading", { name: "Venta registrada", exact: true }),
    ).toBeVisible();
    const request = JSON.parse(original!) as { operationId: string };
    const receipt = (await (
      await page.request.get(
        `/api/v1/counter/operations/${request.operationId}`,
      )
    ).json()) as { operationId: string; total: string };
    expect(receipt.operationId).toBe(request.operationId);
    expect(receipt.total).toBe("25.00");
    expect(
      await page.evaluate(() =>
        sessionStorage.getItem("spiedo:mostrador:pendiente"),
      ),
    ).toBeNull();
  });
  test("si otra computadora cierra la caja, el cobro se rechaza y conserva el pedido", async ({
    page,
    browser,
  }) => {
    test.setTimeout(60000);
    await disablePrinter(page);
    await central(page);
    await page.getByRole("button", { name: /^Agregar 1\/4 pollo,/ }).click();
    await page
      .getByRole("button", { name: "Finalizar pedido e imprimir" })
      .click();
    const branchId = new URL(page.url()).searchParams.get("sucursal")!;
    const peer = await browser.newPage();
    try {
      await login(peer, "caja");
      await peer.goto(`/cerrar-caja?sucursal=${branchId}`);
      await peer.getByLabel("Efectivo contado (Bs)").fill("25,00");
      await peer.getByLabel("Total QR confirmado (Bs)").fill("0");
      await peer.getByLabel("Total tarjeta confirmado (Bs)").fill("0");
      await peer.getByLabel("Otros medios confirmados (Bs)").fill("0");
      await peer
        .getByRole("button", { name: "Confirmar cierre de caja" })
        .click();
      await expect(
        peer.getByRole("heading", { name: "Caja cerrada", exact: true }),
      ).toBeVisible();
      await page
        .getByRole("button", { name: "Cobrar e imprimir ticket" })
        .click();
      await expect(
        page.getByRole("heading", { name: "Abrir caja para empezar" }),
      ).toBeVisible();
      await expect(page.getByLabel("Cantidad de 1/4 pollo")).toHaveText("1");
      expect(
        await page.evaluate(() =>
          sessionStorage.getItem("spiedo:mostrador:pendiente"),
        ),
      ).toBeNull();
    } finally {
      await peer.close();
    }
  });
});
