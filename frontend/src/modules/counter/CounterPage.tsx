import { ConfigureOrderDialog } from "./ConfigureOrderDialog";
import { FormEvent, useCallback, useEffect, useRef, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import { Printer, Search, Settings, Store, Wallet } from "lucide-react";
import { ApiError } from "../../api/client";
import { Brand } from "../../shared/ui/Brand";
import { Pending, Pager, ErrorNotice } from "../../shared/ui/Feedback";
import { useResource } from "../../shared/hooks/useResource";
import { message } from "../../shared/requestMessage";
import { useAuth } from "../identity";
import {
  counterApi,
  readPending,
  rememberPending,
  rememberTicket,
  lastTicket,
} from "./api";
import {
  BasketLine,
  Checkout,
  CounterBranch,
  CounterContext,
  MenuProduct,
  Modality,
  Quote,
  Receipt,
  PaymentAllocation,
  basketKey,
} from "./types";
import { OrderBasket } from "./OrderBasket";
import { ProductTile } from "./ProductTile";
import { PaymentDialog } from "./PaymentDialog";
import "./counter.css";

function OpenCounter({
  branch,
  opened,
}: {
  branch: CounterBranch;
  opened: () => void;
}) {
  const [amount, setAmount] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const lock = useRef(false);
  const key = useRef(crypto.randomUUID());
  const [submitted, setSubmitted] = useState<string | null>(null);
  async function open(e: FormEvent) {
    e.preventDefault();
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      const value = submitted ?? amount.trim().replace(",", ".");
      setSubmitted(value);
      await counterApi.open(branch.id, key.current, value);
      opened();
    } catch (e) {
      setError(message(e));
      if (e instanceof ApiError && (e.status === 400 || e.status === 409)) {
        key.current = crypto.randomUUID();
        setSubmitted(null);
        opened();
      }
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <form
      onSubmit={(e) => void open(e)}
      className="counter-panel counter-opening"
    >
      <h2>Abrir caja para empezar</h2>
      <p>
        Indica el efectivo que hay al comenzar. No hace falta iniciar sesión
        para atender.
      </p>
      <fieldset disabled={busy} className="counter-fields">
        <legend className="sr-only">Apertura de caja</legend>
        <p className="field-help">
          Cuenta lo que tienes físicamente ahora. Los pagos de hoy anteriores a
          la apertura se incorporan una sola vez.
        </p>
        <label htmlFor="counter-opening">
          Efectivo que hay ahora en la caja (Bs)
        </label>
        <input
          id="counter-opening"
          inputMode="decimal"
          required
          maxLength={13}
          value={amount}
          disabled={submitted !== null}
          onChange={(e) => setAmount(e.target.value)}
          placeholder="Ej.: 100,00"
        />
        <ErrorNotice error={error} />
        <div className="counter-actions">
          <button className="button button-primary">
            {busy ? "Abriendo…" : "Abrir caja"}
          </button>
        </div>
      </fieldset>
    </form>
  );
}

function Recovery({
  pending,
  resolved,
  rejected,
}: {
  pending: Checkout;
  resolved: (r: Receipt) => void;
  rejected: (text: string) => void;
}) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(
    "La conexión no confirmó esta venta. Comprueba la misma operación antes de atender otro pedido.",
  );
  const lock = useRef(false);
  async function check(retry: boolean) {
    if (lock.current) return;
    lock.current = true;
    setBusy(true);
    try {
      resolved(
        await (retry
          ? counterApi.checkout(pending)
          : counterApi.operation(pending.operationId)),
      );
    } catch (e) {
      if (retry && e instanceof ApiError && [400, 409].includes(e.status)) {
        try {
          resolved(await counterApi.operation(pending.operationId));
        } catch (lookup) {
          if (lookup instanceof ApiError && lookup.status === 404)
            rejected(message(e));
          else
            setError(
              "Todavía no pudimos confirmar el estado. Revisa la conexión y vuelve a comprobar.",
            );
        }
      } else
        setError(
          e instanceof ApiError && e.status === 404
            ? "Aún no aparece una venta confirmada. Reintenta esta misma venta; conserva su identificación y no se cobrará dos veces."
            : "No pudimos comprobar la venta. Revisa la conexión e inténtalo de nuevo.",
        );
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <section
      className="counter-panel counter-recovery"
      aria-labelledby="recovery-title"
    >
      <h2 id="recovery-title">Comprobar venta pendiente</h2>
      <p role="status">{error}</p>
      <div className="counter-actions">
        <button
          className="button button-primary"
          disabled={busy}
          onClick={() => void check(false)}
        >
          Comprobar venta
        </button>
        <button
          className="button button-outline"
          disabled={busy}
          onClick={() => void check(true)}
        >
          Reintentar misma venta
        </button>
      </div>
    </section>
  );
}

function CounterWorkspace({
  context,
  refresh,
  pending,
  setPending,
}: {
  context: CounterContext;
  refresh: () => void;
  pending: Checkout | null;
  setPending: (value: Checkout | null) => void;
}) {
  const navigate = useNavigate();
  const branch = context.branch;
  const [search, setSearch] = useState("");
  const [query, setQuery] = useState("");
  const [category, setCategory] = useState("");
  const [page, setPage] = useState(0);
  const [lines, setLines] = useState<BasketLine[]>([]);
  const [modality, setModality] = useState<Modality>("PARA_LLEVAR");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [quote, setQuote] = useState<Quote | null>(null);
  const [configuring, setConfiguring] = useState<{
    product: MenuProduct;
    line?: BasketLine;
  } | null>(null);
  const lock = useRef(false);
  const load = useCallback(
    () => counterApi.menu(branch.id, query, category, modality, page),
    [branch.id, query, category, modality, page],
  );
  const menu = useResource(
    `${branch.id}|${query}|${category}|${modality}|${page}`,
    load,
  );
  function add(product: MenuProduct) {
    if (busy || pending) return;
    setError("");
    if (product.pricing?.variable || product.options?.length) {
      setConfiguring({ product });
      return;
    }
    setLines((current) => {
      const existing = current.find(
        (l) =>
          l.product.id === product.id &&
          !l.optionIds?.length &&
          l.count < 99 &&
          l.product.pricing?.revision === product.pricing?.revision &&
          l.product.choices?.revision === product.choices?.revision,
      );
      if (existing)
        return current.map((l) =>
          basketKey(l) === basketKey(existing)
            ? { ...l, count: Math.min(99, l.count + 1) }
            : l,
        );
      if (current.length >= 50) {
        setError("El pedido admite hasta 50 productos diferentes.");
        return current;
      }
      return [
        ...current,
        { product, count: 1, lineId: crypto.randomUUID(), optionIds: [] },
      ];
    });
  }
  function success(receipt: Receipt) {
    rememberPending(null);
    setPending(null);
    rememberTicket(receipt.operationId);
    navigate(`/ticket/${receipt.operationId}?imprimir=1`, {
      state: { receipt },
    });
  }
  async function editLine(id: string) {
    const line = lines.find((l) => basketKey(l) === id);
    if (!line || busy || pending) return;
    setBusy(true);
    setError("");
    try {
      const product = await counterApi.product(
        branch.id,
        line.product.id,
        modality,
      );
      if (!product.available) {
        setError(
          product.unavailableReason ?? "Este producto ya no está disponible.",
        );
        return;
      }
      setConfiguring({ line, product });
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  }
  async function finalize() {
    if (lock.current || pending || !context.turn) return;
    lock.current = true;
    setBusy(true);
    setError("");
    try {
      setQuote(await counterApi.quote(branch.id, modality, lines));
    } catch (e) {
      setError(message(e));
      menu.reload();
    } finally {
      lock.current = false;
      setBusy(false);
    }
  }
  async function confirm(payments: PaymentAllocation[]) {
    if (lock.current || !quote || !context.turn || pending) return;
    lock.current = true;
    setBusy(true);
    setError("");
    const body: Checkout = {
      operationId: crypto.randomUUID(),
      branchId: branch.id,
      turnId: context.turn.id,
      modality,
      lines: quote.lines.map((l) => ({
        productId: l.productId,
        quantity: l.quantity,
        unitPrice: l.unitPrice,
        recipeId: l.recipeId,
        lineId: l.lineId,
        optionIds: l.options?.map((option) => option.id) ?? [],
        pricingRevision: l.pricingRevision,
        optionRevision: l.optionRevision,
        inventoryRevision: l.inventoryRevision,
      })),
      payments,
    };
    try {
      if (!rememberPending(body)) {
        setError(
          "Este navegador no permite guardar la operación pendiente. Habilita el almacenamiento de la página antes de cobrar.",
        );
        return;
      }
      setPending(body);
      success(await counterApi.checkout(body));
    } catch (e) {
      try {
        success(await counterApi.operation(body.operationId));
      } catch (lookup) {
        if (
          lookup instanceof ApiError &&
          lookup.status === 404 &&
          e instanceof ApiError &&
          [400, 409].includes(e.status)
        ) {
          rememberPending(null);
          setPending(null);
          setError(message(e));
          menu.reload();
          refresh();
        }
      }
    } finally {
      setQuote(null);
      lock.current = false;
      setBusy(false);
    }
  }
  return (
    <>
      {pending && (
        <Recovery
          pending={pending}
          resolved={success}
          rejected={(text) => {
            rememberPending(null);
            setPending(null);
            setError(text);
            menu.reload();
            refresh();
          }}
        />
      )}
      <ErrorNotice error={error} />
      {!context.turn && !pending && (
        <OpenCounter branch={branch} opened={refresh} />
      )}
      <Link
        className="button button-outline"
        to={`/pedidos-del-dia?sucursal=${branch.id}`}
      >
        Ver pedidos de hoy
      </Link>
      <div className="counter-workspace" aria-busy={busy}>
        <section aria-label="Productos para el pedido">
          <form
            className="counter-search"
            role="search"
            onSubmit={(e) => {
              e.preventDefault();
              setQuery(search);
              setPage(0);
            }}
          >
            <div>
              <label htmlFor="counter-search">¿Qué va a llevar?</label>
              <input
                id="counter-search"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                maxLength={100}
                placeholder="Buscar pollo, bebida…"
              />
            </div>
            <button className="button button-outline">
              <Search aria-hidden="true" />
              <span>Buscar</span>
            </button>
          </form>
          {menu.data && (
            <div className="counter-categories" aria-label="Categorías">
              <button
                aria-pressed={!category}
                onClick={() => {
                  setCategory("");
                  setPage(0);
                }}
              >
                Todos
              </button>
              {menu.data.categories.map((c) => (
                <button
                  key={c}
                  aria-pressed={category === c}
                  onClick={() => {
                    setCategory(c);
                    setPage(0);
                  }}
                >
                  {c}
                </button>
              ))}
            </div>
          )}
          {!menu.data ? (
            <Pending error={menu.error} retry={menu.reload} />
          ) : (
            <>
              {menu.data.items.length === 0 ? (
                <div className="counter-panel counter-empty">
                  <h2>
                    {query || category
                      ? "No encontramos esos productos"
                      : "El menú aún no está preparado"}
                  </h2>
                  <p>
                    {query || category
                      ? "Prueba otra búsqueda o elige Todos."
                      : "Entra a Administración para agregar productos, precios, recetas y sus fotos."}
                  </p>
                  <Link className="button button-outline" to="/inicio">
                    Administrar productos
                  </Link>
                </div>
              ) : (
                <div className="counter-products">
                  {menu.data.items.map((p) => (
                    <ProductTile
                      key={`${p.id}|${p.imageUrl}`}
                      product={p}
                      add={() => add(p)}
                      disabled={busy || !!pending}
                    />
                  ))}
                </div>
              )}
              <Pager
                page={page}
                count={menu.data.items.length}
                size={24}
                total={menu.data.total}
                change={setPage}
              />
            </>
          )}
        </section>
        <OrderBasket
          lines={lines}
          modality={modality}
          busy={busy || !!pending}
          onModality={setModality}
          onCount={(id, count) =>
            setLines((current) =>
              current.flatMap((l) =>
                basketKey(l) === id
                  ? count > 0
                    ? [{ ...l, count }]
                    : []
                  : [l],
              ),
            )
          }
          onFinish={() => void finalize()}
          finishLabel="Finalizar pedido e imprimir"
          finishDisabled={!context.turn}
          onEdit={(id) => void editLine(id)}
          onOption={(id, optionId) =>
            setLines((current) =>
              current.map((line) => {
                if (basketKey(line) !== id) return line;
                const selected = line.optionIds ?? [];
                const option = line.product.options?.find(
                  (op) => op.id === optionId,
                );
                const next = selected.includes(optionId)
                  ? selected.filter((op) => op !== optionId)
                  : [
                      ...selected.filter(
                        (existing) =>
                          !option?.exclusiveGroup ||
                          line.product.options?.find((op) => op.id === existing)
                            ?.exclusiveGroup !== option.exclusiveGroup,
                      ),
                      optionId,
                    ];
                return { ...line, optionIds: next };
              }),
            )
          }
          onSplit={(id) =>
            setLines((current) => {
              if (current.length >= 50) return current;
              const source = current.find((l) => basketKey(l) === id);
              if (!source || source.count <= 1) return current;
              return [
                ...current.map((l) =>
                  basketKey(l) === id ? { ...l, count: l.count - 1 } : l,
                ),
                { ...source, lineId: crypto.randomUUID(), count: 1 },
              ];
            })
          }
        />
      </div>
      {configuring && (
        <ConfigureOrderDialog
          product={configuring.product}
          line={configuring.line}
          close={() => setConfiguring(null)}
          save={(optionIds, price) => {
            if (!configuring.line && lines.length >= 50) {
              setError("El pedido admite hasta 50 preparaciones.");
              setConfiguring(null);
              return;
            }
            const updated: BasketLine = {
              product: { ...configuring.product, price },
              count: configuring.line?.count ?? 1,
              lineId: configuring.line?.lineId ?? crypto.randomUUID(),
              optionIds,
            };
            setLines((current) =>
              configuring.line
                ? current.map((l) =>
                    basketKey(l) === basketKey(configuring.line!) ? updated : l,
                  )
                : [...current, updated],
            );
            setConfiguring(null);
          }}
        />
      )}
      {quote && (
        <PaymentDialog
          quote={quote}
          methods={context.paymentMethods}
          busy={busy}
          error={error}
          close={() => setQuote(null)}
          confirm={(payments) => void confirm(payments)}
        />
      )}
    </>
  );
}

export function CounterPage() {
  const auth = useAuth();
  const [params, setParams] = useSearchParams();
  const selected = params.get("sucursal") ?? "";
  const [pending, setPending] = useState<Checkout | null>(readPending);
  const loadBranches = useCallback(() => counterApi.branches(), []);
  const branches = useResource("branches", loadBranches);
  const load = useCallback(
    () => (selected ? counterApi.context(selected) : Promise.resolve(null)),
    [selected],
  );
  const context = useResource(selected, load, true);
  useEffect(() => {
    if (!selected && (pending || branches.data?.length === 1))
      setParams(
        { sucursal: pending?.branchId ?? branches.data![0].id },
        { replace: true },
      );
  }, [branches.data, selected, setParams, pending]);
  const recentTicket = lastTicket();
  return (
    <div className="counter-shell">
      <a className="skip-link" href="#main">
        Ir al pedido
      </a>
      <header className="counter-header">
        <Brand compact />
        <div className="counter-header-actions">
          <Link
            className="button button-quiet"
            to={selected ? `/cerrar-caja?sucursal=${selected}` : "/cerrar-caja"}
          >
            <Wallet aria-hidden="true" />
            Cerrar caja
          </Link>
          <Link
            className="button button-outline"
            to={auth.session ? "/inicio" : "/entrar"}
          >
            <Settings aria-hidden="true" />
            Administración
          </Link>
        </div>
      </header>
      <main id="main" className="counter-main">
        <div className="counter-title">
          <div>
            <span className="eyebrow">MOSTRADOR</span>
            <h1>Nuevo pedido</h1>
            <p className="muted">
              {context.data?.branch.name ??
                "Elige tu local y empieza a atender."}
            </p>
          </div>
          <div className="counter-header-actions">
            {context.data?.turn && (
              <span className="counter-live">
                Caja abierta · Atención sin usuario
              </span>
            )}
            {recentTicket && (
              <Link
                className="button button-quiet"
                to={`/ticket/${recentTicket}`}
              >
                <Printer aria-hidden="true" />
                Último ticket
              </Link>
            )}
          </div>
        </div>
        {!branches.data ? (
          <Pending error={branches.error} retry={branches.reload} />
        ) : !selected ? (
          <section className="counter-panel">
            <h2>¿En qué local estás atendiendo?</h2>
            {branches.data.length === 0 ? (
              <p>
                La administración debe preparar una sucursal activa para
                empezar.
              </p>
            ) : (
              <div className="counter-actions">
                {branches.data.map((b) => (
                  <button
                    key={b.id}
                    className="button button-outline"
                    onClick={() => setParams({ sucursal: b.id })}
                  >
                    <Store aria-hidden="true" />
                    {b.name}
                  </button>
                ))}
              </div>
            )}
          </section>
        ) : !context.data ? (
          <>
            <Pending error={context.error} retry={context.reload} />
            {context.error && (
              <Link className="button button-outline" to="/">
                Elegir local
              </Link>
            )}
          </>
        ) : (
          <CounterWorkspace
            key={selected}
            context={context.data}
            refresh={context.reload}
            pending={pending}
            setPending={setPending}
          />
        )}
      </main>
    </div>
  );
}
