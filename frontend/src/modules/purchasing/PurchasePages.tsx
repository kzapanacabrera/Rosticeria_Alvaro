import { useCallback, useState } from "react";
import { Link, useParams } from "react-router-dom";
import client from "../../api/client";
import { useResource } from "../../shared/hooks/useResource";
import { Pager, Pending } from "../../shared/ui/Feedback";
import { bolivianos } from "../../shared/exact";
import { usePurchaseScope } from "./PurchaseLayout";
import { path } from "./api";
import { PurchasePage, PurchaseReceipt } from "./types";
import { displayQuantity } from "./exact";

const date = (value: string) => value.split("-").reverse().join("/");
export function PurchasesPage() {
  const { branch } = usePurchaseScope();
  const [page, setPage] = useState(0);
  const load = useCallback(
    async () =>
      (await client.get<PurchasePage>(path(branch), { params: { page } })).data,
    [branch, page],
  );
  const { data, error, reload } = useResource(`${branch}|${page}`, load);
  return (
    <>
      <div className="purchase-heading">
        <div>
          <h1>Compras de insumos</h1>
          <p className="muted">
            Registra lo que llega. Los ingredientes con control de existencias
            se suman al confirmar; el dinero se resta cuando registras el pago.
          </p>
        </div>
        <Link className="button button-primary" to="/compras/nueva">
          Registrar llegada
        </Link>
      </div>
      {!data ? (
        <Pending error={error} retry={reload} />
      ) : (
        <>
          {data.items.length === 0 && (
            <p role="status" className="notice">
              Todavía no hay compras recibidas en este local.
            </p>
          )}
          <div className="purchase-list">
            {data.items.map((p) => (
              <article key={p.id} className="purchase-card">
                <h2>Compra #{p.id}</h2>
                <p>
                  {date(p.date)} ·{" "}
                  {p.document.startsWith("INTERNO-")
                    ? "Sin comprobante"
                    : p.document}
                </p>
                <p className="purchase-total">{bolivianos(p.total)}</p>
                <Link className="button button-outline" to={`/compras/${p.id}`}>
                  Ver compra
                </Link>
              </article>
            ))}
          </div>
          <Pager
            page={page}
            count={data.items.length}
            size={24}
            total={data.total}
            change={setPage}
          />
        </>
      )}
    </>
  );
}
export function PurchaseDetailPage() {
  const { branch } = usePurchaseScope();
  const { id = "" } = useParams();
  const load = useCallback(
    async () =>
      (await client.get<PurchaseReceipt>(`${path(branch)}/${id}`)).data,
    [branch, id],
  );
  const { data, error, reload } = useResource(`${branch}|${id}`, load);
  if (!data) return <Pending error={error} retry={reload} />;
  return (
    <>
      <h1>Compra recibida</h1>
      <Link className="button button-outline" to={`/compras/${id}/corregir`}>
        Ver saldo, corregir compra o devolver
      </Link>
      <p role="status" className="notice notice-success">
        La llegada ya está registrada. Cada línea indica si se sumó al
        inventario. Abrirla otra vez no duplica cantidades ni pagos.
      </p>
      <div className="purchase-card">
        <h2>Compra #{data.id}</h2>
        <p>
          {date(data.date)} ·{" "}
          {data.document.startsWith("INTERNO-")
            ? "Referencia interna (sin comprobante)"
            : data.document}
        </p>
        {data.notes && <p>{data.notes}</p>}
        <div className="purchase-list">
          {data.lines.map((l) => (
            <article className="received-line" key={l.id}>
              <h3>{l.name}</h3>
              <p>
                {displayQuantity(l.quantity)} × {l.presentation}
              </p>
              <p>
                {l.addsInventory === false ? "Se registraron" : "Entraron"}{" "}
                <strong>
                  {displayQuantity(l.baseQuantity)} {l.unit}
                </strong>{" "}
                {l.addsInventory === false
                  ? "sin modificar existencias."
                  : "al inventario."}
              </p>
              <p>
                Total: <strong>{bolivianos(l.total)}</strong>
              </p>
            </article>
          ))}
        </div>
        <p className="purchase-total">
          Total de la compra: {bolivianos(data.total)}
        </p>
        <p>
          Los pagos se registran por separado. El resumen resta el dinero en la
          fecha de cada pago, no al recibir la compra.
        </p>
        <Link className="button button-outline" to="/pagos">
          Revisar pagos de la compra
        </Link>
      </div>
      <div className="purchase-actions">
        <Link className="button button-primary" to="/inventario">
          Ver inventario actualizado
        </Link>
        <Link className="button button-outline" to="/compras/nueva">
          Registrar otra llegada
        </Link>
      </div>
    </>
  );
}
