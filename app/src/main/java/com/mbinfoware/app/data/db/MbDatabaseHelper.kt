package com.mbinfoware.app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.mbinfoware.app.data.model.ContactMessage
import com.mbinfoware.app.data.model.OrderCustomerInfo
import com.mbinfoware.app.data.model.OrderItem
import com.mbinfoware.app.data.model.OrderRecord
import com.mbinfoware.app.data.model.Product
import com.mbinfoware.app.data.model.QuoteRequest
import com.mbinfoware.app.data.model.SavedAddress
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
import java.security.MessageDigest
import java.util.UUID

class MbDatabaseHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE products (
                id INTEGER PRIMARY KEY,
                name TEXT NOT NULL,
                category TEXT NOT NULL,
                brand TEXT NOT NULL,
                price REAL NOT NULL,
                original_price REAL NOT NULL,
                stock INTEGER NOT NULL,
                in_stock INTEGER NOT NULL,
                featured INTEGER NOT NULL,
                rating REAL NOT NULL,
                reviews INTEGER NOT NULL,
                specs TEXT NOT NULL,
                image_key TEXT NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE users (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                email TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL,
                phone TEXT NOT NULL DEFAULT '',
                face_id_enabled INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE session_state (
                id INTEGER PRIMARY KEY CHECK (id = 1),
                user_id TEXT
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE addresses (
                id TEXT PRIMARY KEY,
                user_id TEXT NOT NULL,
                label TEXT NOT NULL,
                first_name TEXT NOT NULL,
                last_name TEXT NOT NULL,
                phone TEXT NOT NULL,
                street TEXT NOT NULL,
                city TEXT NOT NULL,
                state TEXT NOT NULL,
                pincode TEXT NOT NULL,
                is_default INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE cart_items (
                product_id INTEGER PRIMARY KEY,
                quantity INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE wishlist (
                product_id INTEGER PRIMARY KEY
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE orders (
                id TEXT PRIMARY KEY,
                order_number TEXT NOT NULL UNIQUE,
                user_id TEXT NOT NULL,
                subtotal REAL NOT NULL,
                shipping REAL NOT NULL,
                total REAL NOT NULL,
                payment_method TEXT NOT NULL,
                status TEXT NOT NULL,
                first_name TEXT NOT NULL,
                last_name TEXT NOT NULL,
                email TEXT NOT NULL,
                phone TEXT NOT NULL,
                address TEXT NOT NULL,
                city TEXT NOT NULL,
                state TEXT NOT NULL,
                pincode TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE order_items (
                id TEXT PRIMARY KEY,
                order_id TEXT NOT NULL,
                product_id INTEGER NOT NULL,
                name TEXT NOT NULL,
                brand TEXT NOT NULL,
                price REAL NOT NULL,
                quantity INTEGER NOT NULL,
                image_key TEXT NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE service_tickets (
                id TEXT PRIMARY KEY,
                ticket_number TEXT NOT NULL UNIQUE,
                user_id TEXT,
                manufacturer_name TEXT NOT NULL,
                printer_model TEXT NOT NULL,
                customer_name TEXT NOT NULL,
                mobile_number TEXT NOT NULL,
                email TEXT NOT NULL,
                warranty_status TEXT NOT NULL,
                priority TEXT NOT NULL,
                issue_details TEXT NOT NULL,
                status TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE quotes (
                id TEXT PRIMARY KEY,
                product_id INTEGER NOT NULL,
                product_name TEXT NOT NULL,
                customer_name TEXT NOT NULL,
                mobile_number TEXT NOT NULL,
                email TEXT NOT NULL,
                quantity INTEGER NOT NULL,
                notes TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE contacts (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                email TEXT NOT NULL,
                phone TEXT NOT NULL,
                message TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )

        seedInitialData(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Keep schema forward-compatible
    }

    private fun seedInitialData(db: SQLiteDatabase) {
        val products = listOf(
            Product(
                id = 1,
                name = "Canon PIXMA G3000",
                category = "printers",
                brand = "Canon",
                price = 12999.0,
                originalPrice = 13999.0,
                stock = 15,
                inStock = true,
                featured = true,
                rating = 4.7,
                reviews = 18,
                specs = listOf("Refillable ink tank", "Wireless printing", "Home and office ready"),
                imageKey = "canon_printer"
            ),
            Product(
                id = 2,
                name = "HP LaserJet Pro M404n",
                category = "printers",
                brand = "HP",
                price = 24999.0,
                originalPrice = 26999.0,
                stock = 8,
                inStock = true,
                featured = true,
                rating = 4.8,
                reviews = 24,
                specs = listOf("Fast monochrome output", "Business-ready reliability", "Network printing"),
                imageKey = "hp_printer"
            ),
            Product(
                id = 3,
                name = "Dell XPS 13 Charger",
                category = "accessories",
                brand = "Dell",
                price = 2499.0,
                originalPrice = 2499.0,
                stock = 0,
                inStock = false,
                featured = false,
                rating = 4.5,
                reviews = 9,
                specs = listOf("Compact adapter", "Compatible replacement", "Travel-friendly"),
                imageKey = "dell_charger"
            ),
            Product(
                id = 4,
                name = "Logitech MX Master 3",
                category = "accessories",
                brand = "Logitech",
                price = 8999.0,
                originalPrice = 9999.0,
                stock = 23,
                inStock = true,
                featured = true,
                rating = 4.9,
                reviews = 31,
                specs = listOf("Ergonomic design", "Multi-device support", "Premium precision scroll"),
                imageKey = "logitech_mouse"
            ),
            Product(
                id = 5,
                name = "HP 12A Black LaserJet Toner Cartridge",
                category = "toner&ink",
                brand = "HP",
                price = 1899.0,
                originalPrice = 2199.0,
                stock = 40,
                inStock = true,
                featured = true,
                rating = 4.6,
                reviews = 14,
                specs = listOf("Up to 2,000 pages yield", "Sharp crisp black text", "Compatible with HP 1020 / M1005"),
                imageKey = "toner_banner"
            ),
            Product(
                id = 6,
                name = "Canon GI-790 Original Ink Bottle Set",
                category = "toner&ink",
                brand = "Canon",
                price = 1750.0,
                originalPrice = 1999.0,
                stock = 32,
                inStock = true,
                featured = false,
                rating = 4.8,
                reviews = 12,
                specs = listOf("CMYK 4-bottle value pack", "Spill-free refill nozzle", "For PIXMA G1010 / G2010 / G3000"),
                imageKey = "toner_banner"
            )
        )

        for (p in products) {
            val cv = ContentValues().apply {
                put("id", p.id)
                put("name", p.name)
                put("category", p.category)
                put("brand", p.brand)
                put("price", p.price)
                put("original_price", p.originalPrice)
                put("stock", p.stock)
                put("in_stock", if (p.inStock) 1 else 0)
                put("featured", if (p.featured) 1 else 0)
                put("rating", p.rating)
                put("reviews", p.reviews)
                put("specs", p.specs.joinToString(SPEC_SEP))
                put("image_key", p.imageKey)
            }
            db.insert("products", null, cv)
        }

        // Seed a sample trackable order matching the website placeholder (ORD-BA4D0059)
        val demoTime = System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000L
        val demoOrderId = "seed-order-1"
        db.insert("orders", null, ContentValues().apply {
            put("id", demoOrderId)
            put("order_number", "ORD-BA4D0059")
            put("user_id", "demo-user")
            put("subtotal", 12999.0)
            put("shipping", 0.0)
            put("total", 12999.0)
            put("payment_method", "online")
            put("status", "Shipped")
            put("first_name", "Rajesh")
            put("last_name", "Patel")
            put("email", "rajesh.patel@example.com")
            put("phone", "+91 98250 11223")
            put("address", "12 Jubilee Park, Near Milan Cinema Road")
            put("city", "Surendranagar")
            put("state", "Gujarat")
            put("pincode", "363002")
            put("created_at", demoTime)
        })
        db.insert("order_items", null, ContentValues().apply {
            put("id", "seed-order-item-1")
            put("order_id", demoOrderId)
            put("product_id", 1)
            put("name", "Canon PIXMA G3000")
            put("brand", "Canon")
            put("price", 12999.0)
            put("quantity", 1)
            put("image_key", "canon_printer")
        })

        // Seed a sample trackable service ticket matching the website placeholder (TKT-0485DCE3)
        db.insert("service_tickets", null, ContentValues().apply {
            put("id", "seed-ticket-1")
            put("ticket_number", "TKT-0485DCE3")
            put("user_id", "demo-user")
            put("manufacturer_name", "HP")
            put("printer_model", "LaserJet Pro M404dn")
            put("customer_name", "Dr. Sneha Mehta")
            put("mobile_number", "+91 94262 18263")
            put("email", "clinic@example.com")
            put("warranty_status", "In Warranty")
            put("priority", "High")
            put("issue_details", "Paper pickup roller intermittently jamming on tray 2 during multi-page diagnostic print jobs.")
            put("status", "In Progress")
            put("created_at", demoTime)
        })
    }

    fun getAllProducts(): List<Product> {
        val list = mutableListOf<Product>()
        readableDatabase.rawQuery("SELECT * FROM products ORDER BY id ASC", null).use { c ->
            while (c.moveToNext()) {
                val specsRaw = c.getString(c.getColumnIndexOrThrow("specs"))
                list.add(
                    Product(
                        id = c.getInt(c.getColumnIndexOrThrow("id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        category = c.getString(c.getColumnIndexOrThrow("category")),
                        brand = c.getString(c.getColumnIndexOrThrow("brand")),
                        price = c.getDouble(c.getColumnIndexOrThrow("price")),
                        originalPrice = c.getDouble(c.getColumnIndexOrThrow("original_price")),
                        stock = c.getInt(c.getColumnIndexOrThrow("stock")),
                        inStock = c.getInt(c.getColumnIndexOrThrow("in_stock")) == 1,
                        featured = c.getInt(c.getColumnIndexOrThrow("featured")) == 1,
                        rating = c.getDouble(c.getColumnIndexOrThrow("rating")),
                        reviews = c.getInt(c.getColumnIndexOrThrow("reviews")),
                        specs = if (specsRaw.isBlank()) emptyList() else specsRaw.split(SPEC_SEP),
                        imageKey = c.getString(c.getColumnIndexOrThrow("image_key"))
                    )
                )
            }
        }
        return list
    }

    // Cart
    fun getCartMap(): Map<Int, Int> {
        val map = linkedMapOf<Int, Int>()
        readableDatabase.rawQuery("SELECT product_id, quantity FROM cart_items", null).use { c ->
            while (c.moveToNext()) {
                map[c.getInt(0)] = c.getInt(1)
            }
        }
        return map
    }

    fun setCartQuantity(productId: Int, quantity: Int) {
        if (quantity <= 0) {
            writableDatabase.delete("cart_items", "product_id = ?", arrayOf(productId.toString()))
        } else {
            writableDatabase.insertWithOnConflict(
                "cart_items",
                null,
                ContentValues().apply {
                    put("product_id", productId)
                    put("quantity", quantity)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    fun clearCart() {
        writableDatabase.delete("cart_items", null, null)
    }

    // Wishlist
    fun getWishlistIds(): Set<Int> {
        val set = linkedSetOf<Int>()
        readableDatabase.rawQuery("SELECT product_id FROM wishlist", null).use { c ->
            while (c.moveToNext()) set.add(c.getInt(0))
        }
        return set
    }

    fun toggleWishlist(productId: Int) {
        val exists = readableDatabase.rawQuery(
            "SELECT 1 FROM wishlist WHERE product_id = ?",
            arrayOf(productId.toString())
        ).use { it.moveToFirst() }
        if (exists) {
            writableDatabase.delete("wishlist", "product_id = ?", arrayOf(productId.toString()))
        } else {
            writableDatabase.insertWithOnConflict(
                "wishlist",
                null,
                ContentValues().apply { put("product_id", productId) },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    // Auth & Users
    fun getActiveUser(): UserProfile? {
        val userId = readableDatabase.rawQuery(
            "SELECT user_id FROM session_state WHERE id = 1",
            null
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: return null
        return findUserById(userId)
    }

    fun setActiveUser(userId: String?) {
        if (userId == null) {
            writableDatabase.delete("session_state", null, null)
        } else {
            writableDatabase.insertWithOnConflict(
                "session_state",
                null,
                ContentValues().apply {
                    put("id", 1)
                    put("user_id", userId)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
        }
    }

    fun registerUser(name: String, email: String, password: String): Result<UserProfile> {
        val cleanEmail = email.trim().lowercase()
        val existing = findUserByEmail(cleanEmail)
        if (existing != null) {
            return Result.failure(IllegalArgumentException("An account with this email already exists."))
        }
        val user = UserProfile(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            email = cleanEmail,
            phone = "",
            faceIdEnabled = false,
            createdAt = System.currentTimeMillis()
        )
        writableDatabase.insert("users", null, ContentValues().apply {
            put("id", user.id)
            put("name", user.name)
            put("email", user.email)
            put("password_hash", hashPassword(password))
            put("phone", user.phone)
            put("face_id_enabled", 0)
            put("created_at", user.createdAt)
        })
        setActiveUser(user.id)
        return Result.success(user)
    }

    fun loginUser(email: String, password: String): Result<UserProfile> {
        val cleanEmail = email.trim().lowercase()
        readableDatabase.rawQuery(
            "SELECT * FROM users WHERE email = ?",
            arrayOf(cleanEmail)
        ).use { c ->
            if (!c.moveToFirst()) {
                return Result.failure(IllegalArgumentException("Invalid email or password."))
            }
            val storedHash = c.getString(c.getColumnIndexOrThrow("password_hash"))
            if (storedHash != hashPassword(password)) {
                return Result.failure(IllegalArgumentException("Invalid email or password."))
            }
            val user = cursorToUser(c)
            setActiveUser(user.id)
            return Result.success(user)
        }
    }

    fun loginOrCreateFaceDemoUser(): UserProfile {
        val faceUser = readableDatabase.rawQuery(
            "SELECT * FROM users WHERE face_id_enabled = 1 LIMIT 1",
            null
        ).use { c -> if (c.moveToFirst()) cursorToUser(c) else null }

        if (faceUser != null) {
            setActiveUser(faceUser.id)
            return faceUser
        }

        val email = "customer@mbinfoware.in"
        val existing = findUserByEmail(email)
        if (existing != null) {
            updateUserFaceId(existing.id, true)
            setActiveUser(existing.id)
            return existing.copy(faceIdEnabled = true)
        }

        val user = UserProfile(
            id = "demo-user",
            name = "MB Valued Customer",
            email = email,
            phone = "+91 94262 18263",
            faceIdEnabled = true,
            createdAt = System.currentTimeMillis()
        )
        writableDatabase.insertWithOnConflict("users", null, ContentValues().apply {
            put("id", user.id)
            put("name", user.name)
            put("email", user.email)
            put("password_hash", hashPassword("mbinfoware1995"))
            put("phone", user.phone)
            put("face_id_enabled", 1)
            put("created_at", user.createdAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
        setActiveUser(user.id)
        return user
    }

    fun updateUserProfile(userId: String, name: String, phone: String): UserProfile? {
        writableDatabase.update(
            "users",
            ContentValues().apply {
                put("name", name.trim())
                put("phone", phone.trim())
            },
            "id = ?",
            arrayOf(userId)
        )
        return findUserById(userId)
    }

    fun updateUserFaceId(userId: String, enabled: Boolean): UserProfile? {
        writableDatabase.update(
            "users",
            ContentValues().apply { put("face_id_enabled", if (enabled) 1 else 0) },
            "id = ?",
            arrayOf(userId)
        )
        return findUserById(userId)
    }

    private fun findUserById(id: String): UserProfile? =
        readableDatabase.rawQuery("SELECT * FROM users WHERE id = ?", arrayOf(id)).use { c ->
            if (c.moveToFirst()) cursorToUser(c) else null
        }

    private fun findUserByEmail(email: String): UserProfile? =
        readableDatabase.rawQuery("SELECT * FROM users WHERE email = ?", arrayOf(email)).use { c ->
            if (c.moveToFirst()) cursorToUser(c) else null
        }

    private fun cursorToUser(c: android.database.Cursor): UserProfile = UserProfile(
        id = c.getString(c.getColumnIndexOrThrow("id")),
        name = c.getString(c.getColumnIndexOrThrow("name")),
        email = c.getString(c.getColumnIndexOrThrow("email")),
        phone = c.getString(c.getColumnIndexOrThrow("phone")),
        faceIdEnabled = c.getInt(c.getColumnIndexOrThrow("face_id_enabled")) == 1,
        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
    )

    // Addresses
    fun getAddressesForUser(userId: String): List<SavedAddress> {
        val list = mutableListOf<SavedAddress>()
        readableDatabase.rawQuery(
            "SELECT * FROM addresses WHERE user_id = ? ORDER BY is_default DESC, id DESC",
            arrayOf(userId)
        ).use { c ->
            while (c.moveToNext()) {
                list.add(
                    SavedAddress(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        userId = c.getString(c.getColumnIndexOrThrow("user_id")),
                        label = c.getString(c.getColumnIndexOrThrow("label")),
                        firstName = c.getString(c.getColumnIndexOrThrow("first_name")),
                        lastName = c.getString(c.getColumnIndexOrThrow("last_name")),
                        phone = c.getString(c.getColumnIndexOrThrow("phone")),
                        street = c.getString(c.getColumnIndexOrThrow("street")),
                        city = c.getString(c.getColumnIndexOrThrow("city")),
                        state = c.getString(c.getColumnIndexOrThrow("state")),
                        pincode = c.getString(c.getColumnIndexOrThrow("pincode")),
                        isDefault = c.getInt(c.getColumnIndexOrThrow("is_default")) == 1
                    )
                )
            }
        }
        return list
    }

    fun upsertAddress(address: SavedAddress) {
        val db = writableDatabase
        val existingCount = getAddressesForUser(address.userId).size
        val makeDefault = address.isDefault || existingCount == 0
        if (makeDefault) {
            db.update(
                "addresses",
                ContentValues().apply { put("is_default", 0) },
                "user_id = ?",
                arrayOf(address.userId)
            )
        }
        db.insertWithOnConflict(
            "addresses",
            null,
            ContentValues().apply {
                put("id", address.id)
                put("user_id", address.userId)
                put("label", address.label)
                put("first_name", address.firstName)
                put("last_name", address.lastName)
                put("phone", address.phone)
                put("street", address.street)
                put("city", address.city)
                put("state", address.state)
                put("pincode", address.pincode)
                put("is_default", if (makeDefault) 1 else 0)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun setDefaultAddress(userId: String, addressId: String) {
        val db = writableDatabase
        db.update("addresses", ContentValues().apply { put("is_default", 0) }, "user_id = ?", arrayOf(userId))
        db.update("addresses", ContentValues().apply { put("is_default", 1) }, "id = ?", arrayOf(addressId))
    }

    fun deleteAddress(addressId: String) {
        writableDatabase.delete("addresses", "id = ?", arrayOf(addressId))
    }

    // Orders
    fun insertOrder(order: OrderRecord) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.insert("orders", null, ContentValues().apply {
                put("id", order.id)
                put("order_number", order.orderNumber)
                put("user_id", order.userId)
                put("subtotal", order.subtotal)
                put("shipping", order.shipping)
                put("total", order.total)
                put("payment_method", order.paymentMethod)
                put("status", order.status)
                put("first_name", order.customer.firstName)
                put("last_name", order.customer.lastName)
                put("email", order.customer.email)
                put("phone", order.customer.phone)
                put("address", order.customer.address)
                put("city", order.customer.city)
                put("state", order.customer.state)
                put("pincode", order.customer.pincode)
                put("created_at", order.createdAt)
            })
            for (item in order.items) {
                db.insert("order_items", null, ContentValues().apply {
                    put("id", item.id)
                    put("order_id", order.id)
                    put("product_id", item.productId)
                    put("name", item.name)
                    put("brand", item.brand)
                    put("price", item.price)
                    put("quantity", item.quantity)
                    put("image_key", item.imageKey)
                })
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getOrdersForUser(userId: String): List<OrderRecord> =
        queryOrders("SELECT * FROM orders WHERE user_id = ? ORDER BY created_at DESC", arrayOf(userId))

    fun getAllOrders(): List<OrderRecord> =
        queryOrders("SELECT * FROM orders ORDER BY created_at DESC", null)

    fun findOrderByNumber(orderNumber: String): OrderRecord? =
        queryOrders(
            "SELECT * FROM orders WHERE UPPER(order_number) = UPPER(?) LIMIT 1",
            arrayOf(orderNumber.trim())
        ).firstOrNull()

    private fun queryOrders(sql: String, args: Array<String>?): List<OrderRecord> {
        val list = mutableListOf<OrderRecord>()
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                val orderId = c.getString(c.getColumnIndexOrThrow("id"))
                val items = getOrderItems(orderId)
                list.add(
                    OrderRecord(
                        id = orderId,
                        orderNumber = c.getString(c.getColumnIndexOrThrow("order_number")),
                        userId = c.getString(c.getColumnIndexOrThrow("user_id")),
                        subtotal = c.getDouble(c.getColumnIndexOrThrow("subtotal")),
                        shipping = c.getDouble(c.getColumnIndexOrThrow("shipping")),
                        total = c.getDouble(c.getColumnIndexOrThrow("total")),
                        paymentMethod = c.getString(c.getColumnIndexOrThrow("payment_method")),
                        status = c.getString(c.getColumnIndexOrThrow("status")),
                        customer = OrderCustomerInfo(
                            firstName = c.getString(c.getColumnIndexOrThrow("first_name")),
                            lastName = c.getString(c.getColumnIndexOrThrow("last_name")),
                            email = c.getString(c.getColumnIndexOrThrow("email")),
                            phone = c.getString(c.getColumnIndexOrThrow("phone")),
                            address = c.getString(c.getColumnIndexOrThrow("address")),
                            city = c.getString(c.getColumnIndexOrThrow("city")),
                            state = c.getString(c.getColumnIndexOrThrow("state")),
                            pincode = c.getString(c.getColumnIndexOrThrow("pincode"))
                        ),
                        items = items,
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return list
    }

    private fun getOrderItems(orderId: String): List<OrderItem> {
        val items = mutableListOf<OrderItem>()
        readableDatabase.rawQuery(
            "SELECT * FROM order_items WHERE order_id = ?",
            arrayOf(orderId)
        ).use { c ->
            while (c.moveToNext()) {
                items.add(
                    OrderItem(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        productId = c.getInt(c.getColumnIndexOrThrow("product_id")),
                        name = c.getString(c.getColumnIndexOrThrow("name")),
                        brand = c.getString(c.getColumnIndexOrThrow("brand")),
                        price = c.getDouble(c.getColumnIndexOrThrow("price")),
                        quantity = c.getInt(c.getColumnIndexOrThrow("quantity")),
                        imageKey = c.getString(c.getColumnIndexOrThrow("image_key"))
                    )
                )
            }
        }
        return items
    }

    // Service Tickets
    fun insertServiceTicket(ticket: ServiceTicket) {
        writableDatabase.insert("service_tickets", null, ContentValues().apply {
            put("id", ticket.id)
            put("ticket_number", ticket.ticketNumber)
            put("user_id", ticket.userId)
            put("manufacturer_name", ticket.manufacturerName)
            put("printer_model", ticket.printerModel)
            put("customer_name", ticket.customerName)
            put("mobile_number", ticket.mobileNumber)
            put("email", ticket.email)
            put("warranty_status", ticket.warrantyStatus)
            put("priority", ticket.priority)
            put("issue_details", ticket.issueDetails)
            put("status", ticket.status)
            put("created_at", ticket.createdAt)
        })
    }

    fun getAllServiceTickets(): List<ServiceTicket> =
        queryTickets("SELECT * FROM service_tickets ORDER BY created_at DESC", null)

    fun getServiceTicketsForUser(userId: String): List<ServiceTicket> =
        queryTickets(
            "SELECT * FROM service_tickets WHERE user_id = ? ORDER BY created_at DESC",
            arrayOf(userId)
        )

    fun findTicketByNumber(ticketNumber: String): ServiceTicket? {
        val normalized = ticketNumber.trim().uppercase().replace(" ", "")
        val direct = queryTickets(
            "SELECT * FROM service_tickets WHERE UPPER(ticket_number) = ? LIMIT 1",
            arrayOf(normalized)
        ).firstOrNull()
        if (direct != null) return direct
        if (!normalized.startsWith("TKT-") && !normalized.startsWith("SRV-")) {
            return queryTickets(
                "SELECT * FROM service_tickets WHERE UPPER(ticket_number) = ? LIMIT 1",
                arrayOf("TKT-$normalized")
            ).firstOrNull()
        }
        return null
    }

    private fun queryTickets(sql: String, args: Array<String>?): List<ServiceTicket> {
        val list = mutableListOf<ServiceTicket>()
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                list.add(
                    ServiceTicket(
                        id = c.getString(c.getColumnIndexOrThrow("id")),
                        ticketNumber = c.getString(c.getColumnIndexOrThrow("ticket_number")),
                        userId = c.getString(c.getColumnIndexOrThrow("user_id")),
                        manufacturerName = c.getString(c.getColumnIndexOrThrow("manufacturer_name")),
                        printerModel = c.getString(c.getColumnIndexOrThrow("printer_model")),
                        customerName = c.getString(c.getColumnIndexOrThrow("customer_name")),
                        mobileNumber = c.getString(c.getColumnIndexOrThrow("mobile_number")),
                        email = c.getString(c.getColumnIndexOrThrow("email")),
                        warrantyStatus = c.getString(c.getColumnIndexOrThrow("warranty_status")),
                        priority = c.getString(c.getColumnIndexOrThrow("priority")),
                        issueDetails = c.getString(c.getColumnIndexOrThrow("issue_details")),
                        status = c.getString(c.getColumnIndexOrThrow("status")),
                        createdAt = c.getLong(c.getColumnIndexOrThrow("created_at"))
                    )
                )
            }
        }
        return list
    }

    // Quotes & Contacts
    fun insertQuote(quote: QuoteRequest) {
        writableDatabase.insert("quotes", null, ContentValues().apply {
            put("id", quote.id)
            put("product_id", quote.productId)
            put("product_name", quote.productName)
            put("customer_name", quote.customerName)
            put("mobile_number", quote.mobileNumber)
            put("email", quote.email)
            put("quantity", quote.quantity)
            put("notes", quote.notes)
            put("created_at", quote.createdAt)
        })
    }

    fun insertContact(contact: ContactMessage) {
        writableDatabase.insert("contacts", null, ContentValues().apply {
            put("id", contact.id)
            put("name", contact.name)
            put("email", contact.email)
            put("phone", contact.phone)
            put("message", contact.message)
            put("created_at", contact.createdAt)
        })
    }

    private fun hashPassword(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest("mb_infoware_salt:$raw".toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val DB_NAME = "mb_infoware.db"
        private const val DB_VERSION = 1
        private const val SPEC_SEP = "|||"
    }
}
