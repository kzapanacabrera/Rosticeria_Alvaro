import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { AppRouter } from "../../routes/AppRouter";
import { ApiError } from "../../api/client";
import { identityApi } from "./api";
import { Session } from "./types";

vi.mock("./api", () => ({
  identityApi: {
    me: vi.fn(),
    login: vi.fn(),
    logout: vi.fn(),
    selectBranch: vi.fn(),
    workspace: vi.fn(),
  },
}));
const denied = () =>
  new ApiError({
    status: 401,
    title: "Acceso",
    detail: "Revisa tu acceso",
    instance: "/auth",
    timestamp: "",
  });
const session: Session = {
  user: { id: "9007199254740993", fullName: "Persona de prueba" },
  branches: [
    {
      id: "9007199254740994",
      name: "Central",
      roleCode: "CAJERO",
      roleName: "Cajero",
      permissions: ["CREAR_ORDEN"],
    },
  ],
  activeBranch: null,
  demo: false,
};
session.activeBranch = session.branches[0];
beforeEach(() => {
  vi.resetAllMocks();
  window.history.replaceState({}, "", "/entrar");
  vi.mocked(identityApi.me).mockRejectedValue(denied());
  vi.mocked(identityApi.login).mockResolvedValue(session);
  vi.mocked(identityApi.workspace).mockResolvedValue({
    title: "Listo para atender",
    message: "Tu acceso está preparado.",
    tasks: [
      {
        key: "sales",
        title: "Nueva venta",
        description: "Elegir productos.",
        available: false,
      },
    ],
  });
});
describe("Acceso e inicio", () => {
  it("ordena las tareas del dueño por secciones sin cocina ni tarjeta de acceso listo", async () => {
    vi.mocked(identityApi.me).mockResolvedValue(session);
    const orderedTitles = [
      "Lo vendido",
      "Ventas y devoluciones",
      "Pagos y movimientos de caja",
      "Gastos del negocio",
      "Compras de insumos",
      "Inventario",
      "Registrar pérdida",
      "Productos y precios",
      "Menú para clientes",
      "Usuarios y accesos",
      "Datos del negocio y ticket",
    ];
    const orderedKeys = [
      "reports",
      "refunds",
      "payments",
      "expenses",
      "purchasing",
      "inventory",
      "waste",
      "catalog",
      "menu",
      "users",
      "business",
    ];
    vi.mocked(identityApi.workspace).mockResolvedValue({
      title: "Tu negocio, a mano",
      message: "Administración",
      tasks: [
        {
          key: "production",
          title: "Tandas de pollo",
          description: "Producción",
          available: true,
        },
        {
          key: "kitchen",
          title: "Pedidos de cocina",
          description: "Acceso antiguo",
          available: true,
        },
        {
          key: "dashboard",
          title: "Resumen del negocio",
          description: "Resumen",
          available: true,
        },
        ...orderedKeys
          .map((key, index) => ({
            key,
            title: orderedTitles[index],
            description: "Tarea habilitada",
            available: true,
          }))
          .reverse(),
      ],
    });
    render(<AppRouter />);
    await screen.findByRole("heading", { name: "Tu negocio, a mano" });
    const cards = await screen.findAllByRole("heading", { level: 3 });
    expect(cards.map((card) => card.textContent)).toEqual(orderedTitles);
    expect(
      screen.getByRole("heading", { level: 2, name: "Ventas y dinero" }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("heading", {
        level: 2,
        name: "Mercadería e inventario",
      }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("heading", { level: 2, name: "Catálogo y menú" }),
    ).toBeInTheDocument();
    expect(
      screen.getByRole("heading", {
        level: 2,
        name: "Configuración del local",
      }),
    ).toBeInTheDocument();
    expect(screen.queryByText("Tu acceso está listo")).not.toBeInTheDocument();
    expect(
      screen.queryByRole("link", { name: /pedidos de cocina/i }),
    ).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: /Lo vendido/i })).toHaveAttribute(
      "href",
      "/vendido",
    );
  });
  it("permite mostrar contraseña y conserva el usuario ante un error de acceso", async () => {
    vi.mocked(identityApi.login).mockRejectedValue(denied());
    const user = userEvent.setup();
    render(<AppRouter />);
    await user.type(await screen.findByLabelText("Tu usuario"), "caja.prueba");
    await user.type(screen.getByLabelText("Tu contraseña"), "clave de prueba");
    await user.click(
      screen.getByRole("button", { name: "Mostrar contraseña" }),
    );
    expect(screen.getByLabelText("Tu contraseña")).toHaveAttribute(
      "type",
      "text",
    );
    await user.click(screen.getByRole("button", { name: "Entrar" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Revisa tu usuario y contraseña",
    );
    expect(screen.getByLabelText("Tu usuario")).toHaveValue("caja.prueba");
  });
  it("entra y muestra las tareas habilitadas de su trabajo", async () => {
    const user = userEvent.setup();
    render(<AppRouter />);
    await user.type(await screen.findByLabelText("Tu usuario"), "caja.prueba");
    await user.type(screen.getByLabelText("Tu contraseña"), "clave de prueba");
    await user.dblClick(screen.getByRole("button", { name: "Entrar" }));
    expect(
      await screen.findByRole("heading", { name: "Listo para atender" }),
    ).toBeInTheDocument();
    expect(identityApi.login).toHaveBeenCalledTimes(1);
    expect(
      screen.queryByRole("button", { name: "Nueva venta" }),
    ).not.toBeInTheDocument();
    expect(screen.queryByText("Acceso no disponible")).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Pedidos" })).toBeInTheDocument();
  });
  it("pide sucursal y mantiene la pantalla si el servidor rechaza la selección", async () => {
    vi.mocked(identityApi.me).mockResolvedValue({
      ...session,
      activeBranch: null,
      branches: [
        ...session.branches,
        { ...session.branches[0], id: "2", name: "Otra sucursal" },
      ],
    });
    vi.mocked(identityApi.selectBranch).mockRejectedValue(
      new Error("Acceso denegado"),
    );
    const user = userEvent.setup();
    render(<AppRouter />);
    await user.click(await screen.findByRole("button", { name: /Central/ }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "No pudimos abrir esa sucursal",
    );
    expect(
      screen.getByRole("heading", { name: "¿En qué sucursal trabajarás?" }),
    ).toBeInTheDocument();
  });
  it("no muestra cierre de sesión exitoso si falla la petición", async () => {
    vi.mocked(identityApi.me).mockResolvedValue(session);
    vi.mocked(identityApi.logout).mockRejectedValue(new Error("Sin conexión"));
    const user = userEvent.setup();
    render(<AppRouter />);
    await user.click(
      await screen.findByRole("button", { name: "Cerrar sesión" }),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "No pudimos cerrar la sesión",
    );
    expect(
      screen.getByRole("heading", { name: "Listo para atender" }),
    ).toBeInTheDocument();
  });
  it("ofrece recuperar tareas si falla su carga", async () => {
    vi.mocked(identityApi.me).mockResolvedValue(session);
    vi.mocked(identityApi.workspace).mockRejectedValueOnce(
      new Error("Sin conexión"),
    );
    const user = userEvent.setup();
    render(<AppRouter />);
    await user.click(
      await screen.findByRole("button", { name: "Volver a intentar" }),
    );
    await waitFor(() => expect(identityApi.workspace).toHaveBeenCalledTimes(2));
    expect(
      await screen.findByRole("heading", { name: "Listo para atender" }),
    ).toBeInTheDocument();
  });
});
