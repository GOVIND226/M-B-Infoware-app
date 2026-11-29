# Security Summary

This document summarizes the end-to-end security, database integrity, and authentication review of the **M B Infoware** Android application (`com.mbinfoware.app`), including every issue fixed and proof-of-concept verification performed against the live Cloud Firestore rules emulator and JVM unit test suite.

## Reviewed Files

- **Database Security & Schema**: `firestore.rules`, `firebase-blueprint.json`, `firestore.test.js`
- **Authentication & Device Security**: `GoogleAuthHelper.kt`, `SecurityVault.kt`, `FaceScanScreen.kt`, `SplashAndAuthScreens.kt`, `SecurityAndAdminScreens.kt`
- **Data & Repository Layer**: `Models.kt`, `InputValidators.kt`, `FirestoreStoreRepository.kt`, `FirestoreErrorHandler.kt`, `StoreViewModel.kt`
- **UI & Navigation**: `MainActivity.kt`, `MbInfowareApp.kt`, `HomeScreen.kt`, `ShopScreen.kt`, `ServiceScreen.kt`, `OrderTrackingScreen.kt`, `CartAndCheckoutScreens.kt`, `AccountScreen.kt`, `InfoScreens.kt`, `CommonUi.kt`
- **Build & Manifest**: `AndroidManifest.xml`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `firebase_applet_config.xml`

## Issues Resolved

| Issue | Fix | Impact |
| --- | --- | --- |
| **Face Login fallback auto-unlock on unprotected devices** (`FaceScanScreen.kt`) | Removed the silent `onVerified(...)` bypass when `BiometricPrompt` cannot authenticate (e.g., no screen lock/PIN configured) or when `FragmentActivity` is unavailable. The flow now blocks unlock and logs a failed verification event. | Prevents anyone holding a device without a system PIN/lock from bypassing Face Login with a single tap. |
| **Face Login auto-enrollment during verification on missing local template** (`FaceScanScreen.kt`) | Removed automatic re-enrollment of any live face when `FaceScanMode.VERIFY` finds no local Keystore vector (such as on a new device or after clearing app storage). Users must now verify with device PIN/biometrics or sign out. | Prevents an attacker from clearing app storage and registering their own face to unlock a victim's Face-Login-protected account. |
| **Client-forged order totals, GST, and shipping fees** (`firestore.rules`, `FirestoreStoreRepository.kt`) | Added strict arithmetic enforcement inside `isValidOrderRecord` in `firestore.rules` verifying exact 18% GST rounding, shipping fee rules (`₹0` only for subtotals `>= ₹5,000`, `₹149` below), and `total == subtotal + gst + shipping`, mirrored by `InputValidators` before writes. | Blocks modified clients from submitting ₹1 totals, ₹0 GST, or free shipping on sub-threshold orders. |
| **Profile sync failure bypassing onboarding & Face Login gates** (`StoreViewModel.kt`, `MbInfowareApp.kt`) | Converted the authenticated storefront entry to fail-closed when `userProfile == null`, presenting an explicit Retry / Sign Out gate instead of rendering the storefront, and surfaced `errorBanner` inside `MbInfowareApp.kt`. | Guarantees that onboarding and mandatory Face Login checks can never be skipped during network errors or cold-start races. |
| **Rapid cart double-tap race condition causing write rejection** (`FirestoreStoreRepository.kt`) | Converted `setCartQuantity` into an atomic Cloud Firestore transaction (`db.runTransaction`) that reads current document existence, preserves `createdAt`, and caps quantity at `minOf(50, product.stock)`. | Eliminates spurious permission errors on rapid "Add" taps and enforces stock bounds at write time. |
| **Whitespace-only input bypass & duplicate form submissions** (`InputValidators.kt`, `StoreViewModel.kt`, UI screens) | Unified trimmed validation across Checkout, Service Tickets, Bulk Quotes, Contact, Profile, and Addresses; added `isBusy` duplicate-submission guards, out-of-stock button disablement, and an order cancellation confirmation dialog. | Prevents invalid writes from hitting Firestore rules and prevents accidental duplicate orders or unintended cancellations. |
| **Null resource evaluation noise on invalid Firestore updates** (`firestore.rules`) | Added `resource != null &&` guards across all `allow update` rules (`products`, `users`, `addresses`, `cart`, `orders`, `service_tickets`, `quotes`, `contacts`). | Keeps rules evaluation clean and fail-closed on malformed client writes. |
| **Unimplemented payment options & website review parity** (`CartAndCheckoutScreens.kt`, `InputValidators.kt`, `firestore.rules`, `ShopScreen.kt`, `FirestoreStoreRepository.kt`) | Simplified checkout and database rules strictly to **Cash on Delivery**, added cloud-backed **Customer Product Reviews** (`/products/{productId}/reviews/{uid}`) with 1-review-per-user rules, added silent cloud catalog auto-seeding for the verified store owner, and cleared all Kotlin deprecation warnings. | Eliminates dead-end payment methods, completes full customer feature parity, and achieves a zero-warning release build. |

## Safeguards Verified

