export interface RenderedEmail {
  subject: string;
  html: string;
  text: string;
}

export interface OrderEmailItem {
  productName: string;
  category?: string;
  price: number;
  quantity: number;
}

export interface OrderEmailData {
  orderId: string;
  orderNumber: string;
  status: string;
  paymentMethod: string;
  subtotal: number;
  gst: number;
  shipping: number;
  total: number;
  itemsCount: number;
  itemsSummary: string;
  customerName: string;
  customerEmail: string;
  customerPhone: string;
  customerAddress: string;
  customerCity: string;
  customerPincode: string;
  deliveryNote?: string;
  customerGstin?: string;
}

export interface QuoteEmailData {
  quoteId: string;
  productId: string;
  productName: string;
  customerName: string;
  email: string;
  phone: string;
  quantity: number;
  notes?: string;
}

export interface ProductStockEmailData {
  productId: string;
  name: string;
  sku?: string;
  brand?: string;
  category?: string;
  price?: number;
  previousStock: number;
  currentStock: number;
}

export const STORE_CONSTANTS = {
  name: "M B Infoware",
  tagline: "Smart Tech. Trusted Since 1995.",
  phoneDisplay: "+91 9426218263",
  phoneRaw: "+919426218263",
  whatsappNumber: "919426218263",
  email: "mbinfoware@gmail.com",
  address: "Shop No. 55-58, Mega Mall, Milan Cinema Road, Ambedkarnagar, Surendranagar - 363002, Gujarat",
  hours: "Monday to Saturday, 10:00 AM to 7:00 PM IST",
  websiteUrl: "https://mb-infoware-store.web.app",
};

