# M B Infoware — Android App

Native Android application (Kotlin + Jetpack Compose) for **M B Infoware**, Surendranagar's trusted technology store and printer service center since 1995.

## Features

- **Home Storefront**: Cyber-grid hero banner with live store badge, trust highlights, visual category cards (Printers, Laptop Accessories, Toner & Ink), dark business highlights section, featured products, customer testimonials, store visit card with Google Maps directions, company timeline (1995–2026), and quick WhatsApp/Call actions.
- **Shop & Catalog**: Filter products by category, price range, search query, and sort order; inspect full specifications, request custom quotes, toggle wishlist items, and add to cart.
- **Cart, 3-Step Checkout & Tax Invoice**: Persistent cart sheet, 3-step checkout flow (Shipping, Payment, Review), order confirmation, and shareable GST tax invoice modal.
- **Printer Service Portal**: Raise printer service tickets with device details and priority level, track tickets by ID, and browse recent tickets.
- **Order Tracking**: Look up orders by Order ID with a visual 4-step fulfillment timeline (`Placed` → `Processing` → `Shipped` → `Delivered`) and full invoice preview.
- **Customer Account**: Email/password sign-in and registration, quick profile sign-in, editable profile, saved shipping addresses, order history, and wishlist.
- **About, Contact & FAQ**: Store history, contact inquiry form, and searchable FAQ accordion.

## Architecture & Persistence

- **UI**: Jetpack Compose with Material Design 3, `Outfit` display typography and `Inter` body typography, adaptive layout (`NavigationBar` on phones, `NavigationRail` on tablets/foldables).
- **Local Persistence**: On-device Android SQLite database (`mb_infoware.db`) storing products, cart items, wishlist, users, saved addresses, orders, service tickets, quotes, and contact inquiries.