| Area | Mechanism | Coverage |
| --- | --- | --- |
| **Authentication** | Google Sign-In via Android Jetpack `CredentialManager` (`GetSignInWithGoogleOption`) + Firebase Auth (`idToken` exchange). No anonymous login, no hardcoded credentials or OAuth secrets. | `GoogleAuthHelper.kt`, `SplashAndAuthScreens.kt`, `MbInfowareApp.kt` |
| **Authorization & Ownership** | Deny-by-default Firestore rules with per-user `request.auth.uid` isolation on profiles, addresses, carts, wishlists, orders, line items, service tickets, quotes, contacts, and audit logs. | `firestore.rules` (verified across 13 automated emulator test suites) |
| **Admin RBAC & Email Verification** | Admin writes require `request.auth.token.email_verified == true` or verified membership in `/admins/{uid}`. Customers cannot read/write `/admins` or escalate via shadow fields (`isAdmin`). | `firestore.rules`, `firestore.test.js` (Tests 02, 03, 05) |
| **Tamper-Evident Audit Logging** | `/users/{userId}/security_logs/{logId}` allows owner creation with strict event/status whitelists and unconditionally denies `update` and `delete`. | `firestore.rules`, `firestore.test.js` (Test 09) |
| **On-Device Biometric Privacy** | Facial geometry templates are stored exclusively on-device in `SharedPreferences` encrypted via Android Keystore (`AES/GCM/NoPadding`, 256-bit key); raw photographs are never stored or uploaded; only a SHA-256 hash is synced to Firestore. | `SecurityVault.kt`, `FaceScanScreen.kt` |
| **Atomic Checkout Integrity** | Order document + immutable `/orders/{orderId}/items/{itemId}` subcollection writes execute in a single Firestore `WriteBatch`, with rules verifying parent existence via `existsAfter`/`getAfter` and blocking orphaned line items. | `FirestoreStoreRepository.kt`, `firestore.rules`, `firestore.test.js` (Tests 10, 11) |
| **Screen Protection & Cleartext Guard** | Optional `FLAG_SECURE` screen shield toggle in `MainActivity.kt`; `usesCleartextTraffic="false"` and `allowBackup="false"` in `AndroidManifest.xml`. | `MainActivity.kt`, `AndroidManifest.xml` |

---

## PoC Verification

### PoC 1 — Face Login Bypass Prevention (AUDIT-001)

- **Scenario A (No Screen Lock Fallback)**: Previously, tapping *"Use Phone PIN / Biometric"* on a device with no system screen lock hit the `else` branch in `launchDeviceBiometricFallback()`, which immediately executed `onVerified("BIOMETRIC", ...)` and unlocked the storefront without any authentication.
  - **After Fix**: `FaceScanScreen.kt` checks `BiometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) != BIOMETRIC_SUCCESS` and refuses unlock, setting an error prompt and logging `FACE_LOGIN_FAILED` to `/users/{uid}/security_logs`.
- **Scenario B (Missing Local Template Re-Enrollment)**: Previously, clearing app storage wiped `mb_infoware_secure_vault`, making `enrolledVector == null` during `FaceScanMode.VERIFY`. The ML Kit camera callback then auto-enrolled whichever person was in front of the camera and immediately unlocked the account.
  - **After Fix**: When `mode == FaceScanMode.VERIFY && enrolledVector == null`, camera verification is disabled; the screen requires verified device PIN/biometric (`BiometricPrompt`) or signing out.

### PoC 2 — Forged Order Financial Totals, GST & Free Shipping (AUDIT-002)

- **Attack Payloads Tested Against Live Firestore Emulator (`127.0.0.1:8085`)**:
  1. `subtotal: 13499, gst: 2430, shipping: 0, total: 1` (forged ₹1 grand total) -> **DENIED (`PERMISSION_DENIED`)**
  2. `subtotal: 13499, gst: 0, shipping: 0, total: 13499` (forged ₹0 GST) -> **DENIED (`PERMISSION_DENIED`)**
  3. `subtotal: 2899, gst: 522, shipping: 0, total: 3421` (forged free shipping under ₹5,000) -> **DENIED (`PERMISSION_DENIED`)**
  4. `subtotal: 2899, gst: 522, shipping: 149, total: 3570` (legitimate low-subtotal order) -> **ALLOWED**
  5. `subtotal: 5000, gst: 900, shipping: 0, total: 5900` (legitimate free-shipping threshold order) -> **ALLOWED**
- **Verification Command**: `FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js` (Test 10 — Passed).

### PoC 3 — Cart Rapid Double-Tap Race Condition (AUDIT-003)

- **Attack / Failure Scenario**: Two rapid taps on "ADD" caused two concurrent `setCartQuantity` calls to see `existsInCart == false` and issue `.set(...)` with a new `createdAt` timestamp. The second write violated `incoming().createdAt == existing().createdAt` in `firestore.rules` and failed with `PERMISSION_DENIED`.
- **Verification**:
  - `firestore.test.js` Test 08 explicitly confirms that calling `.set()` with a mutated `createdAt` on an existing cart item is denied by Firestore rules.
  - `FirestoreStoreRepository.setCartQuantity` now runs inside `db.runTransaction { tx -> ... }`, atomically checking `tx.get(ref).exists()` and issuing `tx.update(...)` with preserved `createdAt` if present, or `tx.set(...)` on first insert.

### PoC 4 — Profile Sync Failure Fail-Closed Gate (AUDIT-004)

- **Failure Scenario**: Previously, if the initial Firestore profile snapshot returned `null` or errored, `isLoadingProfile` flipped to `false` while `userProfile` remained `null`. Both `if (profile != null && !profile.onboardingCompleted)` and `if (profile != null && profile.faceEnrolled && profile.faceLoginRequired)` evaluated to `false`, allowing direct access to the storefront.
- **Verification**: `StoreViewModel.observeUserProfile` keeps `isLoadingProfile = true` until a non-null `UserProfile` arrives or an error occurs, and `MbInfowareApp.kt` explicitly blocks rendering on `if (profile == null)` with a Retry / Sign Out gate.
