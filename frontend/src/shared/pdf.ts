import { bolivianos } from "./exact";
let font: Promise<string> | undefined;
function base64(bytes: Uint8Array) {
  let s = "";
  for (let i = 0; i < bytes.length; i += 8192)
    s += String.fromCharCode(...bytes.subarray(i, i + 8192));
  return btoa(s);
}
export async function pdfDocument() {
  const { jsPDF } = await import("jspdf");
  const doc = new jsPDF({
    unit: "mm",
    format: "a4",
    putOnlyUsedFonts: true,
    compress: true,
  });
  font ??= fetch("/fonts/NotoSans-Regular.ttf")
    .then(async (r) => {
      if (!r.ok) throw new Error("No se pudo cargar la tipografía del PDF.");
      return base64(new Uint8Array(await r.arrayBuffer()));
    })
    .catch((e) => {
      font = undefined;
      throw e;
    });
  doc.addFileToVFS("NotoSans.ttf", await font);
  doc.addFont("NotoSans.ttf", "NotoSans", "normal");
  doc.setFont("NotoSans");
  return doc;
}
export async function imageData(url: string) {
  const r = await fetch(url);
  if (!r.ok) throw new Error("No se pudo cargar una imagen del documento.");
  return new Uint8Array(await r.arrayBuffer());
}
export type ReportSection = { title: string; rows: string[] };
export async function reportPdf(
  title: string,
  subtitle: string,
  sections: ReportSection[],
  filename: string,
) {
  const doc = await pdfDocument();
  doc.setProperties({ title, subject: subtitle, creator: "Alvaro Rosticería" });
  let y = 0;
  const heading = () => {
    doc.setFillColor(39, 35, 30);
    doc.rect(0, 0, 210, 34, "F");
    doc.setTextColor(255, 215, 54);
    doc.setFontSize(18);
    doc.text(title, 15, 15);
    doc.setTextColor(255, 255, 255);
    doc.setFontSize(10);
    doc.text(subtitle, 15, 25);
    y = 46;
    doc.setTextColor(45, 43, 38);
  };
  heading();
  const line = (text: string, size: number) => {
    doc.setFontSize(size);
    const lines = doc.splitTextToSize(text, 178) as string[];
    for (const part of lines) {
      if (y > 278) {
        doc.addPage();
        heading();
      }
      doc.text(part, 16, y);
      y += 6;
    }
  };
  doc.setTextColor(45, 43, 38);
  for (const s of sections) {
    if (y > 256) {
      doc.addPage();
      heading();
    }
    doc.setTextColor(177, 48, 22);
    line(s.title, 12);
    doc.setTextColor(45, 43, 38);
    for (const r of s.rows.length ? s.rows : ["Sin registros en este período."])
      line(r, 10);
    y += 5;
  }
  const n = doc.getNumberOfPages();
  for (let i = 1; i <= n; i++) {
    doc.setPage(i);
    doc.setTextColor(95, 90, 80);
    doc.setFontSize(8);
    doc.text(`Alvaro Rosticería · ${i} / ${n}`, 15, 290);
  }
  await doc.save(filename, { returnPromise: true });
}
export const pdfMoney = (v: string | null) =>
  v === null ? "Pendiente de completar costos" : bolivianos(v);
