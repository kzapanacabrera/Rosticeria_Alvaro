import { pdfDocument, imageData } from "../../shared/pdf";
import { bolivianos } from "../../shared/exact";
export interface MenuItem {
  id: string;
  name: string;
  description: string | null;
  category: string;
  price: string;
  variable?: boolean;
  minimum?: string | null;
  maximum?: string | null;
}
export interface PrintedMenu {
  businessName: string;
  branchName: string;
  address: string;
  phone: string | null;
  generatedAt: string;
  items: MenuItem[];
}
export const menuPrice = (item: MenuItem) =>
  item.variable && item.minimum && item.maximum
    ? `${bolivianos(item.minimum)} – ${bolivianos(item.maximum)}`
    : bolivianos(item.price);
export const shortDescription = (v: string | null) =>
  (v ?? "").replace(/\s+/g, " ").trim().slice(0, 160);
export async function menuPdf(menu: PrintedMenu, save = true) {
  const doc = await pdfDocument();
  const [logo, photo] = await Promise.all([
    imageData("/brand/alvaro-logo.png"),
    imageData("/brand/pollo-spiedo.png"),
  ]);
  const date = new Intl.DateTimeFormat("es-BO", {
    dateStyle: "short",
    timeStyle: "short",
    timeZone: "America/La_Paz",
  }).format(new Date(menu.generatedAt));
  doc.setProperties({
    title: `Menú · ${menu.businessName}`,
    subject: `Precios vigentes al ${date}`,
    creator: "Alvaro Rosticería",
  });
  let col = 0,
    y = 77;
  function page() {
    doc.setFillColor(22, 22, 21);
    doc.rect(0, 0, 210, 297, "F");
    doc.setDrawColor(239, 196, 47);
    doc.setLineWidth(0.6);
    doc.rect(6, 6, 198, 285);
    doc.addImage(logo, "PNG", 88, 10, 33, 33);
    doc.addImage(photo, "PNG", 140, 11, 55, 31);
    doc.setTextColor(251, 246, 231);
    doc.setFontSize(24);
    doc.text("NUESTRO MENÚ", 105, 55, { align: "center" });
    doc.setTextColor(240, 198, 52);
    doc.setFontSize(9);
    doc.text(`${menu.businessName} · ${menu.branchName}`, 105, 63, {
      align: "center",
      maxWidth: 178,
    });
    doc.setFontSize(8);
    doc.setTextColor(235, 224, 193);
    const contact = [menu.address, menu.phone ? `Tel. ${menu.phone}` : null]
      .filter(Boolean)
      .join(" · ");
    doc.text(doc.splitTextToSize(contact, 172), 105, 272, { align: "center" });
    doc.setFontSize(6.5);
    doc.text(
      `Precios en bolivianos · Actualizado ${date} · ${doc.getNumberOfPages()}`,
      105,
      288,
      { align: "center" },
    );
    col = 0;
    y = 77;
  }
  page();
  const x = () => (col === 0 ? 15 : 112);
  function next() {
    if (col === 0) {
      col = 1;
      y = 77;
    } else {
      doc.addPage();
      page();
    }
  }
  function category(name: string) {
    doc.setFontSize(11);
    const ls = doc.splitTextToSize(
      name.toLocaleUpperCase("es"),
      81,
    ) as string[];
    const h = ls.length * 5 + 7;
    if (y + h > 263) next();
    doc.setFillColor(175, 37, 23);
    doc.rect(x(), y - 4, 83, h - 2, "F");
    doc.setTextColor(255, 213, 55);
    doc.text(ls, x() + 3, y + 1);
    y += h;
  }
  // Balance a short menu across both columns while retaining all items.
  const categoryHeight = (name: string) => {
    doc.setFontSize(11);
    return (
      (doc.splitTextToSize(name.toLocaleUpperCase("es"), 81) as string[])
        .length *
        5 +
      7
    );
  };
  const heights = menu.items.map((item) => {
    doc.setFontSize(10);
    const names = doc.splitTextToSize(
      item.name,
      item.variable ? 81 : 60,
    ) as string[];
    doc.setFontSize(8);
    const description = shortDescription(item.description);
    return (
      names.length * 5 +
      (item.variable ? 5 : 0) +
      (description
        ? (doc.splitTextToSize(description, 81) as string[]).length * 4
        : 0) +
      6
    );
  });
  const prefix = [0];
  menu.items.forEach((item, i) =>
    prefix.push(
      prefix[i] +
        heights[i] +
        (i === 0 || menu.items[i - 1].category !== item.category
          ? categoryHeight(item.category)
          : 0),
    ),
  );
  let split = -1,
    best = Infinity;
  for (let i = 1; i < menu.items.length; i++) {
    const left = prefix[i],
      right =
        prefix[menu.items.length] -
        prefix[i] +
        (menu.items[i - 1].category === menu.items[i].category
          ? categoryHeight(menu.items[i].category)
          : 0);
    if (left <= 186 && right <= 186 && Math.abs(left - right) < best) {
      split = i;
      best = Math.abs(left - right);
    }
  }
  let group = "";
  for (const [index, item] of menu.items.entries()) {
    if (index === split) {
      next();
      group = "";
    }

    if (group !== item.category) {
      group = item.category;
      category(group);
    }
    doc.setFontSize(10);
    const name = doc.splitTextToSize(
      item.name,
      item.variable ? 81 : 60,
    ) as string[];
    doc.setFontSize(8);
    const desc = doc.splitTextToSize(
      shortDescription(item.description),
      81,
    ) as string[];
    const h =
      name.length * 5 +
      (item.variable ? 5 : 0) +
      (shortDescription(item.description) ? desc.length * 4 : 0) +
      6;
    if (y + h > 263) {
      next();
      category(group);
    }
    doc.setFontSize(10);
    doc.setTextColor(255, 244, 214);
    doc.text(name, x(), y);
    doc.setTextColor(255, 212, 49);
    doc.setFontSize(10);
    if (item.variable) {
      y += name.length * 5;
      doc.setFontSize(8);
      doc.text(menuPrice(item), x() + 83, y, { align: "right" });
      y += 5;
    } else {
      doc.text(menuPrice(item), x() + 83, y, { align: "right" });
      y += name.length * 5;
    }
    doc.setFontSize(8);
    doc.setTextColor(213, 209, 197);
    if (shortDescription(item.description)) {
      doc.text(desc, x(), y);
      y += desc.length * 4;
    }
    y += 6;
  }
  if (save) await doc.save("menu-alvaro.pdf", { returnPromise: true });
  return doc;
}
