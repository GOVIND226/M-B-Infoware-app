# M B Infoware — Secure Quick-Commerce Android App

Native Android application (Kotlin + Jetpack Compose) for **M B Infoware**, Surendranagar's trusted technology store and printer service center since 1995.

## Key Features

- **Animated Launch & Mandatory Sign-In Gate**: Multi-stage animated launch screen followed by a mandatory Google Sign-In gate (Jetpack Credential Manager) and first-time account setup before exposing the storefront catalog.
- **Live Camera Face Login (`CameraX` + `ML Kit` + `Android Keystore`)**: Front-camera on-device facial landmark geometry and liveness scanning. Facial geometry templates are encrypted locally using hardware-backed Android Keystore (AES-256-GCM)—raw photographs never leave the device—with Android `BiometricPrompt` fallback.
- **Real-Time Cloud Database (Firebase Firestore)**: Live synchronized product catalog, shopping cart, saved addresses, wishlists, atomic order placement with GST tax invoices, printer service tickets, custom bulk quotes, and contact inquiries.
- **Zero-Trust Security & RBAC**:
  - Strict Firestore security rules enforcing per-user data isolation, schema validation, immutable audit logs, and verified administrator RBAC.
  - Dedicated **Security Center** featuring a live account security score, Face Login controls, dynamic `FLAG_SECURE` screenshot/screen-record protection, and an append-only cloud Security Audit Trail.
  - **Admin Console** (RBAC-protected) for live inventory stock management, order fulfillment transitions, service ticket updates, and quote handling.
- **Quick-Commerce Storefront UX**: Express 25-minute Surendranagar dispatch header with tap-to-switch delivery location, prominent search bar, visual category tiles, 2-column product cards with inline `ADD` / `- qty +` steppers, floating persistent bottom cart bar, and 1-screen express checkout with shareable GST invoices.
