/**
 * Pure TypeScript ISO/IEC 15417 Code-128 Subset B encoder and minimal PDF 1.4
 * 4x6-inch (288 x 432 pt) thermal shipping label generator.
 * Matches `mb-infoware_admin_app` Code128BarcodeEncoder.kt & PdfPrintAndShareHelper.kt.
 */

const START_CODE_B = 104;
const STOP_CODE = 106;

const CODE128_PATTERNS = [
  "212222","222122","222221","121223","121322","131222","122213","122312","132212","221213",
  "221312","231212","112232","122132","122231","113222","123122","123221","223211","221132",
  "221231","213212","223112","312131","311222","321122","321221","312212","322112","322211",
  "212123","212321","232121","111323","131123","131321","112313","132113","132311","211313",
  "231113","231311","112133","112331","132131","113123","113321","133121","313121","211331",
  "231131","213113","213311","213131","311123","311321","331121","312113","312311","332111",
  "314111","221411","431111","111224","111422","121124","121421","141122","141221","112214",
  "112412","122114","122411","142112","142211","241211","221114","413111","241112","134111",
  "111242","121142","121241","114212","124112","124211","411212","421112","421211","212141",
  "214121","412121","111143","111341","131141","114113","114311","411113","411311","113141",
  "114131","311141","411131","211412","211214","211232","2331112",
];

export function encodeCode128B(rawText: string): number[] {
  const clean =
    rawText
      .trim()
      .split("")
      .filter((ch) => {
        const code = ch.charCodeAt(0);
        return code >= 32 && code <= 126;
      })
      .join("") || "MBI0000";

  const codes: number[] = [START_CODE_B];
  let checksum = START_CODE_B;
  for (let i = 0; i < clean.length; i++) {
    const val = clean.charCodeAt(i) - 32;
    codes.push(val);
    checksum += val * (i + 1);
  }
  codes.push(checksum % 103);
  codes.push(STOP_CODE);

  const widths: number[] = [];
  for (const code of codes) {
    const pat = CODE128_PATTERNS[code];
    for (let i = 0; i < pat.length; i++) {
      widths.push(Number(pat[i]));
    }
  }
  return widths;
}

export interface ShippingLabelPdfInput {
  orderNumber: string;
  orderDateIso: string;
  courierName: string;
  awbNumber: string;
  paymentBannerMode: "COD" | "PREPAID";
  orderTotalInr: number;
  customerName: string;
  customerPhone: string;
  customerAddress: string;
  customerCityState: string;
  destinationPincode: string;
  weightText: string;
  boxCount: number;
  senderName: string;
  senderAddressLine: string;
  senderPhone: string;
}

export interface ShippingLabelItemInput {
  productName: string;
  quantity: number;
}

function pdfEscape(text: string): string {
  return text
    .replace(/[^\x20-\x7E]/g, " ")
    .replace(/\\/g, "\\\\")
    .replace(/\(/g, "\\(")
    .replace(/\)/g, "\\)");
}

function drawTextCmd(
  font: "F1" | "F2" | "F3",
  size: number,
  x: number,
  y: number,
  text: string
): string {
  return `BT /${font} ${size} Tf ${x.toFixed(1)} ${y.toFixed(1)} Td (${pdfEscape(text)}) Tj ET`;
}

