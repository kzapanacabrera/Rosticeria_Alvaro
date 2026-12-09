import type { Receipt } from "../counter/types";
import { bolivianos } from "../../shared/exact";
import "../counter/ticket.css";
export interface TicketStyle {
  title: string;
  welcome: string;
  footer: string;
  extra: string;
  paper: string;
  showLogo: boolean;
  showAddress: boolean;
  showPhone: boolean;
  longDate: boolean;
  phone?: string | null;
  logo?: string;
}
export const defaultStyle: TicketStyle = {
  title: "Ticket de venta",
  welcome: "",
  footer: "Gracias por tu compra\nConserva tu ticket",
  extra: "",
  paper: "80",
  showLogo: true,
  showAddress: true,
  showPhone: true,
  longDate: false,
};
export function dailyNumber(number: string) {
  const match = /^SP-\d{6}-(\d+)$/.exec(number);
  return match ? match[1].padStart(4, "0") : number;
}
export function TicketView({
  ticket,
  paper,
}: {
  ticket: Receipt;
  paper?: string;
}) {
  const style = ticket.style ?? { ...defaultStyle, showLogo: false };
  return (
    <article
      className="ticket-sheet"
      style={{ width: `${paper ?? style.paper}mm` }}
      aria-label={`Ticket ${ticket.number}`}
    >
      <header>
        {style.showLogo && (
          <img
            className="ticket-logo"
            src="/brand/alvaro-logo-v1.png"
            alt="Alvaro Rosticería"
          />
        )}
        <h2>{ticket.businessName}</h2>
        <p>{ticket.branchName}</p>
        {style.showAddress && <p>{ticket.address}</p>}
        {style.showPhone && style.phone && <p>Tel. {style.phone}</p>}
        {style.welcome && <p className="ticket-text">{style.welcome}</p>}
        <h3>{style.title}</h3>
        {ticket.copy && (
          <strong className="ticket-copy">COPIA · REIMPRESIÓN</strong>
        )}
        <p className="ticket-number">Ticket N.º {dailyNumber(ticket.number)}</p>
        <small>Referencia: {ticket.number}</small>
        <p>
          {new Intl.DateTimeFormat("es-BO", {
            dateStyle: style.longDate ? "long" : "short",
            timeStyle: "short",
            timeZone: "America/La_Paz",
          }).format(new Date(ticket.issuedAt))}
        </p>
        <p>
          {ticket.modality === "PARA_LLEVAR" ? "Para llevar" : "En el local"}
        </p>
      </header>
      <table>
        <caption className="sr-only">Detalle de la venta</caption>
        <thead>
          <tr>
            <th scope="col">Cant.</th>
            <th scope="col">Producto</th>
            <th scope="col">Importe</th>
          </tr>
        </thead>
        <tbody>
          {ticket.lines.map((line) => (
            <tr key={line.lineId ?? line.productId}>
              <td>{line.quantity}</td>
              <td>
                {line.name}
                {!ticket.hideOrderOptions && !!line.options?.length && (
                  <small>{line.options.map((o) => o.name).join(" · ")}</small>
                )}
                <small>{bolivianos(line.unitPrice)} c/u</small>
              </td>
              <td>{bolivianos(line.total)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <div className="ticket-total">
        <strong>TOTAL</strong>
        <strong>{bolivianos(ticket.total)}</strong>
      </div>
      <dl>
        <div>
          <dt>Pago</dt>
          <dd>{ticket.paymentMethod}</dd>
        </div>
        {ticket.payments &&
          ticket.payments.length > 1 &&
          ticket.payments.map((p) => (
            <div key={p.group}>
              <dt>{p.method}</dt>
              <dd>{bolivianos(p.amount)}</dd>
            </div>
          ))}
        <div>
          <dt>
            {ticket.payments && ticket.payments.length > 1
              ? "Recibido efectivo"
              : "Recibido"}
          </dt>
          <dd>{bolivianos(ticket.received)}</dd>
        </div>
        <div>
          <dt>Vuelto</dt>
          <dd>{bolivianos(ticket.change)}</dd>
        </div>
      </dl>
      <footer>
        <p className="ticket-text">{style.footer}</p>
        {style.extra && <p className="ticket-text">{style.extra}</p>}
      </footer>
    </article>
  );
}
