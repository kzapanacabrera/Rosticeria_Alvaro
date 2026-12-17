import { test, expect, Page } from "@playwright/test";
import AxeBuilder from "@axe-core/playwright";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import { randomUUID } from "node:crypto";
import { selectRecord } from "./recordChoice";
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
test("dueño configura acompañamiento y rango; caja vende dos preparaciones, guarda detalle interno y emite ticket limpio", async ({
  page,
  browser,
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
  const choices = await (
    await page.request.get(`/api/v1/ingredients/${branch}/options`)
  ).json();
  const category = choices.categories[0].id,
    kg = choices.units.find((u: { symbol: string }) => u.symbol === "kg").id,
    unit = choices.units.find((u: { symbol: string }) => u.symbol === "u").id;
  const suffix = randomUUID().slice(0, 7),
    name = `Pollo configurable ${suffix}`;
  async function ingredient(
    label: string,
    unitId: string,
    quantity: string,
    cost: string,
  ) {
    const item = await write(page, `/api/v1/ingredients/${branch}`, {
      code: `${label}-${suffix}`,
      name: `${label} ${suffix}`,
      categoryId: category,
      unitId,
      nature: "CRUDO",
      active: true,
      revision: null,
    });
    await write(page, `/api/v1/stock/${branch}/opening`, {
      operationId: randomUUID(),
      ingredientId: item.id,
      quantity,
      unitCost: cost,
      costKnown: true,
      reason: "Existencias en base desechable",
    });
    return item;
  }
  const rice = await ingredient("Arroz", kg, "20", "8"),
    noodle = await ingredient("Fideo", kg, "10", "12"),
    chicken = await ingredient("Pollo", unit, "8", "40");
  const categories = await (
    await page.request.get(`/api/v1/catalog/${branch}/categories`)
  ).json();
  const product = await write(page, `/api/v1/catalog/${branch}/products`, {
    product: {
      code: `CONF-${suffix}`,
      name,
      description: "Pollo con acompañamiento a elección",
      categoryId: categories[0].id,
      active: true,
      revision: null,
    },
    price: "80",
    saleMode: "RECETA",
  });
  const base = `/api/v1/catalog/${branch}/products/${product.id}`;
  const draft = await write(page, `${base}/recipes`, {});
  const saved = await write(
    page,
    `${base}/recipes/${draft.id}`,
    {
      revision: draft.revision,
      description: "Una porción",
      lines: [
        {
          ingredientId: chicken.id,
          quantity: "0.25",
          waste: "0",
          modality: "TODAS",
        },
        {
          ingredientId: rice.id,
          quantity: "0.10",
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
  await page.goto(`/productos/${product.id}/precio`);
  await page.getByLabel("¿Cómo se cobra este producto?").selectOption("range");
  await page.getByLabel("Precio mínimo (Bs)").fill("80");
  await page.getByLabel("Precio máximo (Bs)").fill("85");
  await page.getByLabel("Botones de precio para la caja (Bs)").fill("80; 85");
  await page
    .getByRole("button", { name: "Guardar precio", exact: true })
    .click();
  await expect(page.getByRole("heading", { name, exact: true })).toBeVisible();
  await page.goto(`/productos/${product.id}/opciones`);
  async function question(label: string) {
    await page.getByLabel("Nombre de la pregunta").fill(label);
    await page
      .getByRole("button", { name: "Guardar pregunta", exact: true })
      .click();
    await expect(
      page.getByRole("heading", { name: label, exact: true }),
    ).toBeVisible();
  }
  await question("Acompañamiento");
  await question("Presa");
  async function preference(label: string, group: string) {
    await selectRecord(page.getByLabel("Pregunta a la que pertenece"), {
      label: group,
    });
    await page.getByLabel("Nombre del botón", { exact: true }).fill(label);
    await page
      .getByRole("button", { name: "Guardar preferencia", exact: true })
      .click();
    await expect(
      page.getByRole("heading", { name: label, exact: true }),
    ).toBeVisible();
  }
  await preference("Arroz", "Acompañamiento");
  await selectRecord(page.getByLabel("Pregunta a la que pertenece"), {
    label: "Acompañamiento",
  });
  await page.getByLabel("Nombre del botón", { exact: true }).fill("Fideo");
  await page.getByLabel("¿Qué cambia al elegirlo?").selectOption("SUSTITUIR");
  await selectRecord(
    page.getByLabel("Ingrediente de la receta que se reemplaza"),
    { label: `Arroz ${suffix} (kg)` },
  );
  await selectRecord(page.getByLabel("Ingrediente que se usará en su lugar"), {
    label: `Fideo ${suffix} (kg)`,
  });
  await page
    .getByLabel("Cantidad por porción del nuevo ingrediente (kg)", {
      exact: true,
    })
    .fill("0,1");
  await page
    .getByRole("button", { name: "Guardar preferencia", exact: true })
    .click();
  await expect(
    page.getByRole("heading", { name: "Fideo", exact: true }),
  ).toBeVisible();
  await preference("Pechuga", "Presa");
  await preference("Pierna", "Presa");
  expect(
    (
      await new AxeBuilder({ page })
        .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
        .analyze()
    ).violations,
  ).toEqual([]);
  await page.screenshot({
    path: info.outputPath("configuracion-preguntas.png"),
    fullPage: true,
  });
  await page.goto("/menu");
  await expect(
    page
      .locator(".menu-item")
      .filter({ has: page.getByRole("heading", { name, exact: true }) })
      .getByText("Bs 80,00 – Bs 85,00", { exact: true }),
  ).toBeVisible();
  const download = page.waitForEvent("download");
  await page
    .getByRole("button", { name: "Descargar menú PDF", exact: true })
    .click();
  await (await download).saveAs(info.outputPath("menu-con-rango.pdf"));
  const counterContext = await browser.newContext();
  const counter = await counterContext.newPage();
  try {
    await counter.addInitScript(() => {
      window.print = () => {};
    });
    await counter.goto(`/?sucursal=${branch}`);
    await counter.locator(".counter-opening,.counter-live").first().waitFor();
    if (
      await counter
        .getByLabel("Efectivo que hay ahora en la caja (Bs)")
        .isVisible()
    ) {
      await counter
        .getByLabel("Efectivo que hay ahora en la caja (Bs)")
        .fill("100");
      await counter
        .getByRole("button", { name: "Abrir caja", exact: true })
        .click();
    }
    await counter.getByLabel("¿Qué va a llevar?", { exact: true }).fill(name);
    await counter.getByRole("button", { name: "Buscar", exact: true }).click();
    const tile = counter.getByRole("button", {
      name: new RegExp(`^Agregar ${name},`),
    });
    await tile.click();
    const dialog = counter.getByRole("dialog");
    await dialog
      .getByRole("button", { name: "Agregar al pedido", exact: true })
      .click();
    await expect(dialog.getByRole("alert")).toContainText("Acompañamiento");
    await dialog.getByRole("button", { name: "Fideo", exact: true }).click();
    await dialog.getByRole("button", { name: "Pechuga", exact: true }).click();
    await dialog.getByRole("button", { name: "Bs 85,00", exact: true }).click();
    await dialog
      .getByRole("button", { name: "Agregar al pedido", exact: true })
      .click();
    await tile.click();
    await dialog.getByRole("button", { name: "Arroz", exact: true }).click();
    await dialog.getByRole("button", { name: "Pierna", exact: true }).click();
    await dialog.getByRole("button", { name: "Bs 80,00", exact: true }).click();
    await dialog
      .getByRole("button", { name: "Agregar al pedido", exact: true })
      .click();
    const rows = counter.locator(".counter-basket-lines>li");
    await expect(rows).toHaveCount(2);
    await rows
      .first()
      .getByRole("button", {
        name: `Modificar opciones de ${name}`,
        exact: true,
      })
      .click();
    await expect(
      dialog.getByRole("button", { name: "Fideo", exact: true }),
    ).toHaveAttribute("aria-pressed", "true");
    await dialog
      .getByRole("button", { name: "Otro importe", exact: true })
      .click();
    await dialog.getByLabel("Precio elegido (Bs)").fill("82,50");
    await counter.setViewportSize({ width: 390, height: 844 });
    await counter.addStyleTag({ content: "html{font-size:200%!important}" });
    expect(
      (
        await new AxeBuilder({ page: counter })
          .withTags(["wcag2a", "wcag2aa", "wcag21aa"])
          .analyze()
      ).violations,
    ).toEqual([]);
    expect(
      await counter.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
    ).toBe(true);
    await counter.screenshot({
      path: info.outputPath("seleccion-movil-200.png"),
      fullPage: true,
    });
    await dialog
      .getByRole("button", { name: "Guardar cambios", exact: true })
      .click();
    await expect(counter.locator(".counter-total")).toContainText("Bs 162,50");
    await counter.goto(`/?sucursal=${branch}`);
    // Volver a cargar reinicia solo el carrito no cobrado; rearmamos una venta explícita para comprobar ambos consumos.
    await counter.getByLabel("¿Qué va a llevar?", { exact: true }).fill(name);
    await counter.getByRole("button", { name: "Buscar", exact: true }).click();
    for (const [side, cut, price] of [
      ["Fideo", "Pechuga", "82,50"],
      ["Arroz", "Pierna", "80,00"],
    ]) {
      await tile.click();
      await dialog.getByRole("button", { name: side, exact: true }).click();
      await dialog.getByRole("button", { name: cut, exact: true }).click();
      await dialog
        .getByRole("button", { name: "Otro importe", exact: true })
        .click();
      await dialog.getByLabel("Precio elegido (Bs)").fill(price);
      await dialog
        .getByRole("button", { name: "Agregar al pedido", exact: true })
        .click();
    }
    await counter
      .getByRole("button", { name: "Finalizar pedido e imprimir", exact: true })
      .click();
    await expect(counter.getByRole("dialog")).toContainText("Bs 162,50");
    await counter.getByRole("button", { name: "Bs 200", exact: true }).click();
    const issued = counter.waitForResponse(
      (r) =>
        r.url().endsWith("/api/v1/counter/checkout") &&
        r.request().method() === "POST",
    );
    await counter
      .getByRole("button", { name: "Cobrar e imprimir ticket", exact: true })
      .click();
    const receipt = await (await issued).json();
    await expect(
      counter.getByRole("heading", { name: "Venta registrada", exact: true }),
    ).toBeVisible();
    expect(receipt.total).toBe("162.50");
    expect(receipt.change).toBe("37.50");
    await expect(counter.locator(".ticket-sheet")).not.toContainText(
      /Fideo|Arroz|Pechuga|Pierna/,
    );
    const orderSlip = counter.getByRole("article", {
      name: "Pedido para la mesera",
    });
    await counter.emulateMedia({ media: "print" });
    await expect(orderSlip).toBeVisible();
    await expect(orderSlip).toHaveCSS("break-before", "page");
    await expect(orderSlip.getByRole("heading")).toHaveCount(0);
    await expect(orderSlip.locator("header")).toHaveText(
      `N.º ${receipt.number.split("-").at(-1).padStart(4, "0")}`,
    );
    await expect(
      orderSlip.getByRole("listitem").filter({ hasText: "Fideo" }),
    ).toContainText("Pechuga");
    await expect(
      orderSlip.getByRole("listitem").filter({ hasText: "Arroz" }),
    ).toContainText("Pierna");
    await expect(orderSlip).not.toContainText(/Bs|TOTAL/);
    await counter.emulateMedia({ media: null });
    await counter.screenshot({
      path: info.outputPath("ticket-sin-especificaciones.png"),
      fullPage: true,
    });
    const available = async (id: string) => {
      const r = await (
        await page.request.get(`/api/v1/stock/${branch}`, {
          params: { q: [rice, noodle, chicken].find((i) => i.id === id)!.name },
        })
      ).json();
      return r.items.find((i: { id: string }) => i.id === id).available;
    };
    expect(await available(rice.id)).toMatch(/^19\.90*$/);
    expect(await available(noodle.id)).toMatch(/^9\.90*$/);
    expect(await available(chicken.id)).toMatch(/^7\.50*$/);
    await counter.goto(`/pedidos-del-dia?sucursal=${branch}`);
    await counter
      .getByLabel("Buscar número de pedido")
      .fill(receipt.number.split("-").at(-1));
    await expect(
      counter.getByText("Acompañamiento: Fideo · Presa: Pechuga", {
        exact: true,
      }),
    ).toBeVisible();
    await expect(
      counter.getByText("Acompañamiento: Arroz · Presa: Pierna", {
        exact: true,
      }),
    ).toBeVisible();
    await counter.screenshot({
      path: info.outputPath("pedidos-del-dia.png"),
      fullPage: true,
    });
    const operational = await (
      await counter.request.get(`/api/v1/counter/${branch}/orders`)
    ).json();
    expect(JSON.stringify(operational)).not.toMatch(
      /unitPrice|payments|received|operationId/,
    );
    await page.goto("/vendido");
    await page.getByLabel("Buscar número de ticket").fill(receipt.number);
    await page
      .locator(".ticket-history>li")
      .filter({ hasText: receipt.number })
      .getByRole("button", { name: "Ver detalle", exact: true })
      .click();
    await expect(page.getByLabel("Especificaciones del pedido")).toContainText(
      "Acompañamiento: Fideo",
    );
    await page.screenshot({
      path: info.outputPath("detalle-interno-dueno.png"),
      fullPage: true,
    });
  } finally {
    await counterContext.close();
  }
});