function buildPageStream(
  spec: ShippingLabelPdfInput,
  items: ShippingLabelItemInput[],
  boxIndex: number,
  totalBoxes: number
): string {
  const ops: string[] = [];
  const W = 288;

  // Outer border
  ops.push("1.5 w 0 0 0 RG 5 5 278 422 re S");

  // Header
  ops.push(drawTextCmd("F2", 6, 12, 412, "LOGISTICS PARTNER"));
  ops.push(drawTextCmd("F2", 11, 12, 398, (spec.courierName || "STANDARD COURIER").toUpperCase().slice(0, 26)));
  ops.push(drawTextCmd("F2", 6, 195, 412, "ORDER ID"));
  ops.push(drawTextCmd("F2", 9.5, 195, 400, spec.orderNumber.toUpperCase().slice(0, 18)));
  ops.push(drawTextCmd("F1", 6, 195, 390, spec.orderDateIso || ""));
  ops.push("1 w 12 384 m 276 384 l S");

  // Code-128B Barcode
  const awb = (spec.awbNumber || `MB${spec.orderNumber.replace(/[^A-Za-z0-9]/g, "")}`).toUpperCase();
  const modules = encodeCode128B(awb);
  const totalMod = modules.reduce((acc, n) => acc + n, 0) || 1;
  const barLeft = 18;
  const barWidth = W - 36;
  const modW = barWidth / totalMod;
  let curX = barLeft;
  ops.push("0 0 0 rg");
  modules.forEach((m, idx) => {
    const segW = m * modW;
    if (idx % 2 === 0) {
      ops.push(`${curX.toFixed(2)} 338 ${segW.toFixed(2)} 40 re f`);
    }
    curX += segW;
  });
  ops.push(drawTextCmd("F3", 7.5, 48, 326, `AWB / TRACKING: ${awb.slice(0, 24)}`));
  ops.push("1 w 12 318 m 276 318 l S");

  // Payment Banner
  ops.push("1 w 12 298 264 16 re S");
  const banner =
    spec.paymentBannerMode === "PREPAID"
      ? "PREPAID - DO NOT COLLECT CASH"
      : `COD - COLLECT CASH: Rs.${Math.round(spec.orderTotalInr).toLocaleString("en-IN")}`;
  ops.push(drawTextCmd("F2", 8.5, 42, 303, banner));

  // SHIP TO Box
  ops.push("1 w 12 162 264 130 re S");
  ops.push(drawTextCmd("F2", 6, 20, 279, "SHIP TO (CUSTOMER)"));
  ops.push(drawTextCmd("F2", 11, 20, 265, (spec.customerName || "CUSTOMER").toUpperCase().slice(0, 34)));
  ops.push(drawTextCmd("F2", 8, 20, 251, `Phone: ${spec.customerPhone || "N/A"}`));

  const addr = spec.customerAddress || "";
  ops.push(drawTextCmd("F1", 7.5, 20, 236, addr.slice(0, 48)));
  if (addr.length > 48) {
    ops.push(drawTextCmd("F1", 7.5, 20, 225, addr.slice(48, 96)));
  }
  ops.push(drawTextCmd("F2", 8, 20, 208, (spec.customerCityState || "Surendranagar, Gujarat").slice(0, 42)));

  // Inverted black PIN badge
  ops.push("0 0 0 rg 168 170 98 24 re f");
  ops.push("1 1 1 rg");
  ops.push(drawTextCmd("F2", 11, 178, 178, `PIN: ${spec.destinationPincode || "363001"}`));
  ops.push("0 0 0 rg");
  ops.push(drawTextCmd("F2", 6.5, 20, 178, "DESTINATION PINCODE:"));

  // Metrics strip
  ops.push("0.7 w 12 154 m 276 154 l S");
  ops.push("0.7 w 12 138 m 276 138 l S");
  ops.push(
    drawTextCmd(
      "F1",
      6.5,
      14,
      144,
      `Weight: ${spec.weightText || "0.5kg"}   |   Box: ${boxIndex} of ${totalBoxes}   |   Value: Rs.${Math.round(spec.orderTotalInr).toLocaleString("en-IN")}`
    )
  );

  // Product / SKU Table
  ops.push("0.886 0.910 0.941 rg 12 118 264 14 re f");
  ops.push("0 0 0 rg");
  ops.push(drawTextCmd("F2", 6.5, 16, 123, "PRODUCT / SKU DESCRIPTION"));
  ops.push(drawTextCmd("F2", 6.5, 250, 123, "QTY"));

  const displayItems =
    items.length <= 3
      ? items
      : [
          ...items.slice(0, 2),
          {
            productName: `+ ${items.length - 2} more item(s)`,
            quantity: items.slice(2).reduce((sum, i) => sum + i.quantity, 0),
          },
        ];

  let rowY = 104;
  for (const item of displayItems) {
    ops.push(drawTextCmd("F2", 7, 16, rowY, item.productName.slice(0, 44)));
    ops.push(drawTextCmd("F2", 7, 254, rowY, String(item.quantity)));
    rowY -= 14;
  }

  // Footer
  ops.push("1 w 12 64 m 276 64 l S");
  ops.push(drawTextCmd("F2", 5.5, 12, 54, "IF UNDELIVERED, RETURN TO (SENDER):"));
  ops.push(drawTextCmd("F2", 8.5, 12, 43, (spec.senderName || "M B INFOWARE").slice(0, 32)));
  ops.push(drawTextCmd("F1", 6, 12, 33, (spec.senderAddressLine || "Mega Mall, Milan Cinema Road, Surendranagar").slice(0, 56)));
  ops.push(drawTextCmd("F2", 6.5, 12, 23, `Phone: ${spec.senderPhone || "+91 9426218263"}`));

  // Royal blue MB tile
  ops.push("0.145 0.388 0.922 rg 242 26 32 32 re f");
  ops.push("1 1 1 rg");
  ops.push(drawTextCmd("F2", 12, 249, 38, "MB"));
  ops.push("0 0 0 rg");

  ops.push(drawTextCmd("F1", 5.5, 76, 10, "Standard E-Commerce Dispatch Slip - M B Infoware"));

  return ops.join("\n");
}

