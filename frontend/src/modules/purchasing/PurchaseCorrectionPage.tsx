import { Combobox } from "../../shared/ui/Combobox";
import { businessToday, displayDate } from "../../shared/periods";
import { useCallback, useState } from "react";
import { Link, useParams } from "react-router-dom";
import client from "../../api/client";
import { WorkPage } from "../../shared/ui/WorkPage";
import { RecordedAction } from "../../shared/ui/RecordedAction";
import { Pending, ErrorNotice } from "../../shared/ui/Feedback";
import { useResource } from "../../shared/hooks/useResource";
import { bolivianos, displayQuantity } from "../../shared/exact";
import "./purchasing.css";
interface Line {
  addsInventory?: boolean;
  id: string;
  name: string;
  unit: string;
  originalQuantity: string;
  remainingQuantity: string;
  available: string;
  originalTotal: string;
  currentTotal: string;
  referenceTotal: string;
}
interface Correction {
  id: string;
  kind: string;
  name: string;
  quantity: string;
  invoiceChange: string;
  inventoryChange: string;
  resultChange: string | null;
  costKnown: boolean;
  reason: string;
  reference: string | null;
  date: string;
}
interface Detail {
  id: string;
  originalTotal: string;
  currentTotal: string;
  paid: string;
  pending: string;
  credit: string;
  lines: Line[];
  history: Correction[];
}
function Correction({
  branch,
  user,
  id,
}: {
  branch: string;
  user: string;
  id: string;
}) {
  const base = `/api/v1/purchasing/${branch}/corrections`;
  const [kind, setKind] = useState("DEVOLUCION"),
    [lineId, setLine] = useState(""),
    [quantity, setQuantity] = useState(""),
    [total, setTotal] = useState(""),
    [stock, setStock] = useState(""),
    [reason, setReason] = useState(""),
    [reference, setReference] = useState("");
  const load = useCallback(
    async () => (await client.get<Detail>(`${base}/${id}`)).data,
    [base, id],
  );
  const r = useResource(`${branch}|${id}`, load, true);
  if (!r.data) return <Pending error={r.error} retry={r.reload} />;
  const data = r.data,
    line = data.lines.find((x) => x.id === lineId);
  const decimal = (s: string) => s.trim().replace(",", ".");
  return (
    <>
      <ErrorNotice error={r.error ?? ""} />
      {r.error && (
        <button className="button button-outline" onClick={r.reload}>
          Actualizar datos
        </button>
      )}
      <Link to={`/compras/${id}`}>Ver comprobante original</Link>
      <section className="purchase-card">
        <h2>Saldo de la compra #{id}</h2>
        <p>
          Original: {bolivianos(data.originalTotal)} · Importe vigente:{" "}
          <strong>{bolivianos(data.currentTotal)}</strong>
        </p>
        <p>
          Pagos netos: {bolivianos(data.paid)} · Por pagar:{" "}
          {bolivianos(data.pending)} · A favor del negocio:{" "}
          {bolivianos(data.credit)}
        </p>
        <Link className="button button-outline" to="/pagos/correcciones">
          Pagos y dinero recuperado de la compra
        </Link>
      </section>
      <p>
        El original se conserva. Registra cada producto corregido por separado y
        explica el motivo. No uses una corrección de compra para una pérdida o
        un error de conteo posterior a la recepción.
      </p>
      <RecordedAction
        storageKey={`spiedo:compra-correccion:${user}:${branch}:${id}`}
        endpoint={`${base}/${id}`}
        recovery={`${base}/operations`}
        ready={!!line}
        input={{
          kind,
          lineId,
          quantity: kind === "DEVOLUCION" ? decimal(quantity) : null,
          fullLineTotal: kind === "PRECIO" ? decimal(total) : null,
          remainingInStock:
            kind === "PRECIO"
              ? line?.addsInventory === false
                ? "0"
                : decimal(stock)
              : null,
          reason,
          reference: reference.trim() || null,
        }}
        saved={() => {
          r.reload();
          setQuantity("");
          setTotal("");
          setStock("");
          setReason("");
          setReference("");
        }}
        review={
          <>
            <p>
              <strong>
                {kind === "DEVOLUCION"
                  ? "Devolución o cantidad de más registrada"
                  : "Corrección del importe"}
              </strong>{" "}
              · {line?.name}
            </p>
            {kind === "DEVOLUCION" ? (
              <p>
                Se corregirán {quantity} {line?.unit} de esta compra.
                {line?.addsInventory === false
                  ? " Esta llegada no sumó stock y no lo descontará."
                  : " Se descontarán del inventario."}{" "}
                No se devuelve dinero automáticamente.
              </p>
            ) : (
              <>
                <p>
                  Importe correcto de la línea original completa:{" "}
                  {bolivianos(decimal(total))}.{" "}
                  {line?.addsInventory === false
                    ? "Esta llegada no incorporó existencias."
                    : `De esta compra quedan físicamente ${stock} ${line?.unit}.`}
                </p>
                <p>
                  La corrección actualiza el importe pendiente o a favor. El
                  resumen de dinero cambia únicamente cuando se registra un pago
                  o una recuperación.
                </p>
              </>
            )}
            <p>
              {reason} · {reference}
            </p>
          </>
        }
      >
        <legend>
          <h2>Registrar corrección</h2>
        </legend>
        <div className="field">
          <label htmlFor="purchase-correction-kind">
            ¿Qué necesitas corregir?
          </label>
          <select
            id="purchase-correction-kind"
            value={kind}
            onChange={(e) => setKind(e.target.value)}
          >
            <option value="DEVOLUCION">
              Devolver productos o quitar una cantidad registrada de más
            </option>
            <option value="PRECIO">
              Corregir el importe, sin cambiar cantidades
            </option>
          </select>
        </div>
        <div className="field">
          <label htmlFor="purchase-correction-line">
            Producto de esta compra
          </label>
          <Combobox
            id="purchase-correction-line"
            required
            value={lineId}
            onChange={setLine}
            placeholder="Elige un producto"
            options={data.lines
              .filter((item) => !/^0(?:\.0+)?$/.test(item.remainingQuantity))
              .map((item) => ({
                value: item.id,
                label: `${item.name} · quedan ${displayQuantity(item.remainingQuantity)} ${item.unit} de la compra`,
              }))}
          />
        </div>
        {line && (
          <p>
            Compra original: {displayQuantity(line.originalQuantity)}{" "}
            {line.unit} por {bolivianos(line.originalTotal)}. Importe vigente de
            lo no devuelto: {bolivianos(line.currentTotal)}.{" "}
            {line.addsInventory === false
              ? "Esta llegada no incorporó existencias."
              : `Existencias disponibles ahora: ${displayQuantity(line.available)} ${line.unit}.`}
          </p>
        )}
        {kind === "DEVOLUCION" ? (
          <div className="field">
            <label htmlFor="purchase-return-quantity">
              Cantidad que se resta ({line?.unit ?? "unidad base"})
            </label>
            <input
              id="purchase-return-quantity"
              required
              inputMode="decimal"
              maxLength={23}
              value={quantity}
              onChange={(e) => setQuantity(e.target.value)}
            />
            <p>
              Usa la unidad del inventario, no el número de cajas. Si anotaste
              12 botellas y llegaron 10, corrige 2. Si faltaron unidades por
              registrar, anota una llegada adicional con referencia a esta
              compra.
            </p>
          </div>
        ) : (
          <>
            <div className="field">
              <label htmlFor="purchase-correct-total">
                Importe correcto de toda la línea original (Bs)
              </label>
              <input
                id="purchase-correct-total"
                required
                inputMode="decimal"
                maxLength={13}
                value={total}
                onChange={(e) => setTotal(e.target.value)}
              />
              <p>
                Es el importe total correcto antes de devoluciones, para las{" "}
                {line ? displayQuantity(line.originalQuantity) : "…"} unidades
                originales. El sistema calcula lo que corresponde a las no
                devueltas.
              </p>
            </div>
            {line?.addsInventory !== false && (
              <div className="field">
                <label htmlFor="purchase-still-stock">
                  ¿Cuántas unidades de esta compra siguen físicamente en
                  inventario?
                </label>
                <input
                  id="purchase-still-stock"
                  required
                  inputMode="decimal"
                  maxLength={23}
                  value={stock}
                  onChange={(e) => setStock(e.target.value)}
                />
                <p>
                  Confirma esta cantidad con tu conteo. Los productos vendidos,
                  cocinados, perdidos o ya devueltos no se incluyen. Si ya
                  usaste todo, escribe 0.
                </p>
              </div>
            )}
          </>
        )}
        <div className="field">
          <label htmlFor="purchase-correction-reason">
            Motivo de la corrección
          </label>
          <textarea
            id="purchase-correction-reason"
            required
            maxLength={500}
            value={reason}
            onChange={(e) => setReason(e.target.value)}
          />
        </div>
        <div className="field">
          <label htmlFor="purchase-correction-ref">
            Comprobante o referencia (opcional)
          </label>
          <input
            id="purchase-correction-ref"
            maxLength={250}
            value={reference}
            onChange={(e) => setReference(e.target.value)}
          />
        </div>
      </RecordedAction>
      <section>
        <h2>Historial de correcciones</h2>
        {data.history.length === 0 ? (
          <p>Aún no hay correcciones.</p>
        ) : (
          data.history.map((x) => (
            <article className="purchase-card" key={x.id}>
              <h3>
                {x.kind === "DEVOLUCION"
                  ? "Devolución / cantidad corregida"
                  : "Importe corregido"}{" "}
                · {x.name}
              </h3>
              <p>
                {displayDate(businessToday(new Date(x.date)))} · Documento #
                {x.id}
              </p>
              <p>
                Variación de la compra: {bolivianos(x.invoiceChange)} ·
                Variación del valor del inventario:{" "}
                {bolivianos(x.inventoryChange)}
              </p>
              <p>
                Efecto en costos del día:{" "}
                {x.resultChange === null
                  ? "Pendiente de costo"
                  : bolivianos(x.resultChange)}
                . Un valor negativo reduce los costos.
              </p>
              <p>
                {x.reason}
                {x.reference ? ` · ${x.reference}` : ""}
              </p>
            </article>
          ))
        )}
      </section>
    </>
  );
}
export function PurchaseCorrectionPage() {
  const { id = "" } = useParams();
  return (
    <WorkPage
      title="Corregir compra o registrar devolución"
      permissions={[
        "RECIBIR_COMPRA",
        "AJUSTAR_INVENTARIO",
        "VER_COSTOS_REALES",
      ]}
    >
      {(branch, user) => (
        <Correction
          key={`${branch}|${id}`}
          branch={branch}
          user={user}
          id={id}
        />
      )}
    </WorkPage>
  );
}
