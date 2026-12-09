import { test, expect } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { randomUUID } from "node:crypto";

test.use({ hasTouch: true });

const access = JSON.parse(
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
test("selector único carga todas las páginas, filtra sin tildes, limpia y funciona en celular", async ({
  page,
}) => {
  await page.goto("/entrar");
  await page.getByLabel("Tu usuario").fill(access.accounts.duena.username);
  await page
    .getByLabel("Tu contraseña", { exact: true })
    .fill(access.accounts.duena.password);
  await page.getByRole("button", { name: "Entrar", exact: true }).click();
  await page.getByRole("button", { name: /Central/ }).click();
  const me = await (await page.request.get("/api/v1/auth/me")).json();
  const branch = me.activeBranch.id;
  const csrf = await (await page.request.get("/api/v1/auth/csrf")).json();
  const prefix = `Selector ${randomUUID().slice(0, 8)}`;
  test.setTimeout(90000);
  const last = `${prefix} 100 Álimento`;
  const options = await (
    await page.request.get(`/api/v1/ingredients/${branch}/options`)
  ).json();
  // Ingredientes sin existencias, únicamente en la base desechable.
  for (let start = 0; start < 101; start += 5) {
    const results = await Promise.all(
      Array.from({ length: Math.min(5, 101 - start) }, (_, offset) => {
        const index = start + offset;
        return page.request.post(`/api/v1/ingredients/${branch}`, {
          data: {
            name:
              index === 100
                ? last
                : `${prefix} ${String(index).padStart(3, "0")}`,
            categoryId: options.categories[0].id,
            unitId: options.units.find(
              (u: { symbol: string }) => u.symbol === "u",
            ).id,
            nature: "CRUDO",
            active: true,
            revision: null,
          },
          headers: { [csrf.headerName]: csrf.token },
        });
      }),
    );
    for (const response of results) expect(response.ok()).toBe(true);
  }
  await page.goto("/compras/nueva");
  const choice = page.getByRole("combobox", {
    name: "Existencia o ingrediente",
  });
  await expect(
    page.getByLabel("Buscar ingrediente separado", { exact: true }),
  ).toHaveCount(0);
  await expect(
    page.getByRole("button", { name: /Buscar ingrediente separado/ }),
  ).toHaveCount(0);
  await choice.focus();
  await expect
    .poll(() => page.getByRole("option").count())
    .toBeGreaterThanOrEqual(101);
  const optionCount = await page.getByRole("option").count();
  await choice.fill(`${prefix.toUpperCase()} 100 ALIMENTO`);
  await expect(page.getByRole("option")).toHaveCount(1);
  await expect(page.getByRole("option", { name: `${last} (u)` })).toBeVisible();
  await choice.press("Enter");
  await expect(choice).toHaveValue(`${last} (u)`);
  await expect(choice).toHaveAttribute("aria-expanded", "false");
  await choice.click();
  await expect(page.getByRole("option")).toHaveCount(optionCount);
  await page.screenshot({
    path: "test-results/combobox-ingredientes-escritorio.png",
    fullPage: true,
  });
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await choice
    .locator("..")
    .getByRole("button", { name: "Limpiar selección" })
    .click();
  await expect(choice).toHaveValue("");
  await expect(page.getByRole("option")).toHaveCount(optionCount);
  await choice.fill("ingrediente que no existe");
  await expect(page.getByText("No se encontraron coincidencias")).toBeVisible();
  await expect(
    page.getByRole("link", {
      name: "Crear ingrediente o bebida",
    }),
  ).toBeVisible();
  await choice.press("Escape");
  await expect(page.getByRole("listbox")).toHaveCount(0);
  await page.setViewportSize({ width: 390, height: 844 });
  await choice.click();
  await choice.fill(`${prefix.toLowerCase()} 100 alimento`);
  await page.getByRole("option", { name: `${last} (u)` }).tap();
  await expect(choice).toHaveValue(`${last} (u)`);
  const ingredient = page.getByRole("combobox", {
    name: "Existencia o ingrediente",
  });
  await ingredient.click();
  await expect(page.getByRole("option")).not.toHaveCount(0);
  await ingredient.fill("POLLO CRUDO");
  await expect(page.getByRole("option")).toHaveCount(1);
  await page.screenshot({
    path: "test-results/combobox-inventario-movil.png",
    fullPage: true,
  });
  expect(
    await page.evaluate(
      () => document.documentElement.scrollWidth <= innerWidth,
    ),
  ).toBe(true);
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa", "wcag22aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await ingredient.press("ArrowDown");
  await ingredient.press("ArrowUp");
  await ingredient.press("Enter");
  await expect(ingredient).toHaveValue(/Pollo/);
  await expect(ingredient).toHaveAttribute("aria-expanded", "false");
});