export function escapeHtml(raw: unknown): string {
  return String(raw ?? "")
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

export function formatInr(amount: unknown): string {
  const num = Number(amount ?? 0);
  const safe = Number.isFinite(num) ? Math.round(num) : 0;
  return `₹${safe.toLocaleString("en-IN")}`;
}

export function formatIstDateTime(date: Date = new Date()): string {
  try {
    return (
      new Intl.DateTimeFormat("en-IN", {
        timeZone: "Asia/Kolkata",
        day: "2-digit",
        month: "short",
        year: "numeric",
        hour: "2-digit",
        minute: "2-digit",
        hour12: true,
      }).format(date) + " IST"
    );
  } catch {
    return date.toISOString();
  }
}

export function buildWhatsAppHref(rawPhone: string, message: string): string {
  const digits = String(rawPhone || "").replace(/\D/g, "");
  let normalized = digits;
  if (digits.length === 10) {
    normalized = `91${digits}`;
  } else if (digits.length === 11 && digits.startsWith("0")) {
    normalized = `91${digits.slice(1)}`;
  }
  if (normalized.length < 10) {
    normalized = STORE_CONSTANTS.whatsappNumber;
  }
  return `https://wa.me/${normalized}?text=${encodeURIComponent(message)}`;
}

interface BrandLayoutOptions {
  badgeText: string;
  badgeBg: string;
  badgeColor: string;
  headline: string;
  subheadline: string;
  bodyHtml: string;
}

function renderBrandLayout(opts: BrandLayoutOptions): string {
  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>${escapeHtml(opts.headline)} — ${STORE_CONSTANTS.name}</title>
</head>
<body style="margin:0;padding:0;background-color:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,Helvetica,Arial,sans-serif;color:#0f172a;">
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#f1f5f9;padding:24px 12px;">
    <tr>
      <td align="center">
        <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:600px;background-color:#ffffff;border-radius:16px;overflow:hidden;border:1px solid #e2e8f0;">
          <tr>
            <td style="background:linear-gradient(135deg,#1e3a8a 0%,#1d4ed8 100%);background-color:#1d4ed8;padding:24px 28px;">
              <div style="font-size:20px;font-weight:800;color:#ffffff;letter-spacing:0.2px;">${STORE_CONSTANTS.name}</div>
              <div style="font-size:12px;color:#dbeafe;margin-top:4px;">${STORE_CONSTANTS.tagline} • Surendranagar</div>
            </td>
          </tr>
          <tr>
            <td style="padding:28px;">
              <div style="display:inline-block;padding:5px 12px;border-radius:999px;background-color:${opts.badgeBg};color:${opts.badgeColor};font-size:11px;font-weight:700;letter-spacing:0.5px;text-transform:uppercase;">
                ${escapeHtml(opts.badgeText)}
              </div>
              <h1 style="margin:14px 0 6px 0;font-size:22px;line-height:1.3;color:#0f172a;">${escapeHtml(opts.headline)}</h1>
              <p style="margin:0 0 20px 0;font-size:14px;line-height:1.6;color:#475569;">${escapeHtml(opts.subheadline)}</p>
              ${opts.bodyHtml}
            </td>
          </tr>
          <tr>
            <td style="background-color:#f8fafc;border-top:1px solid #e2e8f0;padding:20px 28px;font-size:12px;line-height:1.6;color:#64748b;">
              <strong style="color:#334155;">${STORE_CONSTANTS.name}</strong><br />
              ${escapeHtml(STORE_CONSTANTS.address)}<br />
              Phone / WhatsApp: <a href="tel:${STORE_CONSTANTS.phoneRaw}" style="color:#1d4ed8;text-decoration:none;">${STORE_CONSTANTS.phoneDisplay}</a> • Email: <a href="mailto:${STORE_CONSTANTS.email}" style="color:#1d4ed8;text-decoration:none;">${STORE_CONSTANTS.email}</a><br />
              Hours: ${escapeHtml(STORE_CONSTANTS.hours)}
            </td>
          </tr>
        </table>
      </td>
    </tr>
  </table>
</body>
</html>`;
}

function renderOrderItemsAndTotalsHtml(order: OrderEmailData, items: OrderEmailItem[]): string {
  const rowsHtml =
    items.length > 0
      ? items
          .map((item) => {
            const lineTotal = Number(item.price || 0) * Number(item.quantity || 1);
            return `<tr>
              <td style="padding:10px 0;border-bottom:1px solid #f1f5f9;font-size:14px;color:#0f172a;">
                <strong>${escapeHtml(item.productName)}</strong>
                <div style="font-size:12px;color:#64748b;">${formatInr(item.price)} × ${Number(item.quantity || 1)}</div>
              </td>
              <td align="right" style="padding:10px 0;border-bottom:1px solid #f1f5f9;font-size:14px;font-weight:600;color:#0f172a;white-space:nowrap;">
                ${formatInr(lineTotal)}
              </td>
            </tr>`;
          })
          .join("")
      : `<tr>
          <td colspan="2" style="padding:10px 0;border-bottom:1px solid #f1f5f9;font-size:14px;color:#0f172a;">
            ${escapeHtml(order.itemsSummary || `${order.itemsCount} item(s)`)}
          </td>
        </tr>`;

  const shippingLabel = Number(order.shipping || 0) === 0 ? "FREE" : formatInr(order.shipping);
  const gstinRow = order.customerGstin
    ? `<div style="margin-top:6px;font-size:13px;color:#334155;"><strong>Buyer GSTIN:</strong> ${escapeHtml(order.customerGstin)}</div>`
    : "";
  const noteRow = order.deliveryNote
    ? `<div style="margin-top:6px;font-size:13px;color:#334155;"><strong>Delivery Note:</strong> ${escapeHtml(order.deliveryNote)}</div>`
    : "";

  return `
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#f8fafc;border:1px solid #e2e8f0;border-radius:12px;padding:16px;margin-bottom:18px;">
    <tr>
      <td style="font-size:13px;line-height:1.6;color:#334155;">
        <div><strong>Order Number:</strong> ${escapeHtml(order.orderNumber)}</div>
        <div><strong>Payment Method:</strong> ${escapeHtml(order.paymentMethod || "Cash on Delivery")}</div>
        <div><strong>Delivery Address:</strong> ${escapeHtml(order.customerName)}, ${escapeHtml(order.customerAddress)}, ${escapeHtml(order.customerCity)} - ${escapeHtml(order.customerPincode)}</div>
        <div><strong>Contact Phone:</strong> ${escapeHtml(order.customerPhone)}</div>
        ${gstinRow}
        ${noteRow}
      </td>
    </tr>
  </table>

  <div style="font-size:13px;font-weight:700;text-transform:uppercase;letter-spacing:0.4px;color:#475569;margin-bottom:6px;">Order Summary</div>
  <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin-bottom:16px;">
    ${rowsHtml}
    <tr>
      <td style="padding-top:10px;font-size:13px;color:#475569;">Taxable Subtotal</td>
      <td align="right" style="padding-top:10px;font-size:13px;color:#334155;">${formatInr(order.subtotal)}</td>
    </tr>
    <tr>
      <td style="padding-top:6px;font-size:13px;color:#475569;">GST (18%)</td>
      <td align="right" style="padding-top:6px;font-size:13px;color:#334155;">${formatInr(order.gst)}</td>
    </tr>
    <tr>
      <td style="padding-top:6px;font-size:13px;color:#475569;">Delivery Charge</td>
      <td align="right" style="padding-top:6px;font-size:13px;font-weight:600;color:#15803d;">${shippingLabel}</td>
    </tr>
    <tr>
      <td style="padding-top:12px;border-top:2px solid #e2e8f0;font-size:16px;font-weight:800;color:#0f172a;">Grand Total (COD)</td>
      <td align="right" style="padding-top:12px;border-top:2px solid #e2e8f0;font-size:16px;font-weight:800;color:#1d4ed8;">${formatInr(order.total)}</td>
    </tr>
  </table>`;
}

// 1. CUSTOMER: ACCOUNT CREATION WELCOME EMAIL
export function buildCustomerWelcomeEmail(params: { name: string; email: string }): RenderedEmail {
  const cleanName = params.name.trim() || "Valued Customer";
  const subject = `Welcome to ${STORE_CONSTANTS.name}, ${cleanName}!`;
  const bodyHtml = `
    <p style="margin:0 0 14px 0;font-size:14px;line-height:1.65;color:#334155;">
      Thank you for creating your account on the <strong>${STORE_CONSTANTS.name}</strong> mobile app (${escapeHtml(params.email)}).
    </p>
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#f8fafc;border:1px solid #e2e8f0;border-radius:12px;padding:16px;margin-bottom:18px;">
      <tr>
        <td style="font-size:13px;line-height:1.7;color:#334155;">
          • <strong>Genuine OEM Products:</strong> Printers, toners, ink cartridges &amp; IT accessories with GST-inclusive billing.<br />
          • <strong>Express Local COD Delivery:</strong> Fast doorstep Cash-on-Delivery across active Surendranagar &amp; Wadhwan zones.<br />
          • <strong>B2B Bulk Quotations:</strong> Request custom volume pricing for offices, schools &amp; institutions directly in the app.<br />
          • <strong>24×7 AI Store Assistant:</strong> Ask live questions about printer compatibility, prices, or your orders anytime.
        </td>
      </tr>
    </table>
    <p style="margin:0;font-size:13px;line-height:1.6;color:#64748b;">
      Need assistance? Call or WhatsApp our Surendranagar showroom anytime during business hours at <strong>${STORE_CONSTANTS.phoneDisplay}</strong>.
    </p>`;

  const html = renderBrandLayout({
    badgeText: "Welcome Aboard",
    badgeBg: "#dbeafe",
    badgeColor: "#1d4ed8",
    headline: `Hi ${cleanName}, welcome to ${STORE_CONSTANTS.name}!`,
    subheadline: "Your Google-secured M B Infoware account is ready.",
    bodyHtml,
  });

  const text = [
    `Hi ${cleanName}, welcome to ${STORE_CONSTANTS.name}!`,
    "",
    `Your ${STORE_CONSTANTS.name} mobile app account (${params.email}) is now active.`,
    "- Shop genuine printers, OEM toners, and computer accessories with GST-inclusive billing.",
    "- Enjoy express Cash-on-Delivery across Surendranagar & Wadhwan zones.",
    "- Request custom B2B bulk quotes and track orders live inside the app.",
    "",
    `${STORE_CONSTANTS.name} • ${STORE_CONSTANTS.phoneDisplay} • ${STORE_CONSTANTS.address}`,
  ].join("\n");

  return { subject, html, text };
}

// 2. CUSTOMER: ACCOUNT DELETION CONFIRMATION EMAIL
export function buildCustomerAccountDeletedEmail(params: { name: string; email: string }): RenderedEmail {
  const cleanName = params.name.trim() || "Customer";
  const deletedAt = formatIstDateTime();
  const subject = `Your ${STORE_CONSTANTS.name} account has been deleted`;
  const bodyHtml = `
    <p style="margin:0 0 14px 0;font-size:14px;line-height:1.65;color:#334155;">
      As requested on <strong>${escapeHtml(deletedAt)}</strong>, your ${STORE_CONSTANTS.name} account (<strong>${escapeHtml(params.email)}</strong>) and personal app data have been permanently deleted.
    </p>
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#fef2f2;border:1px solid #fecaca;border-radius:12px;padding:16px;margin-bottom:16px;">
      <tr>
        <td style="font-size:13px;line-height:1.65;color:#7f1d1d;">
          <strong>Erased data includes:</strong> Your app profile, saved delivery addresses, shopping cart, wishlist, AI chat history, push notification tokens, and open inquiries.<br />
          <span style="color:#991b1b;">Completed tax invoice records required under Indian GST law are retained in anonymized form detached from your account.</span>
        </td>
      </tr>
    </table>
    <p style="margin:0;font-size:13px;line-height:1.6;color:#64748b;">
      If you did not initiate this deletion, please contact us immediately at <a href="mailto:${STORE_CONSTANTS.email}" style="color:#1d4ed8;">${STORE_CONSTANTS.email}</a> or ${STORE_CONSTANTS.phoneDisplay}.
    </p>`;

  const html = renderBrandLayout({
    badgeText: "Account Deleted",
    badgeBg: "#fee2e2",
    badgeColor: "#b91c1c",
    headline: "Account & Personal Data Deleted",
    subheadline: `Goodbye ${cleanName} — thank you for visiting ${STORE_CONSTANTS.name}.`,
    bodyHtml,
  });

  const text = [
    `Hi ${cleanName},`,
    "",
    `Your ${STORE_CONSTANTS.name} account (${params.email}) and associated personal app data (saved addresses, cart, wishlist, AI chat history, and open inquiries) have been permanently deleted as of ${deletedAt}.`,
    "",
    `If you have any questions, contact ${STORE_CONSTANTS.email} or ${STORE_CONSTANTS.phoneDisplay}.`,
  ].join("\n");

  return { subject, html, text };
}

// 3. CUSTOMER: ORDER PLACED CONFIRMATION EMAIL
export function buildCustomerOrderPlacedEmail(
  order: OrderEmailData,
  items: OrderEmailItem[]
): RenderedEmail {
  const placedAt = formatIstDateTime();
  const subject = `Order Confirmed: ${order.orderNumber} (${formatInr(order.total)}) — ${STORE_CONSTANTS.name}`;
  const supportWa = buildWhatsAppHref(
    STORE_CONSTANTS.whatsappNumber,
    `Hi M B Infoware, I have a question regarding my order ${order.orderNumber}.`
  );

  const bodyHtml = `
    <p style="margin:0 0 16px 0;font-size:14px;line-height:1.6;color:#334155;">
      Placed on <strong>${escapeHtml(placedAt)}</strong>. Our Surendranagar showroom team has received your order and will prepare it for dispatch shortly.
    </p>
    ${renderOrderItemsAndTotalsHtml(order, items)}
    <div style="text-align:center;margin-top:20px;">
      <a href="${supportWa}" style="display:inline-block;background-color:#16a34a;color:#ffffff;font-size:13px;font-weight:700;text-decoration:none;padding:11px 20px;border-radius:10px;">
        Chat with Showroom on WhatsApp
      </a>
    </div>`;

  const html = renderBrandLayout({
    badgeText: "Order Confirmed",
    badgeBg: "#dcfce7",
    badgeColor: "#15803d",
    headline: `Thank you for your order, ${order.customerName}!`,
    subheadline: `Order ${order.orderNumber} is confirmed for Cash on Delivery.`,
    bodyHtml,
  });

  const linesText =
    items.length > 0
      ? items.map((i) => `- ${i.productName} x${i.quantity}: ${formatInr(i.price * i.quantity)}`).join("\n")
      : `- ${order.itemsSummary}`;

  const text = [
    `Thank you for your order, ${order.customerName}!`,
    `Order Number: ${order.orderNumber} (${placedAt})`,
    `Payment: ${order.paymentMethod || "Cash on Delivery"}`,
    "",
    "Items:",
    linesText,
    "",
    `Taxable Subtotal: ${formatInr(order.subtotal)}`,
    `GST (18%): ${formatInr(order.gst)}`,
    `Delivery: ${Number(order.shipping || 0) === 0 ? "FREE" : formatInr(order.shipping)}`,
    `Grand Total (COD): ${formatInr(order.total)}`,
    "",
    `Delivery Address: ${order.customerAddress}, ${order.customerCity} - ${order.customerPincode}`,
    `Support: ${STORE_CONSTANTS.phoneDisplay} | ${STORE_CONSTANTS.email}`,
  ].join("\n");

  return { subject, html, text };
}

// 4. CUSTOMER: ORDER CANCELLED CONFIRMATION EMAIL
export function buildCustomerOrderCancelledEmail(order: OrderEmailData): RenderedEmail {
  const cancelledAt = formatIstDateTime();
  const subject = `Order Cancelled: ${order.orderNumber} — ${STORE_CONSTANTS.name}`;
  const bodyHtml = `
    <p style="margin:0 0 16px 0;font-size:14px;line-height:1.6;color:#334155;">
      Your order <strong>${escapeHtml(order.orderNumber)}</strong> was marked as <strong>Cancelled</strong> on ${escapeHtml(cancelledAt)}. Since payment was Cash on Delivery (${formatInr(order.total)}), no payment is due.
    </p>
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#fef2f2;border:1px solid #fecaca;border-radius:12px;padding:16px;margin-bottom:16px;">
      <tr>
        <td style="font-size:13px;line-height:1.65;color:#7f1d1d;">
          <div><strong>Order Number:</strong> ${escapeHtml(order.orderNumber)}</div>
          <div><strong>Items:</strong> ${escapeHtml(order.itemsSummary || `${order.itemsCount} item(s)`)}</div>
          <div><strong>Cancelled COD Total:</strong> ${formatInr(order.total)}</div>
        </td>
      </tr>
    </table>
    <p style="margin:0;font-size:13px;color:#64748b;">
      Cancelled by mistake? You can place a new order anytime in the ${STORE_CONSTANTS.name} app or call us at ${STORE_CONSTANTS.phoneDisplay}.
    </p>`;

  const html = renderBrandLayout({
    badgeText: "Order Cancelled",
    badgeBg: "#fee2e2",
    badgeColor: "#b91c1c",
    headline: `Order ${order.orderNumber} has been cancelled`,
    subheadline: `Hi ${order.customerName}, we have confirmed the cancellation of your order.`,
    bodyHtml,
  });

  const text = [
    `Hi ${order.customerName},`,
    "",
    `Your order ${order.orderNumber} (${order.itemsSummary}) for ${formatInr(order.total)} has been cancelled as of ${cancelledAt}.`,
    "No payment is due.",
    "",
    `Questions? Call ${STORE_CONSTANTS.phoneDisplay}.`,
  ].join("\n");

  return { subject, html, text };
}

// 5. CUSTOMER: ORDER STATUS UPDATE EMAIL (Processing / Shipped / Delivered)
export function buildCustomerOrderStatusEmail(order: OrderEmailData): RenderedEmail | null {
  const statusMap: Record<
    string,
    { badge: string; bg: string; color: string; headline: string; note: string }
  > = {
    Processing: {
      badge: "Order Packing",
      bg: "#dbeafe",
      color: "#1d4ed8",
      headline: `Your order ${order.orderNumber} is being packed!`,
      note: "Our showroom team is verifying and packing your items for local dispatch.",
    },
    Shipped: {
      badge: "Out for Delivery",
      bg: "#fef3c7",
      color: "#b45309",
      headline: `Order ${order.orderNumber} is out for delivery!`,
      note: `Please keep ${formatInr(order.total)} ready for Cash on Delivery at ${order.customerAddress}, ${order.customerCity} - ${order.customerPincode}.`,
    },
    Delivered: {
      badge: "Delivered",
      bg: "#dcfce7",
      color: "#15803d",
      headline: `Order ${order.orderNumber} has been delivered!`,
      note: "Thank you for shopping with M B Infoware! You can view your order history and leave a product review inside the app.",
    },
  };

  const meta = statusMap[order.status];
  if (!meta) return null;

  const subject = `Order ${order.status}: ${order.orderNumber} — ${STORE_CONSTANTS.name}`;
  const bodyHtml = `
    <p style="margin:0 0 16px 0;font-size:14px;line-height:1.65;color:#334155;">
      ${escapeHtml(meta.note)}
    </p>
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#f8fafc;border:1px solid #e2e8f0;border-radius:12px;padding:16px;">
      <tr>
        <td style="font-size:13px;line-height:1.65;color:#334155;">
          <div><strong>Order Number:</strong> ${escapeHtml(order.orderNumber)}</div>
          <div><strong>Current Status:</strong> ${escapeHtml(order.status)}</div>
          <div><strong>Items:</strong> ${escapeHtml(order.itemsSummary || `${order.itemsCount} item(s)`)}</div>
          <div><strong>COD Amount:</strong> ${formatInr(order.total)}</div>
        </td>
      </tr>
    </table>`;

  const html = renderBrandLayout({
    badgeText: meta.badge,
    badgeBg: meta.bg,
    badgeColor: meta.color,
    headline: meta.headline,
    subheadline: `Hi ${order.customerName}, here is the latest update on your M B Infoware order.`,
    bodyHtml,
  });

  const text = [
    `Hi ${order.customerName},`,
    "",
    meta.headline,
    meta.note,
    "",
    `Order: ${order.orderNumber}`,
    `Items: ${order.itemsSummary}`,
    `Total: ${formatInr(order.total)}`,
    "",
    `${STORE_CONSTANTS.name} • ${STORE_CONSTANTS.phoneDisplay}`,
  ].join("\n");

  return { subject, html, text };
}

// 6. ADMIN: NEW ORDER PLACED ALERT EMAIL
export function buildAdminNewOrderEmail(
  order: OrderEmailData,
  items: OrderEmailItem[]
): RenderedEmail {
  const placedAt = formatIstDateTime();
  const subject = `[New Order] ${order.orderNumber} (${formatInr(order.total)}) — ${order.customerName}`;
  const customerWa = buildWhatsAppHref(
    order.customerPhone,
    `Hello ${order.customerName}, your M B Infoware order ${order.orderNumber} (${formatInr(order.total)}) is confirmed and being prepared for dispatch.`
  );

  const bodyHtml = `
    <p style="margin:0 0 16px 0;font-size:14px;line-height:1.6;color:#334155;">
      A new customer order was placed in the mobile app at <strong>${escapeHtml(placedAt)}</strong>. Please review and pack for dispatch.
    </p>
    ${renderOrderItemsAndTotalsHtml(order, items)}
    <div style="margin-top:18px;">
      <a href="tel:${escapeHtml(order.customerPhone)}" style="display:inline-block;background-color:#1d4ed8;color:#ffffff;font-size:13px;font-weight:700;text-decoration:none;padding:10px 18px;border-radius:10px;margin-right:8px;">
        Call Customer
      </a>
      <a href="${customerWa}" style="display:inline-block;background-color:#16a34a;color:#ffffff;font-size:13px;font-weight:700;text-decoration:none;padding:10px 18px;border-radius:10px;">
        WhatsApp Customer
      </a>
    </div>`;

  const html = renderBrandLayout({
    badgeText: "Admin • New Order",
    badgeBg: "#dbeafe",
    badgeColor: "#1d4ed8",
    headline: `New Order ${order.orderNumber} (${formatInr(order.total)})`,
    subheadline: `${order.customerName} (${order.customerPhone}) • ${order.customerPincode}`,
    bodyHtml,
  });

  const text = [
    `[ADMIN ALERT] New Order ${order.orderNumber} (${placedAt})`,
    `Customer: ${order.customerName} | Phone: ${order.customerPhone} | Email: ${order.customerEmail}`,
    `Address: ${order.customerAddress}, ${order.customerCity} - ${order.customerPincode}`,
    order.customerGstin ? `Buyer GSTIN: ${order.customerGstin}` : "",
    order.deliveryNote ? `Delivery Note: ${order.deliveryNote}` : "",
    `Items: ${order.itemsSummary}`,
    `Total (COD): ${formatInr(order.total)} (Subtotal ${formatInr(order.subtotal)} + GST ${formatInr(order.gst)} + Shipping ${formatInr(order.shipping)})`,
  ]
    .filter(Boolean)
    .join("\n");

  return { subject, html, text };
}

// 7. ADMIN: ORDER CANCELLED ALERT EMAIL
export function buildAdminOrderCancelledEmail(order: OrderEmailData): RenderedEmail {
  const cancelledAt = formatIstDateTime();
  const subject = `[Order Cancelled] ${order.orderNumber} — ${order.customerName}`;
  const bodyHtml = `
    <p style="margin:0 0 14px 0;font-size:14px;line-height:1.6;color:#334155;">
      Order <strong>${escapeHtml(order.orderNumber)}</strong> was cancelled at <strong>${escapeHtml(cancelledAt)}</strong>. Do <strong>not</strong> dispatch this order.
    </p>
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#fef2f2;border:1px solid #fecaca;border-radius:12px;padding:16px;">
      <tr>
        <td style="font-size:13px;line-height:1.65;color:#7f1d1d;">
          <div><strong>Order Number:</strong> ${escapeHtml(order.orderNumber)}</div>
          <div><strong>Customer:</strong> ${escapeHtml(order.customerName)} (${escapeHtml(order.customerPhone)})</div>
          <div><strong>Items:</strong> ${escapeHtml(order.itemsSummary || `${order.itemsCount} item(s)`)}</div>
          <div><strong>Voided COD Total:</strong> ${formatInr(order.total)}</div>
        </td>
      </tr>
    </table>`;

  const html = renderBrandLayout({
    badgeText: "Admin • Order Cancelled",
    badgeBg: "#fee2e2",
    badgeColor: "#b91c1c",
    headline: `Stop Dispatch: ${order.orderNumber} Cancelled`,
    subheadline: `${order.customerName} cancelled order ${order.orderNumber}.`,
    bodyHtml,
  });

  const text = [
    `[ADMIN ALERT] Order Cancelled: ${order.orderNumber} (${cancelledAt})`,
    `Customer: ${order.customerName} (${order.customerPhone})`,
    `Items: ${order.itemsSummary}`,
    `Voided Total: ${formatInr(order.total)}`,
  ].join("\n");

  return { subject, html, text };
}

// 8. ADMIN: BULK QUOTATION REQUEST ALERT EMAIL
export function buildAdminQuoteRequestEmail(quote: QuoteEmailData): RenderedEmail {
  const requestedAt = formatIstDateTime();
  const subject = `[Bulk Quote] ${quote.quantity}× ${quote.productName} — ${quote.customerName}`;
  const buyerWa = buildWhatsAppHref(
    quote.phone,
    `Hello ${quote.customerName}, regarding your bulk quote enquiry at M B Infoware for ${quote.quantity} units of ${quote.productName}:`
  );

  const notesHtml = quote.notes
    ? `<div style="margin-top:8px;"><strong>Buyer Notes:</strong><br />${escapeHtml(quote.notes)}</div>`
    : "";

  const bodyHtml = `
    <p style="margin:0 0 14px 0;font-size:14px;line-height:1.6;color:#334155;">
      A customer submitted a B2B / bulk quotation request on <strong>${escapeHtml(requestedAt)}</strong>. Open the Admin Panel to send custom unit pricing.
    </p>
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:#fffbeb;border:1px solid #fde68a;border-radius:12px;padding:16px;margin-bottom:18px;">
      <tr>
        <td style="font-size:13px;line-height:1.7;color:#78350f;">
          <div><strong>Product:</strong> ${escapeHtml(quote.productName)} (<code>${escapeHtml(quote.productId)}</code>)</div>
          <div><strong>Requested Quantity:</strong> ${Number(quote.quantity || 1)} unit(s)</div>
          <div><strong>Customer:</strong> ${escapeHtml(quote.customerName)}</div>
          <div><strong>Phone:</strong> ${escapeHtml(quote.phone)}</div>
          <div><strong>Email:</strong> ${escapeHtml(quote.email)}</div>
          ${notesHtml}
        </td>
      </tr>
    </table>
    <div>
      <a href="tel:${escapeHtml(quote.phone)}" style="display:inline-block;background-color:#1d4ed8;color:#ffffff;font-size:13px;font-weight:700;text-decoration:none;padding:10px 18px;border-radius:10px;margin-right:8px;">
        Call Buyer
      </a>
      <a href="${buyerWa}" style="display:inline-block;background-color:#16a34a;color:#ffffff;font-size:13px;font-weight:700;text-decoration:none;padding:10px 18px;border-radius:10px;">
        Reply on WhatsApp
      </a>
    </div>`;

  const html = renderBrandLayout({
    badgeText: "Admin • Bulk Quote Request",
    badgeBg: "#fef3c7",
    badgeColor: "#b45309",
    headline: `New Bulk Quote: ${quote.quantity}× ${quote.productName}`,
    subheadline: `Requested by ${quote.customerName} (${quote.phone})`,
    bodyHtml,
  });

  const text = [
    `[ADMIN ALERT] New Bulk Quote Request (${requestedAt})`,
    `Product: ${quote.productName} (${quote.productId})`,
    `Quantity: ${quote.quantity} unit(s)`,
    `Customer: ${quote.customerName} | Phone: ${quote.phone} | Email: ${quote.email}`,
    quote.notes ? `Notes: ${quote.notes}` : "",
  ]
    .filter(Boolean)
    .join("\n");

  return { subject, html, text };
}

// 9. ADMIN: LOW INVENTORY (< 5) & OUT OF STOCK (0) RESTOCK ALERT EMAIL
export function buildAdminLowStockEmail(
  product: ProductStockEmailData,
  alertKind: "LOW_STOCK" | "OUT_OF_STOCK"
): RenderedEmail {
  const detectedAt = formatIstDateTime();
  const isOut = alertKind === "OUT_OF_STOCK";
  const subject = isOut
    ? `[URGENT: Out of Stock] ${product.name} (0 left) — Please Restock`
    : `[Low Inventory Alert] ${product.name} (${product.currentStock} left) — Please Restock`;

  const bodyHtml = `
    <p style="margin:0 0 14px 0;font-size:14px;line-height:1.65;color:#334155;">
      Inventory for <strong>${escapeHtml(product.name)}</strong> dropped from <strong>${product.previousStock}</strong> to <strong>${product.currentStock} unit(s)</strong> at ${escapeHtml(detectedAt)}. Please restock this item and update its stock count in the Admin Panel.
    </p>
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="background-color:${isOut ? "#fef2f2" : "#fffbeb"};border:1px solid ${isOut ? "#fecaca" : "#fde68a"};border-radius:12px;padding:16px;">
      <tr>
        <td style="font-size:13px;line-height:1.7;color:${isOut ? "#7f1d1d" : "#78350f"};">
          <div><strong>Product Name:</strong> ${escapeHtml(product.name)}</div>
          <div><strong>Product ID / SKU:</strong> <code>${escapeHtml(product.sku || product.productId)}</code></div>
          ${product.brand ? `<div><strong>Brand:</strong> ${escapeHtml(product.brand)}</div>` : ""}
          ${product.category ? `<div><strong>Category:</strong> ${escapeHtml(product.category)}</div>` : ""}
          ${typeof product.price === "number" ? `<div><strong>Selling Price:</strong> ${formatInr(product.price)}</div>` : ""}
          <div><strong>Remaining Stock:</strong> <span style="font-size:15px;font-weight:800;">${product.currentStock} unit(s)</span> (was ${product.previousStock})</div>
        </td>
      </tr>
    </table>`;

  const html = renderBrandLayout({
    badgeText: isOut ? "Admin • Out of Stock (0)" : "Admin • Low Stock (< 5)",
    badgeBg: isOut ? "#fee2e2" : "#fef3c7",
    badgeColor: isOut ? "#b91c1c" : "#b45309",
    headline: isOut
      ? `Out of Stock: ${product.name}`
      : `Low Inventory: Only ${product.currentStock} left for ${product.name}`,
    subheadline: "Please restock this item soon to avoid missed customer orders.",
    bodyHtml,
  });

  const text = [
    isOut ? `[URGENT: OUT OF STOCK] ${product.name}` : `[LOW INVENTORY ALERT] ${product.name}`,
    `Remaining Stock: ${product.currentStock} unit(s) (previously ${product.previousStock})`,
    `SKU / ID: ${product.sku || product.productId}`,
    product.brand ? `Brand: ${product.brand}` : "",
    product.category ? `Category: ${product.category}` : "",
    typeof product.price === "number" ? `Price: ${formatInr(product.price)}` : "",
    "",
    "Please restock this item and update inventory in the M B Infoware Admin Panel.",
  ]
    .filter(Boolean)
    .join("\n");

  return { subject, html, text };
}
