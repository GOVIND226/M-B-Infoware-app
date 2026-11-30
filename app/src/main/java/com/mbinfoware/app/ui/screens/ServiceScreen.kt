package com.mbinfoware.app.ui.screens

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
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.InputValidators
import com.mbinfoware.app.data.model.formatTimestamp
import com.mbinfoware.app.ui.theme.ActionGreen
import com.mbinfoware.app.ui.theme.ActionGreenBorder
import com.mbinfoware.app.ui.theme.ActionGreenSoft
import com.mbinfoware.app.ui.theme.BorderHairline
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlueBorder
import com.mbinfoware.app.ui.theme.BrandBlueSoft
import com.mbinfoware.app.ui.theme.CanvasBg
import com.mbinfoware.app.ui.theme.InkMuted
import com.mbinfoware.app.ui.theme.InkPrimary
import com.mbinfoware.app.ui.theme.InkSecondary
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.viewmodel.StoreUiState

@Composable
fun ServiceScreen(
    state: StoreUiState,
    onCreateTicket: (
        customerName: String,
        phone: String,
        email: String,
        deviceModel: String,
        serialNumber: String,
        issueDescription: String,
        priority: String,
        onCreated: (String) -> Unit
    ) -> Unit
) {
    val profile = state.userProfile
    var customerName by rememberSaveable(profile?.id) { mutableStateOf(profile?.name.orEmpty()) }
    var phone by rememberSaveable(profile?.id) { mutableStateOf(profile?.phone.orEmpty()) }
    var email by rememberSaveable(profile?.id) { mutableStateOf(profile?.email.orEmpty()) }
    var deviceModel by rememberSaveable { mutableStateOf("") }
    var serialNumber by rememberSaveable { mutableStateOf("") }
    var issue by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf("Standard") }
    var lastTicketCode by rememberSaveable { mutableStateOf<String?>(null) }

    val priorities = listOf("Standard" to "Normal", "Urgent" to "Urgent", "Critical" to "Same Day")

    Box(modifier = Modifier.fillMaxSize().background(CanvasBg), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = 18.dp,
                end = 18.dp,
                top = 16.dp,
                bottom = if (state.cartCount > 0) 114.dp else 84.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Book Printer Repair",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = InkPrimary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "HP, Canon, Epson & Brother service in Surendranagar.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = InkSecondary
                    )
                }
            }

            if (lastTicketCode != null) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ActionGreenSoft,
                        border = BorderStroke(1.dp, ActionGreenBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = ActionGreen, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Repair booked! Your ticket number is $lastTicketCode. Our technician will contact you soon.",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = ActionGreen
                            )
                        }
                    }
                }
            }

            item {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                    border = BorderStroke(1.dp, BorderHairline),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Build, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Tell us about your printer",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = InkPrimary
                            )
                        }

                        OutlinedTextField(
                            value = customerName,
                            onValueChange = { customerName = it },
                            label = { Text("Your Name *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            label = { Text("Phone Number *") },
                            singleLine = true,
                            isError = phone.isNotBlank() && !InputValidators.isValidPhone(phone),
                            supportingText = if (phone.isNotBlank() && !InputValidators.isValidPhone(phone)) {
                                { Text("Enter a valid phone number (min 6 digits)") }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email Address *") },
                            singleLine = true,
                            isError = email.isNotBlank() && !InputValidators.isValidEmail(email),
                            supportingText = if (email.isNotBlank() && !InputValidators.isValidEmail(email)) {
                                { Text("Enter a valid email address") }
                            } else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = deviceModel,
                            onValueChange = { deviceModel = it },
                            label = { Text("Printer Brand & Model (e.g. HP LaserJet M1005) *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = serialNumber,
                            onValueChange = { if (it.length <= 80) serialNumber = it },
                            label = { Text("Serial Number (Optional — for warranty check)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth().testTag("service_serial_number_input")
                        )
                        OutlinedTextField(
                            value = issue,
                            onValueChange = { issue = it },
                            label = { Text("What is the problem? (min 5 chars) *") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text(
                            text = "How soon do you need help?",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = InkPrimary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            priorities.forEach { (key, label) ->
                                val isSelected = priority == key
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) BrandBlueSoft else CanvasBg,
                                    border = BorderStroke(1.dp, if (isSelected) BrandBlue else BorderHairline),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .semantics { selected = isSelected }
                                        .clickable(role = Role.RadioButton) { priority = key }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelLarge.copy(
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (isSelected) BrandBlue else InkSecondary
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Button(
                            onClick = {
                                onCreateTicket(customerName, phone, email, deviceModel, serialNumber, issue, priority) { code ->
                                    lastTicketCode = code
                                    deviceModel = ""
                                    serialNumber = ""
                                    issue = ""
                                }
                            },
                            enabled = !state.isBusy &&
                                (state.isGuestMode || InputValidators.isValidServiceTicketInput(customerName, phone, email, deviceModel, issue, priority)),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = BrandBlue,
                                contentColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("submit_service_ticket_button")
                        ) {
                            Text(
                                text = if (state.isGuestMode) "Sign In to Book Repair" else "Submit Repair Request",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }

            if (!state.isGuestMode) {
                item {
                    Text(
                        text = "Your Repair Requests (${state.serviceTickets.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = InkPrimary
                    )
                }

                if (state.serviceTickets.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "No repair requests yet. Fill out the form above whenever your printer needs help.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = InkSecondary,
                                modifier = Modifier.padding(20.dp)
                            )
                        }
                    }
                } else {
                    items(state.serviceTickets, key = { it.id }) { ticket ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = SurfaceWhite,
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ticket.deviceModel,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = InkPrimary
                                        )
                                        if (!ticket.serialNumber.isNullOrBlank()) {
                                            Text(
                                                text = "Serial: ${ticket.serialNumber}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = InkMuted
                                            )
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = if (ticket.status == "Resolved") ActionGreenSoft else BrandBlueSoft,
                                        border = BorderStroke(1.dp, if (ticket.status == "Resolved") ActionGreenBorder else BrandBlueBorder)
                                    ) {
                                        Text(
                                            text = ticket.status,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (ticket.status == "Resolved") ActionGreen else BrandBlue,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Text(ticket.issueDescription, style = MaterialTheme.typography.bodyMedium, color = InkSecondary)
                                Text(
                                    text = "Ticket ${ticket.ticketNumber} • ${ticket.priority} • ${formatTimestamp(ticket.createdAt)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = InkMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
