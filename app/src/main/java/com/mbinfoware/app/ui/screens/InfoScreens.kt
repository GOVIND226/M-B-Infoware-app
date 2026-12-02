package com.mbinfoware.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.FaqCatalog
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BorderStrong
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.StoreUiState

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val milestones = listOf(
        "1995" to "Started M B Infoware in Surendranagar as a trusted computer and printer shop.",
        "2008" to "Expanded B2B printer, OEM toner, and IT supplies distribution for offices, banks, and schools.",
        "2018" to "Moved to our flagship Mega Mall showroom (Shops 55–58) with full OEM toner & hardware stock.",
        "2026" to "Launched our mobile app for hyperlocal Surendranagar ordering, B2B bulk quotes, and AI store support."
    )

    Box(modifier = Modifier.fillMaxSize().background(CanvasBg), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = InkPrimary)
                    }
                    Text(
                        "About ${BusinessInfo.NAME}",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkPrimary
                    )
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline)
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            BusinessInfo.TAGLINE,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = BrandBlue
                        )
                        Text(
                            "For over 30 years, M B Infoware has been Surendranagar's trusted store for genuine printers, laptop chargers, original toners, and B2B office hardware.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkSecondary
                        )
                        Text(
                            "Showroom: ${BusinessInfo.ADDRESS_FULL}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = InkPrimary,
                            fontWeight = FontWeight.Medium
                        )
                        Text("Phone: ${BusinessInfo.PHONE_DISPLAY} • Email: ${BusinessInfo.EMAIL}", style = MaterialTheme.typography.bodySmall, color = InkSecondary)
                        Text("Hours: ${BusinessInfo.HOURS}", style = MaterialTheme.typography.bodySmall, color = InkMuted)
                    }
                }
            }
            items(milestones) { (year, desc) ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(year, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold), color = BrandBlue)
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(desc, style = MaterialTheme.typography.bodyMedium, color = InkSecondary)
                    }
                }
            }
        }
    }
}

@Composable
fun ContactScreen(
    state: StoreUiState,
    onBack: () -> Unit,
    onSubmitContact: (name: String, email: String, phone: String, subject: String, message: String, onSuccess: () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val profile = state.userProfile
    var name by rememberSaveable(profile?.id) { mutableStateOf(profile?.name.orEmpty()) }
    var email by rememberSaveable(profile?.id) { mutableStateOf(profile?.email.orEmpty()) }
    var phone by rememberSaveable(profile?.id) { mutableStateOf(profile?.phone.orEmpty()) }
    var subject by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize().background(CanvasBg), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = InkPrimary)
                    }
                    Text(
                        "Contact Store",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkPrimary
                    )
                }
            }

            // Direct Store Showroom & 1-Tap Reachability Card
            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Visit or Call Our Showroom", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                        }
                        Text(BusinessInfo.ADDRESS_FULL, style = MaterialTheme.typography.bodyMedium, color = InkSecondary)
                        Text("Phone: ${BusinessInfo.PHONE_DISPLAY} • Email: ${BusinessInfo.EMAIL}", style = MaterialTheme.typography.bodySmall, color = InkPrimary, fontWeight = FontWeight.SemiBold)
                        Text(BusinessInfo.HOURS, style = MaterialTheme.typography.labelMedium, color = InkMuted)

                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${BusinessInfo.PHONE_RAW}"))) }
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Call Store", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/${BusinessInfo.WHATSAPP_NUMBER}"))) }
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, BorderStrong),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text("WhatsApp", color = ActionGreen, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline)
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Send Us a Message", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it },
                            label = { Text("Your Name *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email *") },
                            singleLine = true,
                            isError = email.isNotBlank() && !InputValidators.isValidEmail(email),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text("Phone Number *") },
                            singleLine = true,
                            isError = phone.isNotBlank() && !InputValidators.isValidPhone(phone),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = subject,
                            onValueChange = { subject = it },
                            label = { Text("Topic *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = message,
                            onValueChange = { message = it },
                            label = { Text("How can we help? (min 5 chars) *") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = {
                                onSubmitContact(name, email, phone, subject, message) {
                                    subject = ""
                                    message = ""
                                }
                            },
                            enabled = !state.isBusy && InputValidators.isValidContactInput(name, email, phone, subject, message),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White),
                            modifier = Modifier.fillMaxWidth().height(50.dp)
                        ) {
                            Text(if (state.isGuestMode) "Sign In & Send Message" else "Send Message", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FaqScreen(onBack: () -> Unit) {
    var expandedQuestion by rememberSaveable { mutableStateOf<String?>(FaqCatalog.items.firstOrNull()?.question) }

    Box(modifier = Modifier.fillMaxSize().background(CanvasBg), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = InkPrimary)
                    }
                    Text(
                        "Common Questions",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkPrimary
                    )
                }
            }
            items(FaqCatalog.items) { faq ->
                val isOpen = expandedQuestion == faq.question
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = SurfaceWhite,
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { stateDescription = if (isOpen) "Expanded" else "Collapsed" }
                        .clickable(role = Role.Button) {
                            expandedQuestion = if (isOpen) null else faq.question
                        }
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(faq.category.uppercase(), style = MaterialTheme.typography.labelSmall, color = BrandBlue, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(faq.question, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                            }
                            Icon(
                                if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (isOpen) "Collapse answer" else "Expand answer",
                                tint = InkSecondary
                            )
                        }
                        if (isOpen) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(faq.answer, style = MaterialTheme.typography.bodyMedium, color = InkSecondary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val sections = listOf(
        "1. Data We Collect" to "When you sign in with Google or place an order, M B Infoware collects your name, Google email address, Firebase User ID, phone number, delivery address, cart items, Cash-on-Delivery orders, bulk quote requests, FCM push notification tokens, and AI Store Assistant messages. When you grant optional foreground Location permission, your approximate/precise location is used strictly to pre-fill your fallback delivery address and check local Surendranagar pincode serviceability—we never track location in the background, nor do we collect camera photos, biometric templates, or advertising IDs.",
        "2. How Your Data Is Used & AI Processing" to "Your data is used strictly to deliver products, respond to bulk quotes, issue GST-inclusive bills, and power our in-app AI Store Assistant. When you ask the AI Assistant about orders, cart items, or bulk quotes, relevant context from your account is securely processed via Google Firebase AI Logic (Gemini). We never sell or share customer data with advertisers.",
        "3. Security & Storage" to "Data is encrypted in transit over HTTPS/TLS and stored in Google Cloud Firestore with per-user access isolation. Signing out clears your local device cache.",
        "4. Account & Data Deletion" to "You can permanently delete your account and personal data anytime in Account -> Manage Profile -> Delete Account & Data (or via our web deletion request page). Your profile, addresses, cart, wishlist, and AI chat history are erased immediately. Completed tax invoice records required under Indian GST law (72-month retention) have your account link anonymized.",
        "5. Contact & Grievance Officer" to "${BusinessInfo.NAME}, ${BusinessInfo.ADDRESS_FULL}. Email: ${BusinessInfo.EMAIL} • Phone: ${BusinessInfo.PHONE_DISPLAY}."
    )

    LegalDocumentScaffold(
        title = "Privacy Policy",
        subtitle = "Effective November 30, 2026 • India DPDP & Google Play Compliant",
        webUrl = BusinessInfo.PRIVACY_POLICY_URL,
        sections = sections,
        onBack = onBack,
        onOpenWeb = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BusinessInfo.PRIVACY_POLICY_URL))) }
        }
    )
}

