import { useCallback, useEffect, useState } from "react";
import client from "../../api/client";
import { WorkPage } from "../../shared/ui/WorkPage";
import { Pending } from "../../shared/ui/Feedback";
import { useResource } from "../../shared/hooks/useResource";
import { PdfButton } from "../../shared/ui/PdfButton";
import { menuPrice } from "./menu";
import { PrintedMenu, menuPdf, shortDescription } from "./menu";
import "./menu.css";
function Menu({ branch }: { branch: string }) {
  const load = useCallback(
    async () =>
      (await client.get<PrintedMenu>(`/api/v1/catalog/${branch}/printed-menu`))
        .data,
    [branch],
  );
  const r = useResource(branch, load);
  const reload = r.reload;
  const [printing, setPrinting] = useState(false);
  const printable = r.data,
    printError = r.error;
  useEffect(() => {
    if (!printing || (!printable && !printError)) return;
    const frame = requestAnimationFrame(() => {
      if (printable?.items.length) window.print();
      setPrinting(false);
    });
    return () => cancelAnimationFrame(frame);
  }, [printing, printable, printError]);
  useEffect(() => {
    const update = () => reload();
    window.addEventListener("focus", update);
    return () => window.removeEventListener("focus", update);
  }, [reload]);
  if (!r.data) return <Pending error={r.error} retry={r.reload} />;
  const menu = r.data;
  const groups = new Map<string, typeof menu.items>();
  for (const item of menu.items) {
    groups.set(item.category, [...(groups.get(item.category) ?? []), item]);
  }
  return (
    <>
      <p>
        Tu carta toma los productos publicados y sus precios actuales. Actualiza
        y vuelve a imprimir las copias en papel cuando cambies el catálogo.
      </p>
      <div className="print-actions">
        <button className="button button-outline" onClick={r.reload}>
          Actualizar menú
        </button>
        <PdfButton
          disabled={!menu.items.length}
          label="Descargar menú PDF"
          download={async () => {
            const fresh = await load();
            if (!fresh.items.length)
              throw new Error(
                "Publica al menos un producto con precio para imprimir el menú.",
              );
            await menuPdf(fresh);
            r.reload();
          }}
        />
        <button
          disabled={!menu.items.length || printing}
          className="button button-primary"
          onClick={() => {
            setPrinting(true);
            reload();
          }}
        >
          Imprimir menú
        </button>
        <a
          className="button button-quiet"
          href="/brand/alvaro-logo.png"
          download="alvaro-logo.png"
        >
          Descargar logo
        </a>
      </div>
      {!menu.items.length ? (
        <p className="notice">
          Publica tus productos con un precio y su receta o vínculo de
          inventario para preparar el menú.
        </p>
      ) : (
        <article className="restaurant-menu" aria-label="Menú para clientes">
          <header>
            <img
              className="restaurant-logo"
              src="/brand/alvaro-logo.png"
              alt="Alvaro Rosticería"
            />
            <img
              className="restaurant-chicken"
              src="/brand/pollo-spiedo.png"
              alt=""
            />
            <p>{menu.businessName}</p>
            <h2>NUESTRO MENÚ</h2>
            <span>{menu.branchName}</span>
          </header>
          <div className="menu-columns">
            {[...groups].map(([category, items]) => (
              <section key={category}>
                <h3>{category}</h3>
                {items.map((item) => (
                  <div className="menu-item" key={item.id}>
                    <div>
                      <h4>{item.name}</h4>
                      {item.description && (
                        <p>{shortDescription(item.description)}</p>
                      )}
                    </div>
                    <strong>{menuPrice(item)}</strong>
                  </div>
                ))}
              </section>
            ))}
          </div>
          <footer>
            <p>
              {menu.address}
              {menu.phone && ` · Tel. ${menu.phone}`}
            </p>
            <small>
              Precios en bolivianos · Actualizado{" "}
              {new Intl.DateTimeFormat("es-BO", {
                dateStyle: "short",
                timeStyle: "short",
                timeZone: "America/La_Paz",
              }).format(new Date(menu.generatedAt))}
            </small>
          </footer>
        </article>
      )}
    </>
  );
}
export function MenuPage() {
  return (
    <WorkPage title="Menú para clientes" permissions={["GESTIONAR_PRECIOS"]}>
      {(branch) => <Menu key={branch} branch={branch} />}
    </WorkPage>
  );
}
