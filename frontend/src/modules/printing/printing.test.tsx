import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import client from "../../api/client";
import { TicketDesigner } from "./TicketDesigner";
import { defaultStyle, TicketView, dailyNumber } from "./TicketView";
import type { Receipt } from "../counter/types";
vi.mock("../../api/client", () => ({
  default: { get: vi.fn(), put: vi.fn() },
  ApiError: class extends Error {},
}));
vi.mock("../../api/csrf", () => ({
  csrfHeaders: vi.fn().mockResolvedValue({}),
}));
beforeEach(() => vi.resetAllMocks());
describe("Presentación de tickets", () => {
  it("muestra el número diario y conserva referencias antiguas", () => {
    expect(dailyNumber("SP-261206-3")).toBe("0003");
    expect(dailyNumber("VENTA-ANTERIOR")).toBe("VENTA-ANTERIOR");
  });
  it("actualiza la vista previa al escribir y guarda la revisión del diseño", async () => {
    vi.mocked(client.get).mockResolvedValue({
      data: { style: defaultStyle, revision: "0" },
    });
    vi.mocked(client.put).mockResolvedValue({
      data: {
        style: { ...defaultStyle, title: "Mi comprobante" },
        revision: "1",
      },
    });
    const user = userEvent.setup();
    render(
      <TicketDesigner
        branch="1"
        business={{
          businessName: "Alvaro",
          branchName: "Central",
          branchAddress: "Calle principal",
          phone: "123456",
        }}
      />,
    );
    const title = await screen.findByLabelText("Título del ticket");
    await user.clear(title);
    await user.type(title, "Mi comprobante");
    expect(
      screen.getByRole("heading", { name: "Mi comprobante" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Calle principal")).toBeInTheDocument();
    await user.click(screen.getByLabelText("Mostrar dirección"));
    expect(screen.queryByText("Calle principal")).not.toBeInTheDocument();
    await user.click(
      screen.getByRole("button", { name: "Guardar diseño del ticket" }),
    );
    expect(await screen.findByRole("status")).toHaveTextContent(
      "Diseño guardado",
    );
    expect(client.put).toHaveBeenCalledWith(
      "/api/v1/admin/business/1/ticket",
      expect.objectContaining({
        revision: "0",
        style: expect.objectContaining({
          title: "Mi comprobante",
          showAddress: false,
        }),
      }),
      expect.anything(),
    );
  });
  it("un comprobante antiguo conserva su presentación sin incorporar el logo nuevo", () => {
    const ticket: Receipt = {
      operationId: "old",
      orderId: "1",
      branchId: "1",
      businessName: "Nombre anterior",
      branchName: "Central",
      address: "Dirección anterior",
      number: "SP-261205-17",
      issuedAt: "2026-12-05T14:00:00Z",
      modality: "SALON",
      lines: [],
      total: "0.00",
      paymentMethod: "QR",
      received: "0.00",
      change: "0.00",
      copy: true,
    };
    render(<TicketView ticket={ticket} />);
    expect(screen.getByText("Ticket N.º 0017")).toBeInTheDocument();
    expect(screen.getByText("Dirección anterior")).toBeInTheDocument();
    expect(screen.queryByRole("img")).not.toBeInTheDocument();
    expect(screen.getByText("COPIA · REIMPRESIÓN")).toBeInTheDocument();
  });
});