@Composable
fun TermsOfServiceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val sections = listOf(
        "1. GST-Inclusive Pricing & Delivery Fees" to "All product prices displayed in the M B Infoware app are in Indian Rupees (₹) and already include 18% GST (9% CGST + 9% SGST). Orders with taxable value ≥ ₹5,000 receive FREE delivery; smaller orders include a ₹149 delivery fee. Payment is Cash on Delivery.",
        "2. Surendranagar Local Service Area" to "Express 25–45 minute doorstep delivery currently covers Surendranagar (363001), Surendranagar GIDC (363002), Ratanpar & Joravarnagar (363020), Wadhwan (363030), and Wadhwan GIDC (363035) Monday–Saturday, 10:00 AM–7:00 PM. Buyers outside active zones can enquire on WhatsApp for custom B2B or courier dispatch.",
        "3. Order Cancellation & OEM Warranties" to "Orders can be cancelled directly inside My Orders while in 'Placed' status before dispatch. Products carry official OEM warranties (Canon, HP, Dell, Logitech) per invoice terms.",
        "4. AI Store Assistant Disclaimer" to "AI Assistant replies are generated to help you browse and compare products. Live prices, stock availability, and totals shown at Checkout are final and authoritative. You can report any inaccurate or unsafe AI reply directly inside the chat sheet."
    )

    LegalDocumentScaffold(
        title = "Terms of Service",
        subtitle = "${BusinessInfo.NAME} • Surendranagar, Gujarat",
        webUrl = BusinessInfo.TERMS_URL,
        sections = sections,
        onBack = onBack,
        onOpenWeb = {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BusinessInfo.TERMS_URL))) }
        }
    )
}

@Composable
private fun LegalDocumentScaffold(
    title: String,
    subtitle: String,
    @Suppress("UNUSED_PARAMETER") webUrl: String,
    sections: List<Pair<String, String>>,
    onBack: () -> Unit,
    onOpenWeb: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize().background(CanvasBg), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = InkPrimary)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold), color = InkPrimary)
                        Text(subtitle, style = MaterialTheme.typography.labelMedium, color = InkSecondary)
                    }
                }
            }
            items(sections) { (heading, body) ->
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(heading, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = BrandBlue)
                        Text(body, style = MaterialTheme.typography.bodyMedium, color = InkSecondary)
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = onOpenWeb,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, BorderStrong),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("View Web Version", color = BrandBlue, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
