import { test, expect } from "@playwright/test";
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
) as {
  accounts: Record<string, { username: string; password: string }>;
};
test("cajero entra, conserva sesión al recargar y sale", async ({ page }) => {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(demo.accounts.caja.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(demo.accounts.caja.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "Listo para atender" }),
  ).toBeVisible();
  await expect(
    page.getByText("Los datos son ficticios", { exact: false }),
  ).toBeVisible();
  await expect(page.getByRole("heading", { name: "Inventario" })).toHaveCount(
    0,
  );
  await page.reload();
  await expect(
    page.getByRole("heading", { name: "Listo para atender" }),
  ).toBeVisible();
  await page.screenshot({
    path: "test-results/cajero-inicio.png",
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
    .getByRole("button", { name: "Cerrar sesión", exact: true })
    .click();
  await expect(page.getByLabel("Tu usuario")).toBeVisible();
  await expect(
    page.getByRole("heading", { name: "Vamos a empezar" }),
  ).toBeVisible();
  await page.screenshot({
    path: "test-results/acceso-escritorio.png",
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
test("propietaria elige y cambia sucursal sin cambiar identidad", async ({
  page,
}) => {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(demo.accounts.duena.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(demo.accounts.duena.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "¿En qué sucursal trabajarás?" }),
  ).toBeVisible();
  await page.getByRole("button", { name: /Central/ }).click();
  await expect(
    page.getByRole("heading", { name: "Tu negocio, a mano" }),
  ).toBeVisible();
  await page.getByRole("link", { name: "Cambiar sucursal" }).click();
  await page.getByRole("button", { name: /Segunda sucursal/ }).click();
  await expect(page.locator(".branch-label")).toHaveText("Segunda sucursal");
  await page.screenshot({
    path: "test-results/propietaria-inicio.png",
    fullPage: true,
  });
});
test("el dueño ve las tareas en el orden solicitado y no ofrece el rol retirado", async ({
  page,
}) => {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(demo.accounts.duena.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(demo.accounts.duena.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await page.getByRole("button", { name: /Central/ }).click();
  const headings = page.locator(".task-card h3");
  await expect(headings).toHaveCount(11);
  expect((await headings.allTextContents()).slice(0, 9)).toEqual([
    "Productos y precios",
    "Inventario",
    "Lo vendido",
    "Pagos y movimientos de caja",
    "Gastos del negocio",
    "Ventas y devoluciones",
    "Registrar pérdida",
    "Datos del negocio y ticket",
    "Usuarios y accesos",
  ]);
  await expect(
    page.getByRole("link", { name: /pedidos de cocina/i }),
  ).toHaveCount(0);
  await page.screenshot({
    path: "test-results/dueno-orden-escritorio.png",
    fullPage: true,
  });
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
    path: "test-results/dueno-orden-movil.png",
    fullPage: true,
  });
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.goto("/usuarios/nuevo");
  await expect(
    page.getByRole("heading", { name: "Crear usuario" }),
  ).toBeVisible();
  const options = await page.locator("select option").allTextContents();
  expect(options.join(" ")).not.toMatch(/cocina/i);
});

test("acceso estrecho, teclado y texto ampliado", async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 });
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").focus();
  await page.keyboard.type("persona.prueba");
  await page.keyboard.press("Tab");
  await expect(page.getByLabel("Tu contraseña", { exact: true })).toBeFocused();
  await page.getByRole("button", { name: "Mostrar contraseña" }).click();
  await expect(
    page.getByLabel("Tu contraseña", { exact: true }),
  ).toHaveAttribute("type", "text");
  const size = await page
    .getByRole("button", { name: "Entrar", exact: true })
    .boundingBox();
  expect(size?.height).toBeGreaterThanOrEqual(56);
  await page.screenshot({
    path: "test-results/acceso-movil.png",
    fullPage: true,
  });
  await page.addStyleTag({ content: ":root { font-size: 40px !important; }" });
  await expect(
    page.getByRole("button", { name: "Entrar", exact: true }),
  ).toBeVisible();
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: "test-results/acceso-texto-200.png",
    fullPage: true,
  });
});