export function build4x6ShippingLabelPdfBuffer(
  spec: ShippingLabelPdfInput,
  items: ShippingLabelItemInput[]
): Buffer {
  const totalBoxes = Math.max(1, Math.min(50, Math.floor(spec.boxCount || 1)));
  const objects: string[] = [];
  const addObj = (body: string): number => {
    objects.push(body);
    return objects.length;
  };

  const catalogId = addObj("");
  const pagesId = addObj("");
  const f1Id = addObj("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>");
  const f2Id = addObj("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold >>");
  const f3Id = addObj("<< /Type /Font /Subtype /Type1 /BaseFont /Courier-Bold >>");

  const pageIds: number[] = [];
  for (let b = 1; b <= totalBoxes; b++) {
    const stream = buildPageStream(spec, items, b, totalBoxes);
    const contentId = addObj(
      `<< /Length ${Buffer.byteLength(stream, "ascii")} >>\nstream\n${stream}\nendstream`
    );
    const pageId = addObj(
      `<< /Type /Page /Parent ${pagesId} 0 R /MediaBox [0 0 288 432] ` +
        `/Resources << /Font << /F1 ${f1Id} 0 R /F2 ${f2Id} 0 R /F3 ${f3Id} 0 R >> >> ` +
        `/Contents ${contentId} 0 R >>`
    );
    pageIds.push(pageId);
  }

  objects[catalogId - 1] = `<< /Type /Catalog /Pages ${pagesId} 0 R >>`;
  objects[pagesId - 1] = `<< /Type /Pages /Kids [${pageIds.map((id) => `${id} 0 R`).join(" ")}] /Count ${pageIds.length} >>`;

  let pdf = "%PDF-1.4\n";
  const offsets: number[] = [0];
  for (let i = 0; i < objects.length; i++) {
    offsets.push(Buffer.byteLength(pdf, "ascii"));
    pdf += `${i + 1} 0 obj\n${objects[i]}\nendobj\n`;
  }

  const xrefOffset = Buffer.byteLength(pdf, "ascii");
  pdf += `xref\n0 ${objects.length + 1}\n`;
  pdf += "0000000000 65535 f \n";
  for (let i = 1; i <= objects.length; i++) {
    pdf += `${String(offsets[i]).padStart(10, "0")} 00000 n \n`;
  }
  pdf += `trailer\n<< /Size ${objects.length + 1} /Root ${catalogId} 0 R >>\nstartxref\n${xrefOffset}\n%%EOF\n`;

  return Buffer.from(pdf, "ascii");
}
