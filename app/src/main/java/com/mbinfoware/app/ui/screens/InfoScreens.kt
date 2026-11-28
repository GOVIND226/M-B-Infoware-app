package com.mbinfoware.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.FaqCatalog
import com.mbinfoware.app.ui.components.MbFooter
import com.mbinfoware.app.ui.components.openEmailClient
import com.mbinfoware.app.ui.components.openExternalUrl
import com.mbinfoware.app.ui.components.openPhoneDialer
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlue100
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.Slate200
import com.mbinfoware.app.ui.theme.Slate400
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.Slate600
import com.mbinfoware.app.ui.theme.Slate700
import com.mbinfoware.app.ui.theme.Slate900
import com.mbinfoware.app.ui.theme.SuccessGreen
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.WhatsAppGreen
import com.mbinfoware.app.ui.theme.cyberGridBackground

@Composable
fun AboutScreen(
    isLoggedIn: Boolean,
    onNavigate: (AppPage) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .testTag("about_screen")
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp)) {
            Text(
                text = "About MB Infoware",
                style = MaterialTheme.typography.displayMedium.copy(color = Slate900),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(18.dp))

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Since 1995, MB Infoware has been your trusted partner in premium technology solutions. What started as a small printer shop has evolved into one of India's most reliable sources for printers and laptop accessories.",
                        style = MaterialTheme.typography.bodyLarge.copy(color = Slate700)
                    )
                    Text(
                        text = "With nearly 30 years of experience, we've served over 10,000 happy customers, always maintaining our commitment to quality, service, and trust.",
                        style = MaterialTheme.typography.bodyLarge.copy(color = Slate700)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(
                    "30+" to "Years of business continuity and customer relationships.",
                    "Store + Service" to "Product sales, quote handling, and printer service workflows in one place.",
                    "Local First" to "A Surendranagar business with approachable support and practical guidance."
                ).forEach { (headline, desc) ->
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, BrandBlue100),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text(headline, style = MaterialTheme.typography.headlineMedium.copy(color = BrandBlue))
                            Spacer(Modifier.height(4.dp))
                            Text(desc, style = MaterialTheme.typography.bodyMedium.copy(color = Slate600))
                        }
                    }
                }
            }
        }

        TimelineSection()
        MbFooter(isLoggedIn = isLoggedIn, onNavigate = onNavigate)
    }
}

