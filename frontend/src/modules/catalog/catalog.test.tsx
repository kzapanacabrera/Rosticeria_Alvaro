import { pricingApi } from "./pricing";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { ProductFormPage, ProductPricePage } from "./ProductPages";
import { RecipePage } from "./RecipePage";
import { PhotoEditor } from "./ui";
import { catalogApi, ingredientApi, uploadPhoto } from "./api";
import { Product, Recipe } from "./types";
import { ApiError } from "../../api/client";
const access = vi.hoisted(() => ({
  branchId: "9007199254740993",
  branchName: "Central",
  canManage: true,
  canPrice: true,
}));
vi.mock("./pricing", () => ({ pricingApi: { get: vi.fn(), save: vi.fn() } }));
vi.mock("./CatalogLayout", () => ({ useCatalog: () => access }));
vi.mock("./api", () => ({
  catalogApi: {
    categories: vi.fn(),
    get: vi.fn(),
    create: vi.fn(),
    creation: vi.fn(),
    update: vi.fn(),
    price: vi.fn(),
    recipes: vi.fn(),
    draft: vi.fn(),
    saveRecipe: vi.fn(),
    publish: vi.fn(),
  },
  ingredientApi: { list: vi.fn() },
  uploadPhoto: vi.fn(),
  deletePhoto: vi.fn(),
}));
const product: Product = {
  id: "9007199254740994",
  code: "P-PRUEBA",
  name: "1/4 pollo",
  description: "",
  categoryId: "9007199254740995",
  categoryName: "Pollos",
  imageUrl: null,
  active: true,
  configured: true,
  offered: true,
  price: "25.10",
  revision: "2026-11-01T10:00:00Z",
  priceRevision: "2026-11-01T10:00:00Z",
  recipeVersion: null,
};
function page(element: React.ReactNode, path = "/productos/nuevo") {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/productos/nuevo" element={element} />
        <Route path="/productos/:id/precio" element={element} />
        <Route path="/productos/:id/receta" element={element} />
        <Route path="/productos/:id" element={<h1>Producto guardado</h1>} />
      </Routes>
    </MemoryRouter>,
  );
}
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(pricingApi.get).mockResolvedValue({
    price: "25.10",
    variable: false,
    minimum: null,
    maximum: null,
    quickPrices: [],
    offered: true,
    revision: "1",
  });
  sessionStorage.clear();
  access.canManage = true;
  access.canPrice = true;
  vi.mocked(catalogApi.categories).mockResolvedValue([
    { id: product.categoryId, name: "Pollos" },
  ]);
  vi.mocked(catalogApi.get).mockResolvedValue(product);
  vi.mocked(catalogApi.create).mockResolvedValue(product);
  vi.stubGlobal(
    "URL",
    Object.assign(URL, {
      createObjectURL: vi.fn(() => "blob:prueba"),
      revokeObjectURL: vi.fn(),
    }),
  );
});
describe("Productos y recetas", () => {
  it("distingue costo pendiente de una unidad gratuita al crear una bebida", async () => {
    const user = userEvent.setup();
    page(<ProductFormPage />);
    await user.type(
      await screen.findByLabelText("Nombre del producto"),
      "Bebida pendiente",
    );
    await user.click(screen.getByLabelText("Categoría"));
    await user.click(screen.getByRole("option", { name: "Pollos" }));
    await user.type(screen.getByLabelText("Precio en Central (Bs)"), "8");
    await user.selectOptions(
      screen.getByLabelText("¿El producto necesita receta?"),
      "DIRECTA",
    );
    await user.click(screen.getByLabelText("Anotar las unidades que ya tengo"));
    await user.type(screen.getByLabelText("¿Cuántas unidades tienes?"), "8");
    await user.selectOptions(
      screen.getByLabelText("¿Conoces el costo por unidad?"),
      "no",
    );
    expect(
      screen.queryByLabelText("¿Cuánto te costó cada unidad? (Bs)"),
    ).not.toBeInTheDocument();
    expect(
      screen.getByText(/La valoración del inventario quedará pendiente/),
    ).toBeVisible();
    await user.click(screen.getByRole("button", { name: "Guardar producto" }));
    await screen.findByText("Producto guardado");
    expect(catalogApi.create).toHaveBeenCalledWith(
      access.branchId,
      expect.anything(),
      "8",
      expect.objectContaining({
        initialQuantity: "8",
        unitCost: "0",
        costKnown: false,
      }),
    );
  });
  it("recupera un producto tras recargar sin repetir la creación ni las existencias", async () => {
    vi.mocked(catalogApi.create).mockRejectedValue(
      new ApiError({
        status: 500,
        title: "Conexión",
        detail: "Sin confirmación",
        instance: "",
        timestamp: "",
      }),
    );
    const user = userEvent.setup();
    const ui = page(<ProductFormPage />);
    await user.type(
      await screen.findByLabelText("Nombre del producto"),
      "Bebida",
    );
    await user.click(screen.getByLabelText("Categoría"));
    await user.click(screen.getByRole("option", { name: "Pollos" }));
    await user.type(screen.getByLabelText("Precio en Central (Bs)"), "8");
    await user.click(screen.getByRole("button", { name: "Guardar producto" }));
    await screen.findByRole("button", { name: "Comprobar producto" });
    const code = vi
      .mocked(catalogApi.create)
      .mock.calls[0][1].code.toUpperCase();
    ui.unmount();
    vi.mocked(catalogApi.creation).mockResolvedValue({
      id: product.id,
      archived: false,
    });
    page(<ProductFormPage />);
    await user.click(
      await screen.findByRole("button", { name: "Comprobar producto" }),
    );
    await screen.findByText("Producto guardado");
    expect(catalogApi.create).toHaveBeenCalledTimes(1);
    expect(catalogApi.creation).toHaveBeenCalledWith(access.branchId, code);
  });
  it("permite crear una bebida con unidades y costo sin pedir receta", async () => {
    const user = userEvent.setup();
    page(<ProductFormPage />);
    await user.type(
      await screen.findByLabelText("Nombre del producto"),
      "Coca-Cola por unidad",
    );
    await user.click(screen.getByLabelText("Categoría"));
    await user.click(screen.getByRole("option", { name: "Pollos" }));
    await user.type(screen.getByLabelText("Precio en Central (Bs)"), "8,50");
    await user.selectOptions(
      screen.getByLabelText("¿El producto necesita receta?"),
      "DIRECTA",
    );
    await user.click(screen.getByLabelText("Anotar las unidades que ya tengo"));
    await user.type(screen.getByLabelText("¿Cuántas unidades tienes?"), "12");
    await user.type(
      screen.getByLabelText("¿Cuánto te costó cada unidad? (Bs)"),
      "5,20",
    );
    await user.click(screen.getByRole("button", { name: "Guardar producto" }));
    await screen.findByText("Producto guardado");
    expect(catalogApi.create).toHaveBeenCalledWith(
      access.branchId,
      expect.objectContaining({ name: "Coca-Cola por unidad" }),
      "8.50",
      {
        ingredientId: null,
        nature: "BEBIDA",
        stockControl: "AUTOMATICO",
        initialQuantity: "12",
        unitCost: "5.20",
        costKnown: true,
      },
    );
    expect(catalogApi.recipes).not.toHaveBeenCalled();
  });
  it("usa porciones simples y envía precio exacto e IDs como cadenas una sola vez", async () => {
    const user = userEvent.setup();
    page(<ProductFormPage />);
    await user.type(
      await screen.findByLabelText("Nombre del producto"),
      "1/8 pollo",
    );
    expect(
      screen.queryByText("Para empezar con pollo"),
    ).not.toBeInTheDocument();
    await user.click(screen.getByLabelText("Categoría"));
    await user.click(screen.getByRole("option", { name: "Pollos" }));
    await user.type(screen.getByLabelText("Precio en Central (Bs)"), "14,35");
    await user.dblClick(
      screen.getByRole("button", { name: "Guardar producto" }),
    );
    expect(await screen.findByText("Producto guardado")).toBeInTheDocument();
    expect(catalogApi.create).toHaveBeenCalledTimes(1);
    expect(catalogApi.create).toHaveBeenCalledWith(
      access.branchId,
      expect.objectContaining({
        name: "1/8 pollo",
        categoryId: product.categoryId,
      }),
      "14.35",
    );
  });
  it("conserva el precio escrito si otra persona cambió el registro", async () => {
    vi.mocked(pricingApi.save).mockRejectedValue(
      new ApiError({
        status: 409,
        title: "Cambio",
        detail: "Otra persona cambió estos datos.",
        instance: "",
        timestamp: "",
      }),
    );
    const user = userEvent.setup();
    page(<ProductPricePage />, `/productos/${product.id}/precio`);
    const price = await screen.findByLabelText("Precio de venta (Bs)");
    await user.clear(price);
    await user.type(price, "30,25");
    await user.click(screen.getByRole("button", { name: "Guardar precio" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Otra persona cambió",
    );
    expect(price).toHaveValue("30,25");
  });
  it("guarda el octavo como decimal exacto y publica la revisión recién guardada", async () => {
    const draft: Recipe = {
      id: "9007199254740996",
      version: 1,
      state: "BORRADOR",
      revision: "0",
      description: "",
      lines: [
        {
          ingredientId: "9007199254740997",
          name: "Pollo cocido",
          unit: "u",
          nature: "ELABORADO",
          ingredientActive: true,
          quantity: "1",
          waste: "0",
          gross: "1",
          modality: "TODAS",
          costPending: true,
        },
      ],
    };
    vi.mocked(catalogApi.recipes).mockResolvedValue([draft]);
    vi.mocked(ingredientApi.list).mockResolvedValue({
      items: [],
      total: "0",
      page: 0,
      size: 20,
    });
    vi.mocked(catalogApi.saveRecipe).mockResolvedValue({
      ...draft,
      revision: "1",
    });
    vi.mocked(catalogApi.publish).mockResolvedValue({
      ...draft,
      revision: "2",
      state: "PUBLICADA",
    });
    const user = userEvent.setup();
    page(<RecipePage />, `/productos/${product.id}/receta`);
    await user.click(
      await screen.findByRole("button", { name: "1/8 de Pollo cocido" }),
    );
    await user.selectOptions(
      screen.getByLabelText("Cuándo se usa Pollo cocido"),
      "PARA_LLEVAR",
    );
    await user.click(
      screen.getByRole("button", { name: "Guardar y publicar" }),
    );
    await waitFor(() => expect(catalogApi.publish).toHaveBeenCalled());
    expect(catalogApi.saveRecipe).toHaveBeenCalledWith(
      access.branchId,
      product.id,
      expect.objectContaining({ revision: "0" }),
      "",
      [
        expect.objectContaining({
          ingredientId: "9007199254740997",
          quantity: "0.125",
          modality: "PARA_LLEVAR",
        }),
      ],
    );
    expect(catalogApi.publish).toHaveBeenCalledWith(
      access.branchId,
      product.id,
      expect.objectContaining({ revision: "1" }),
    );
  });
  it("rechaza una imagen incompatible y permite guardar una foto válida", async () => {
    const user = userEvent.setup({ applyAccept: false });
    const saved = vi.fn();
    render(
      <PhotoEditor
        record={product}
        url="/foto"
        name={product.name}
        saved={saved}
      />,
    );
    const input = screen.getByLabelText("Elegir foto");
    await user.upload(
      input,
      new File(["<svg/>"], "peligrosa.svg", { type: "image/svg+xml" }),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("JPG o PNG");
    expect(uploadPhoto).not.toHaveBeenCalled();
    vi.mocked(uploadPhoto).mockResolvedValue({
      ...product,
      imageUrl: "/api/v1/photos/prueba",
    });
    const file = new File(["fixture"], "pollo.png", { type: "image/png" });
    await user.upload(input, file);
    await user.click(screen.getByRole("button", { name: "Guardar foto" }));
    await waitFor(() => expect(saved).toHaveBeenCalled());
    expect(uploadPhoto).toHaveBeenCalledWith("/foto", file, product.revision);
  });
  it("no ofrece edición a quien solo consulta productos", async () => {
    access.canManage = false;
    page(<ProductFormPage />);
    expect(
      await screen.findByText("Esta tarea requiere autorización"),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "Guardar producto" }),
    ).not.toBeInTheDocument();
  });
});
