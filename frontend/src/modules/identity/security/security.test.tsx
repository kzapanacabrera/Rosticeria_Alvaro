import { beforeEach, describe, expect, it, vi } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { MemoryRouter, Route, Routes, useLocation } from "react-router-dom";
import { Session } from "../types";
import { ApiError } from "../../../api/client";
import { AccountPage } from "./AccountPage";
import { RecoveryPage } from "./RecoveryPage";
import { accountApi } from "./api";

const auth = vi.hoisted(() => ({
  session: null as Session | null,
  refresh: vi.fn(),
  logout: vi.fn(),
}));
vi.mock("../AuthProvider", () => ({ useAuth: () => auth }));
vi.mock("./api", () => ({
  accountApi: {
    profile: vi.fn(),
    password: vi.fn(),
    verifyRequest: vi.fn(),
    verify: vi.fn(),
    status: vi.fn(),
    request: vi.fn(),
    reset: vi.fn(),
  },
}));
const session: Session = {
  user: { id: "9007199254740993", fullName: "Dueña de prueba" },
  branches: [
    {
      id: "9007199254740994",
      name: "Central",
      roleCode: "ADMIN",
      roleName: "Propietaria",
      permissions: ["GESTIONAR_USUARIOS"],
    },
  ],
  activeBranch: null,
  demo: true,
};
session.activeBranch = session.branches[0];
const profile = {
  username: "duena.prueba",
  fullName: "Dueña de prueba",
  email: null,
  verifiedAt: null,
  mailReady: true,
  suggestedEmail: "owner@example.test",
};
const next = "Mi nueva frase privada de prueba";
function invalid(detail: string) {
  return new ApiError({
    status: 400,
    title: "Revisa",
    detail,
    instance: "",
    timestamp: "",
  });
}
function Login() {
  const location = useLocation();
  return (
    <h1>
      {(location.state as { notice?: string } | null)?.notice ?? "Entrar"}
    </h1>
  );
}
function page(component: React.ReactNode) {
  return render(
    <MemoryRouter initialEntries={["/prueba"]}>
      <Routes>
        <Route path="/prueba" element={component} />
        <Route path="/entrar" element={<Login />} />
      </Routes>
    </MemoryRouter>,
  );
}
beforeEach(() => {
  vi.resetAllMocks();
  sessionStorage.clear();
  auth.session = session;
  auth.refresh.mockResolvedValue(undefined);
  vi.mocked(accountApi.profile).mockResolvedValue(profile);
  vi.mocked(accountApi.status).mockResolvedValue({ enabled: true });
  vi.mocked(accountApi.request).mockImplementation(async (id) => ({
    requestId: id,
    message: "Si los datos corresponden, recibirás un código.",
    expiresInSeconds: 600,
  }));
});

