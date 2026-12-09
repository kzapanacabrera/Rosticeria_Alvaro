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
async function enter(
  page: Page,
  username: string,
  password: string,
  owner = false,
) {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(username);
  await page.getByLabel("Tu contraseña", { exact: true }).fill(password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  if (owner) await page.getByRole("button", { name: /Central/ }).click();
  await expect(
    page.getByRole("heading", {
      name: owner ? "Tu negocio, a mano" : "Listo para atender",
      exact: true,
    }),
  ).toBeVisible();
}
async function manage(page: Page) {
  await page
    .getByRole("link", { name: "Administrar usuarios", exact: true })
    .click();
  await expect(
    page.getByRole("heading", { name: "Usuarios y accesos", exact: true }),
  ).toBeVisible();
}
async function find(page: Page, query: string) {
  await page.getByLabel("Buscar persona o usuario").fill(query);
  await page.getByRole("button", { name: "Buscar", exact: true }).click();
}
test("dueña crea usuario, cambia contraseña y desactiva su acceso", async ({
  page,
}) => {
  test.setTimeout(120000);
  const owner = demo.accounts.duena;
  const name = `Persona de prueba ${Date.now()}`,
    username = `personal-${Date.now()}`,
    first = randomUUID(),
    next = randomUUID();
  await enter(page, owner.username, owner.password, true);
  await manage(page);
  await page.getByRole("link", { name: "Crear usuario", exact: true }).click();
  await page.getByLabel("Nombre completo").fill(name);
  await page.getByLabel("Usuario para entrar").fill(username);
  await page
    .getByLabel("Trabajo en Central", { exact: true })
    .selectOption({ label: "Cajero" });
  await page.getByLabel("Contraseña inicial").fill(first);
  await page.getByLabel("Repetir contraseña").fill(first);
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: "test-results/crear-usuario-escritorio.png",
    fullPage: true,
  });
  await page
    .getByRole("button", { name: "Crear usuario", exact: true })
    .click();
  await expect(
    page.getByRole("status").filter({ hasText: /Usuario creado/ }),
  ).toBeVisible();
  await find(page, username);
  await expect(page.getByRole("heading", { name, exact: true })).toBeVisible();
  await page
    .getByRole("button", { name: "Cerrar sesión", exact: true })
    .click();
  await expect(page.getByLabel("Tu usuario")).toBeVisible();
  await enter(page, username, first);
  await expect(
    page.getByRole("link", { name: "Administrar usuarios", exact: true }),
  ).toHaveCount(0);
  await page.goto("/usuarios");
  await expect(page.getByRole("alert")).toContainText("requiere autorización");
  await expect(
    page.getByRole("link", { name: "Crear usuario", exact: true }),
  ).toHaveCount(0);
  await page
    .getByRole("button", { name: "Cerrar sesión", exact: true })
    .click();
  await expect(page.getByLabel("Tu usuario")).toBeVisible();
  await enter(page, owner.username, owner.password, true);
  await manage(page);
  await find(page, username);
  await page
    .getByRole("link", { name: `Cambiar contraseña de ${name}`, exact: true })
    .click();
  await expect(page.getByLabel("Tu contraseña actual")).toHaveCount(0);
  await page.getByLabel("Nueva contraseña", { exact: true }).fill(next);
  await page.getByLabel("Repetir contraseña").fill(next);
  await page
    .getByRole("button", { name: "Guardar nueva contraseña", exact: true })
    .click();
  await expect(
    page.getByRole("status").filter({ hasText: /Contraseña cambiada/ }),
  ).toBeVisible();
  await page
    .getByRole("button", { name: "Cerrar sesión", exact: true })
    .click();
  await expect(page.getByLabel("Tu usuario")).toBeVisible();
  await page.getByLabel("Tu usuario").fill(username);
  await page.getByLabel("Tu contraseña", { exact: true }).fill(first);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(page.getByRole("alert")).toContainText(
    "Revisa tu usuario y contraseña",
  );
  await page.getByLabel("Tu contraseña", { exact: true }).fill(next);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await expect(
    page.getByRole("heading", { name: "Listo para atender", exact: true }),
  ).toBeVisible();
  await page
    .getByRole("button", { name: "Cerrar sesión", exact: true })
    .click();
  await expect(page.getByLabel("Tu usuario")).toBeVisible();
  await enter(page, owner.username, owner.password, true);
  await manage(page);
  await find(page, username);
  await page
    .getByRole("link", { name: `Editar acceso de ${name}`, exact: true })
    .click();
  await page.getByLabel("Permitir que esta persona entre al sistema").uncheck();
  await page
    .getByRole("button", { name: "Guardar acceso", exact: true })
    .click();
  await expect(
    page.getByRole("status").filter({ hasText: /Acceso actualizado/ }),
  ).toBeVisible();
  await find(page, username);
  await page.getByLabel("Mostrar usuarios inactivos").check();
  await expect(
    page
      .locator(".users-card")
      .filter({ hasText: username })
      .getByText("Acceso desactivado", { exact: true }),
  ).toBeVisible();
  await page.screenshot({
    path: "test-results/usuarios-escritorio.png",
    fullPage: true,
  });
});
test("administración móvil protege la última cuenta y admite texto ampliado", async ({
  page,
}) => {
  test.setTimeout(60000);
  await page.setViewportSize({ width: 390, height: 844 });
  const owner = demo.accounts.duena;
  await enter(page, owner.username, owner.password, true);
  await manage(page);
  await find(page, owner.username);
  await page.getByRole("link", { name: /Editar acceso de Betty/ }).click();
  await page.getByLabel("Permitir que esta persona entre al sistema").uncheck();
  await page
    .getByRole("button", { name: "Guardar acceso", exact: true })
    .click();
  await expect(page.getByRole("alert")).toContainText(
    "conservar al menos un administrador",
  );
  await expect(
    page.getByRole("heading", { name: "Editar acceso", exact: true }),
  ).toBeVisible();
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: "test-results/usuarios-movil.png",
    fullPage: true,
  });
  await page.addStyleTag({ content: ":root{font-size:40px!important}" });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= window.innerWidth,
    ),
  ).toBe(true);
  await page.screenshot({
    path: "test-results/usuarios-texto-200.png",
    fullPage: true,
  });
});
