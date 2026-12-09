import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { UserFormPage } from "./UserFormPage";
import { UserPasswordPage } from "./UserPasswordPage";
import { UsersLayout } from "./UsersLayout";
import { UsersPage } from "./UsersPage";
import { usersApi } from "./api";
import { ApiError } from "../../../api/client";
import { ManagedUser, UserOptions } from "./types";
const options = vi.hoisted(() => ({
  currentUserId: "9007199254740993",
  branches: [{ id: "9007199254740994", name: "Central" }],
  roles: [
    { id: "9007199254740995", code: "CAJERO", name: "Cajero" },
    { id: "9007199254740996", code: "ADMIN", name: "Administrador" },
  ],
}));
const auth = vi.hoisted(() => ({
  session: {
    user: { id: "9007199254740993", fullName: "Dueña" },
    activeBranch: { id: "9007199254740994", name: "Central" },
  },
  refresh: vi.fn(),
  logout: vi.fn(),
}));
vi.mock("../AuthProvider", () => ({ useAuth: () => auth }));
vi.mock("../HomePage", () => ({ AppHeader: () => null }));
vi.mock("./api", () => ({
  usersApi: {
    options: vi.fn(),
    list: vi.fn(),
    get: vi.fn(),
    create: vi.fn(),
    update: vi.fn(),
    password: vi.fn(),
  },
}));
const managed: ManagedUser = {
  id: options.currentUserId,
  fullName: "Dueña",
  username: "duena",
  active: true,
  revision: "0",
  lastLogin: null,
  assignments: [
    {
      branchId: options.branches[0].id,
      branchName: "Central",
      roleId: options.roles[1].id,
      roleCode: "ADMIN",
      roleName: "Administrador",
      active: true,
      branchActive: true,
    },
  ],
};
const problem = (status: number, detail: string) =>
  new ApiError({
    status,
    title: "Acceso",
    detail,
    instance: "",
    timestamp: "",
  });
function page(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route element={<UsersLayout />}>
          <Route path="/usuarios" element={<UsersPage />} />
          <Route path="/usuarios/nuevo" element={<UserFormPage />} />
          <Route path="/usuarios/:id/editar" element={<UserFormPage />} />
          <Route
            path="/usuarios/:id/contrasena"
            element={<UserPasswordPage />}
          />
        </Route>
        <Route path="/entrar" element={<h1>Vuelve a entrar</h1>} />
      </Routes>
    </MemoryRouter>,
  );
}
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(usersApi.options).mockResolvedValue(options as UserOptions);
  vi.mocked(usersApi.get).mockResolvedValue(managed);
  vi.mocked(usersApi.list).mockResolvedValue({
    items: [managed],
    page: 0,
    size: 20,
    total: "1",
  });
  vi.mocked(usersApi.create).mockResolvedValue({
    ...managed,
    id: "9007199254740997",
    fullName: "María",
    username: "maria.caja",
  });
});
async function enterUser(
  user: ReturnType<typeof userEvent.setup>,
  secret: string,
) {
  await user.type(await screen.findByLabelText("Nombre completo"), "María");
  await user.type(screen.getByLabelText("Usuario para entrar"), "maria.caja");
  await user.type(screen.getByLabelText("Contraseña inicial"), secret);
  await user.type(screen.getByLabelText("Repetir contraseña"), secret);
}
describe("Usuarios y accesos", () => {
  it("crea un acceso una sola vez con sucursal y rol como cadenas", async () => {
    const user = userEvent.setup();
    const secret = crypto.randomUUID();
    page("/usuarios/nuevo");
    await enterUser(user, secret);
    await user.dblClick(screen.getByRole("button", { name: "Crear usuario" }));
    expect(await screen.findByRole("status")).toHaveTextContent(
      "Usuario creado",
    );
    expect(usersApi.create).toHaveBeenCalledTimes(1);
    expect(usersApi.create).toHaveBeenCalledWith(
      expect.objectContaining({
        fullName: "María",
        assignments: [
          { branchId: options.branches[0].id, roleId: options.roles[0].id },
        ],
      }),
      secret,
    );
    expect(
      screen.queryByLabelText("Contraseña inicial"),
    ).not.toBeInTheDocument();
  });
  it("explica que las contraseñas no coinciden sin enviar la creación", async () => {
    const user = userEvent.setup();
    page("/usuarios/nuevo");
    await enterUser(user, crypto.randomUUID());
    await user.clear(screen.getByLabelText("Repetir contraseña"));
    await user.type(
      screen.getByLabelText("Repetir contraseña"),
      crypto.randomUUID(),
    );
    await user.click(screen.getByRole("button", { name: "Crear usuario" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("no coinciden");
    expect(usersApi.create).not.toHaveBeenCalled();
  });
  it("conserva el nombre y el usuario si el servidor detecta un duplicado", async () => {
    vi.mocked(usersApi.create).mockRejectedValue(
      problem(409, "Ese usuario ya existe."),
    );
    const user = userEvent.setup();
    page("/usuarios/nuevo");
    await enterUser(user, crypto.randomUUID());
    await user.click(screen.getByRole("button", { name: "Crear usuario" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("ya existe");
    expect(screen.getByLabelText("Nombre completo")).toHaveValue("María");
    expect(screen.getByLabelText("Usuario para entrar")).toHaveValue(
      "maria.caja",
    );
  });
  it("mantiene la ficha y explica el bloqueo del último administrador", async () => {
    vi.mocked(usersApi.update).mockRejectedValue(
      problem(409, "Debes conservar al menos un administrador activo."),
    );
    const user = userEvent.setup();
    page(`/usuarios/${managed.id}/editar`);
    await user.click(
      await screen.findByLabelText(
        "Permitir que esta persona entre al sistema",
      ),
    );
    await user.click(screen.getByRole("button", { name: "Guardar acceso" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "conservar al menos un administrador",
    );
    expect(auth.refresh).not.toHaveBeenCalled();
    expect(screen.getByLabelText("Nombre completo")).toHaveValue("Dueña");
  });
  it("pide contraseña actual al cambiar la propia y vuelve a entrar tras guardar", async () => {
    vi.mocked(usersApi.password).mockResolvedValue({
      ...managed,
      revision: "1",
    });
    const user = userEvent.setup();
    const old = crypto.randomUUID(),
      next = crypto.randomUUID();
    page(`/usuarios/${managed.id}/contrasena`);
    await user.type(await screen.findByLabelText("Tu contraseña actual"), old);
    await user.type(screen.getByLabelText("Nueva contraseña"), next);
    await user.type(screen.getByLabelText("Repetir contraseña"), next);
    await user.click(
      screen.getByRole("button", { name: "Guardar nueva contraseña" }),
    );
    expect(await screen.findByText("Vuelve a entrar")).toBeInTheDocument();
    expect(usersApi.password).toHaveBeenCalledWith(managed.id, "0", next, old);
    expect(auth.refresh).toHaveBeenCalledTimes(1);
  });
  it("no muestra el formulario si el servidor rechaza la administración", async () => {
    vi.mocked(usersApi.options).mockRejectedValue(
      problem(403, "No tienes autorización para administrar usuarios."),
    );
    page("/usuarios/nuevo");
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "No tienes autorización",
    );
    expect(
      screen.queryByRole("button", { name: "Crear usuario" }),
    ).not.toBeInTheDocument();
    await waitFor(() => expect(usersApi.create).not.toHaveBeenCalled());
  });
});