describe("Mi cuenta y recuperación", () => {
  it("ofrece el acceso de cabecera y valida la confirmación antes de cambiar", async () => {
    const user = userEvent.setup();
    page(<AccountPage />);
    await screen.findByRole("heading", {
      name: "Cambiar mi contraseña",
    });
    expect(screen.getByRole("link", { name: "Mi contraseña" })).toHaveAttribute(
      "href",
      "/mi-cuenta",
    );
    await user.type(
      screen.getByLabelText("Tu contraseña actual", { exact: true }),
      "actual privada de prueba",
    );
    await user.type(
      screen.getByLabelText("Nueva contraseña", { exact: true }),
      next,
    );
    await user.type(
      screen.getByLabelText("Repetir contraseña"),
      "Otra frase privada de prueba",
    );
    await user.click(
      screen.getByRole("button", { name: "Guardar mi nueva contraseña" }),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("no coinciden");
    expect(accountApi.password).not.toHaveBeenCalled();
  });
  it("cambia la clave y vuelve a entrar sin guardar credenciales en el navegador", async () => {
    vi.mocked(accountApi.password).mockResolvedValue();
    const user = userEvent.setup();
    page(<AccountPage />);
    await screen.findByLabelText("Tu contraseña actual", { exact: true });
    await user.type(
      screen.getByLabelText("Tu contraseña actual", { exact: true }),
      "actual privada de prueba",
    );
    await user.type(
      screen.getByLabelText("Nueva contraseña", { exact: true }),
      next,
    );
    await user.type(screen.getByLabelText("Repetir contraseña"), next);
    await user.click(
      screen.getByRole("button", { name: "Guardar mi nueva contraseña" }),
    );
    await screen.findByRole("heading", {
      name: "Contraseña cambiada. Entra con tu nueva contraseña.",
    });
    expect(accountApi.password).toHaveBeenCalledWith(
      "actual privada de prueba",
      next,
    );
    expect(auth.refresh).toHaveBeenCalledOnce();
    expect(sessionStorage.length).toBe(0);
  });
  it("conserva el formulario ante un rechazo y evita un segundo envío mientras guarda", async () => {
    let reject!: (error: Error) => void;
    vi.mocked(accountApi.password).mockImplementation(
      () =>
        new Promise((_, fail) => {
          reject = fail;
        }),
    );
    const user = userEvent.setup();
    page(<AccountPage />);
    await screen.findByLabelText("Tu contraseña actual", { exact: true });
    await user.type(
      screen.getByLabelText("Tu contraseña actual", { exact: true }),
      "actual privada de prueba",
    );
    await user.type(
      screen.getByLabelText("Nueva contraseña", { exact: true }),
      next,
    );
    await user.type(screen.getByLabelText("Repetir contraseña"), next);
    await user.dblClick(
      screen.getByRole("button", { name: "Guardar mi nueva contraseña" }),
    );
    expect(accountApi.password).toHaveBeenCalledOnce();
    reject(invalid("Tu contraseña actual no coincide."));
    expect(await screen.findByRole("alert")).toHaveTextContent("no coincide");
    expect(
      screen.getByLabelText("Nueva contraseña", { exact: true }),
    ).toHaveValue(next);
  });
  it("verifica el correo con seis números, preservando ceros iniciales", async () => {
    vi.mocked(accountApi.verifyRequest).mockImplementation(async (id) => ({
      requestId: id,
      message: "Código solicitado",
      expiresInSeconds: 600,
    }));
    vi.mocked(accountApi.verify).mockResolvedValue();
    const user = userEvent.setup();
    page(<AccountPage />);
    await screen.findByLabelText("Mi correo electrónico");
    expect(screen.getByLabelText("Mi correo electrónico")).toHaveValue(
      "owner@example.test",
    );
    await user.type(
      screen.getByLabelText("Contraseña actual para confirmar el correo"),
      "actual privada de prueba",
    );
    await user.click(
      screen.getByRole("button", {
        name: "Enviar código para verificar mi correo",
      }),
    );
    await user.type(
      await screen.findByLabelText("Código recibido por correo"),
      "001234",
    );
    await user.click(
      screen.getByRole("button", { name: "Verificar mi correo" }),
    );
    await screen.findByRole("heading", {
      name: "Correo de recuperación verificado. Entra de nuevo para continuar.",
    });
    expect(accountApi.verify).toHaveBeenCalledWith(
      expect.any(String),
      "001234",
    );
  });
  it("recupera con código y contraseña confirmada sin iniciar sesión automáticamente", async () => {
    auth.session = null;
    vi.mocked(accountApi.reset).mockResolvedValue();
    const user = userEvent.setup();
    page(<RecoveryPage />);
    await user.type(await screen.findByLabelText("Tu usuario"), "duena.prueba");
    await user.type(
      screen.getByLabelText("Tu correo de recuperación"),
      "owner@example.test",
    );
    await user.click(
      screen.getByRole("button", { name: "Enviar código a mi correo" }),
    );
    await user.type(
      await screen.findByLabelText("Código recibido por correo"),
      "001234",
    );
    await user.type(
      screen.getByLabelText("Nueva contraseña", { exact: true }),
      next,
    );
    await user.type(screen.getByLabelText("Repetir contraseña"), next);
    await user.click(
      screen.getByRole("button", { name: "Guardar nueva contraseña" }),
    );
    await screen.findByRole("heading", {
      name: "Contraseña cambiada",
    });
    expect(accountApi.reset).toHaveBeenCalledWith(
      expect.any(String),
      "001234",
      next,
    );
    expect(screen.getByRole("link", { name: "Iniciar sesión" })).toBeVisible();
    expect(sessionStorage.length).toBe(0);
  });
  it("un código vencido conserva la entrada y ofrece solicitar otro", async () => {
    auth.session = null;
    vi.mocked(accountApi.reset).mockRejectedValue(
      invalid("El código venció o ya se usó."),
    );
    const user = userEvent.setup();
    page(<RecoveryPage />);
    await user.type(await screen.findByLabelText("Tu usuario"), "duena.prueba");
    await user.type(
      screen.getByLabelText("Tu correo de recuperación"),
      "owner@example.test",
    );
    await user.click(
      screen.getByRole("button", { name: "Enviar código a mi correo" }),
    );
    await user.type(
      await screen.findByLabelText("Código recibido por correo"),
      "123456",
    );
    await user.type(
      screen.getByLabelText("Nueva contraseña", { exact: true }),
      next,
    );
    await user.type(screen.getByLabelText("Repetir contraseña"), next);
    await user.click(
      screen.getByRole("button", { name: "Guardar nueva contraseña" }),
    );
    expect(await screen.findByRole("alert")).toHaveTextContent("venció");
    expect(
      screen.getByLabelText("Nueva contraseña", { exact: true }),
    ).toHaveValue(next);
    await user.click(
      screen.getByRole("button", { name: "Solicitar otro código" }),
    );
    await waitFor(() =>
      expect(screen.getByLabelText("Tu usuario")).toHaveValue("duena.prueba"),
    );
  });
  it("explica cuando Gmail aún no está configurado", async () => {
    vi.mocked(accountApi.status).mockResolvedValue({ enabled: false });
    page(<RecoveryPage />);
    expect(
      await screen.findByRole("heading", {
        name: "El envío de códigos todavía no está disponible",
      }),
    ).toBeVisible();
    expect(
      screen.queryByRole("button", { name: "Enviar código a mi correo" }),
    ).toBeNull();
  });
});