@Composable
fun ContactScreen(
    isLoggedIn: Boolean,
    contactSubmitted: Boolean,
    onSubmitContact: (name: String, email: String, phone: String, message: String) -> Unit,
    onResetFlag: () -> Unit,
    onNavigate: (AppPage) -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .testTag("contact_screen")
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp)) {
            Text(
                text = "Contact Us",
                style = MaterialTheme.typography.displayMedium.copy(color = Slate900),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(18.dp))

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Get in Touch", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { openPhoneDialer(context) }
                    ) {
                        Icon(Icons.Outlined.Phone, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(BusinessInfo.PHONE, style = MaterialTheme.typography.bodyMedium.copy(color = Slate900))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { openEmailClient(context) }
                    ) {
                        Icon(Icons.Outlined.Email, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(BusinessInfo.EMAIL, style = MaterialTheme.typography.bodyMedium.copy(color = Slate900))
                    }
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(BusinessInfo.LOCATION, style = MaterialTheme.typography.bodyMedium.copy(color = Slate700))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Schedule, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(BusinessInfo.HOURS_SHORT, style = MaterialTheme.typography.bodyMedium.copy(color = Slate700))
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Send us a Message", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                    Text(
                        "Use this form for product enquiries, purchase help, bulk pricing, or general support.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = Slate600)
                    )
                    OutlinedTextField(value = name, onValueChange = { name = it; onResetFlag() }, label = { Text("Your Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = email, onValueChange = { email = it; onResetFlag() }, label = { Text("Your Email *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Your Phone") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = message, onValueChange = { message = it; onResetFlag() }, label = { Text("Your Message *") }, minLines = 4, modifier = Modifier.fillMaxWidth())

                    if (errorMsg.isNotEmpty()) {
                        Text(errorMsg, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    }
                    if (contactSubmitted) {
                        Text(
                            "Thanks! Your message has been received. We will get back to you soon.",
                            color = SuccessGreen,
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }

                    Button(
                        onClick = {
                            if (name.isBlank() || email.isBlank() || message.isBlank()) {
                                errorMsg = "Please complete all required fields."
                            } else {
                                errorMsg = ""
                                onSubmitContact(name, email, phone, message)
                                name = ""; email = ""; phone = ""; message = ""
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                        contentPadding = PaddingValues(vertical = 14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("contact_submit_button")
                    ) {
                        Text("Send Message", style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }

        MbFooter(isLoggedIn = isLoggedIn, onNavigate = onNavigate)
    }
}

@Composable
fun FaqScreen(
    isLoggedIn: Boolean,
    onNavigate: (AppPage) -> Unit
) {
    val context = LocalContext.current
    var activeCategory by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var openQuestionKey by remember { mutableStateOf<String?>(null) }

    val displayedQuestions = remember(activeCategory, searchQuery) {
        if (searchQuery.isBlank()) {
            FaqCatalog[activeCategory].questions
        } else {
            val q = searchQuery.trim().lowercase()
            FaqCatalog.flatMap { it.questions }.filter {
                it.question.lowercase().contains(q) || it.answer.lowercase().contains(q)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .testTag("faq_screen")
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 28.dp)) {
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(BrandBlue100),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.HelpOutline, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(32.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Frequently Asked Questions",
                    style = MaterialTheme.typography.displayMedium.copy(color = Slate900),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Find answers to common questions about our products, orders, services, and account features.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(18.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search for a question...") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = Slate400) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search", tint = Slate400)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SurfaceWhite, RoundedCornerShape(16.dp))
            )

            if (searchQuery.isBlank()) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FaqCatalog.forEachIndexed { idx, cat ->
                        FilterChip(
                            selected = activeCategory == idx,
                            onClick = {
                                activeCategory = idx
                                openQuestionKey = null
                            },
                            label = { Text(cat.name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = BrandSoft,
                                selectedLabelColor = BrandBlueDark
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                displayedQuestions.forEach { item ->
                    val isOpen = openQuestionKey == item.question
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                        border = BorderStroke(1.dp, Slate200),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { openQuestionKey = if (isOpen) null else item.question }
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.question,
                                    style = MaterialTheme.typography.titleSmall.copy(color = Slate900),
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Icon(
                                    imageVector = if (isOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = if (isOpen) BrandBlue else Slate400
                                )
                            }
                            AnimatedVisibility(visible = isOpen) {
                                Text(
                                    text = item.answer,
                                    style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
                                    modifier = Modifier.padding(top = 10.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (displayedQuestions.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No questions found", style = MaterialTheme.typography.titleMedium)
                    Text("Try a different search term or browse categories.", style = MaterialTheme.typography.bodySmall.copy(color = Slate500))
                }
            }

            Spacer(Modifier.height(24.dp))

            // Still Have Questions CTA
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                border = BorderStroke(1.dp, BrandBlue100),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(22.dp).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Still Have Questions?", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Can't find what you're looking for? Our team is here to help.",
                        style = MaterialTheme.typography.bodyMedium.copy(color = Slate600),
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = {
                            openExternalUrl(context, BusinessInfo.whatsappUri("Hello MB Infoware, I have a question."))
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = WhatsAppGreen),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(vertical = 13.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Chat on WhatsApp")
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { openPhoneDialer(context) },
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(vertical = 13.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Call Us")
                    }
                }
            }
        }

        MbFooter(isLoggedIn = isLoggedIn, onNavigate = onNavigate)
    }
}
