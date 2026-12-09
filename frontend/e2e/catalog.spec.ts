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
async function login(page: Page, role: string) {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(demo.accounts[role].username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(demo.accounts[role].password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  if (role === "duena")
    await page.getByRole("button", { name: /Central/ }).click();
  await page.getByRole("link", { name: "Abrir productos" }).click();
  await expect(
    page.getByRole("heading", { name: "Productos y precios", exact: true }),
  ).toBeVisible();
  await expect(
    page.getByRole("heading", { name: "1 pollo", exact: true }),
  ).toBeVisible();
}
async function samplePhoto(page: Page) {
  const data = await page.evaluate(() => {
    const canvas = document.createElement("canvas");
    canvas.width = 600;
    canvas.height = 600;
    const g = canvas.getContext("2d")!;
    g.fillStyle = "#edc49b";
    g.fillRect(0, 0, 600, 600);
    g.fillStyle = "#642b17";
    g.font = "bold 38px sans-serif";
    g.textAlign = "center";
    g.fillText("FOTO DE PRUEBA", 300, 300);
    return canvas.toDataURL("image/png").split(",")[1];
  });
  return {
    name: "foto-prueba.png",
    mimeType: "image/png",
    buffer: Buffer.from(data, "base64"),
  };
}
test("dueña crea producto, sube foto, publica versiones y caja consulta sin costos", async ({
  page,
}) => {
  test.setTimeout(90000);
  await login(page, "duena");
  await page.screenshot({
    path: "test-results/catalogo-escritorio.png",
    fullPage: true,
  });
  await page.getByRole("link", { name: "Nuevo producto", exact: true }).click();
  await page.getByRole("button", { name: "1/8 pollo", exact: true }).click();
  const name = `1/8 pollo prueba ${Date.now()}`;
  await page.getByLabel("Nombre del producto").fill(name);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: "Pollos",
  });
  await page.getByLabel("Precio en Central (Bs)").fill("16,75");
  await page
    .getByRole("button", { name: "Guardar producto", exact: true })
    .click();
  await expect(page.getByRole("heading", { name, exact: true })).toBeVisible();
  await page
    .getByRole("link", { name: "Foto del producto", exact: true })
    .click();
  await page.getByLabel("Elegir foto").setInputFiles(await samplePhoto(page));
  await page.getByRole("button", { name: "Guardar foto", exact: true }).click();
  await expect(page.getByRole("status")).toHaveText("Foto guardada.");
  await page
    .getByRole("link", { name: "Volver al producto", exact: false })
    .click();
  await page
    .getByRole("link", { name: "Preparar receta", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Preparar receta", exact: true })
    .click();
  await selectRecord(page.getByLabel("Buscar ingrediente", { exact: true }), {
    label: "Pollo cocido (u)",
  });
  await page
    .getByRole("button", { name: "1/8 de Pollo cocido", exact: true })
    .click();
  await selectRecord(page.getByLabel("Buscar ingrediente", { exact: true }), {
    label: "Caja para llevar (u)",
  });
  await page
    .getByLabel("Cuándo se usa Caja para llevar")
    .selectOption("PARA_LLEVAR");
  await page
    .getByRole("button", { name: "Guardar y publicar", exact: true })
    .click();
  await expect(page.getByRole("status")).toHaveText(/Receta publicada/);
  await page
    .getByRole("button", { name: "Crear nueva versión", exact: true })
    .click();
  await page
    .getByRole("button", { name: "1/4 de Pollo cocido", exact: true })
    .click();
  await page
    .getByRole("button", { name: "Guardar y publicar", exact: true })
    .click();
  await expect(page.getByRole("status")).toHaveText(/Receta publicada/);
  await expect(
    page.locator("summary", { hasText: "Versión 1 · Retirada" }),
  ).toBeVisible();
  await expect(
    page.locator("summary", { hasText: "Versión 2 · En uso" }),
  ).toBeVisible();
  await page.screenshot({
    path: "test-results/recetas-escritorio.png",
    fullPage: true,
  });
  await page
    .getByRole("link", { name: "Volver al producto", exact: false })
    .click();
  await page.getByRole("link", { name: "Cambiar precio", exact: true }).click();
  await page.getByLabel("Precio de venta (Bs)").fill("17,50");
  await page
    .getByRole("button", { name: "Guardar precio", exact: true })
    .click();
  await expect(page.getByText("Bs 17,50", { exact: true })).toBeVisible();
  await page
    .getByRole("button", { name: "Cerrar sesión", exact: true })
    .click();
  await expect(page.getByLabel("Tu usuario")).toBeVisible();
  await login(page, "caja");
  await page.getByLabel("Buscar producto", { exact: true }).fill(name);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
  await expect(page.getByRole("heading", { name, exact: true })).toBeVisible();
  await expect(page.getByText("Bs 17,50", { exact: true })).toBeVisible();
  await expect(
    page.getByRole("link", { name: "Nuevo producto", exact: true }),
  ).toHaveCount(0);
  await expect(
    page.getByRole("link", { name: "Ingredientes y envases", exact: true }),
  ).toHaveCount(0);
  await expect(page.getByAltText(name)).toBeVisible();
  await page.screenshot({
    path: "test-results/catalogo-caja-con-foto.png",
    fullPage: true,
  });
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
});
test("ingredientes con foto y formularios accesibles en móvil", async ({
  page,
}) => {
  test.setTimeout(60000);
  await page.setViewportSize({ width: 390, height: 844 });
  await login(page, "duena");
  await page
    .getByRole("link", { name: "Ingredientes y envases", exact: true })
    .click();
  await page
    .getByRole("link", { name: "Foto de Pollo cocido", exact: true })
    .click();
  await page.getByLabel("Elegir foto").setInputFiles(await samplePhoto(page));
  await page.getByRole("button", { name: "Guardar foto", exact: true }).click();
  await expect(page.getByRole("status")).toHaveText("Foto guardada.");
  await page
    .getByRole("link", { name: "Volver a ingredientes", exact: false })
    .click();
  await page
    .getByRole("link", { name: "Nuevo ingrediente", exact: true })
    .click();
  const ingredientName = `Envase de prueba ${Date.now()}`;
  await page
    .getByLabel("Nombre del ingrediente", { exact: true })
    .fill(ingredientName);
  await selectRecord(page.getByLabel("Categoría", { exact: true }), {
    label: "Alimentos y envases",
  });
  await selectRecord(
    page.getByLabel("Unidad para contar o medir", { exact: true }),
    { label: "Unidad (u)" },
  );
  await page
    .getByLabel("Tipo de ingrediente", { exact: true })
    .selectOption("ENVASE");
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: "test-results/ingrediente-movil.png",
    fullPage: true,
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page
    .getByRole("button", { name: "Guardar ingrediente", exact: true })
    .click();
  await expect(
    page.getByRole("heading", { name: ingredientName, exact: true }),
  ).toBeVisible();
  await page
    .getByRole("link", { name: "Productos y precios", exact: true })
    .click();
  await page.addStyleTag({ content: ":root{font-size:40px!important}" });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: "test-results/catalogo-texto-200.png",
    fullPage: true,
  });
});
