package com.mbinfoware.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.BusinessInfo
import com.mbinfoware.app.data.model.FaqCatalog
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.ui.theme.BorderHairline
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
        "2008" to "Opened our certified multi-brand printer repair workshop for homes, banks, and offices.",
        "2018" to "Moved to our flagship Mega Mall showroom (Shops 55–58) with full OEM toner & hardware stock.",
        "2026" to "Launched our easy mobile app for quick ordering, repair booking, and instant AI store support."
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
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
                        "For over 30 years, M B Infoware has been Surendranagar's trusted store for genuine printers, laptop chargers, original toners, and dependable printer service.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                    Text(
                        "Showroom: ${BusinessInfo.ADDRESS_FULL}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkPrimary,
                        fontWeight = FontWeight.Medium
                    )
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

@Composable
fun ContactScreen(
    state: StoreUiState,
    onBack: () -> Unit,
    onSubmitContact: (name: String, email: String, phone: String, subject: String, message: String, onSuccess: () -> Unit) -> Unit
) {
    val profile = state.userProfile
    var name by remember(profile?.id) { mutableStateOf(profile?.name.orEmpty()) }
    var email by remember(profile?.id) { mutableStateOf(profile?.email.orEmpty()) }
    var phone by remember(profile?.id) { mutableStateOf(profile?.phone.orEmpty()) }
    var subject by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = InkPrimary)
                }
                Text(
                    "Contact Store",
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
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Send Us a Message", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = InkPrimary)
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Your Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone Number *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Topic *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = message, onValueChange = { message = it }, label = { Text("How can we help? *") }, minLines = 3, modifier = Modifier.fillMaxWidth())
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
                        Text("Send Message", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun FaqScreen(onBack: () -> Unit) {
    var expandedQuestion by remember { mutableStateOf<String?>(FaqCatalog.items.firstOrNull()?.question) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(CanvasBg)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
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
                modifier = Modifier.fillMaxWidth().clickable {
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
                            contentDescription = null,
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
