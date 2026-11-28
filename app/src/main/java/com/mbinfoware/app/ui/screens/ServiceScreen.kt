package com.mbinfoware.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mbinfoware.app.data.model.AppPage
import com.mbinfoware.app.data.model.ServiceTicket
import com.mbinfoware.app.data.model.UserProfile
import com.mbinfoware.app.data.model.formatDisplayDate
import com.mbinfoware.app.ui.components.MbFooter
import com.mbinfoware.app.ui.theme.BrandBlue
import com.mbinfoware.app.ui.theme.BrandBlue100
import com.mbinfoware.app.ui.theme.BrandBlue200
import com.mbinfoware.app.ui.theme.BrandBlueDark
import com.mbinfoware.app.ui.theme.BrandSoft
import com.mbinfoware.app.ui.theme.DangerRed
import com.mbinfoware.app.ui.theme.DangerRedDark
import com.mbinfoware.app.ui.theme.DangerSoft
import com.mbinfoware.app.ui.theme.Slate100
import com.mbinfoware.app.ui.theme.Slate200
import com.mbinfoware.app.ui.theme.Slate50
import com.mbinfoware.app.ui.theme.Slate500
import com.mbinfoware.app.ui.theme.Slate600
import com.mbinfoware.app.ui.theme.Slate700
import com.mbinfoware.app.ui.theme.Slate900
import com.mbinfoware.app.ui.theme.SuccessBorder
import com.mbinfoware.app.ui.theme.SuccessGreen
import com.mbinfoware.app.ui.theme.SuccessSoft
import com.mbinfoware.app.ui.theme.SuccessText
import com.mbinfoware.app.ui.theme.SurfaceWhite
import com.mbinfoware.app.ui.theme.WarningSoft
import com.mbinfoware.app.ui.theme.WarningText
import com.mbinfoware.app.ui.theme.cyberGridBackground

@Composable
fun ServiceScreen(
    user: UserProfile?,
    serviceTickets: List<ServiceTicket>,
    lastRaisedTicketNumber: String?,
    trackedTicket: ServiceTicket?,
    ticketTrackError: String,
    onRaiseTicket: (
        manufacturer: String,
        model: String,
        customerName: String,
        mobile: String,
        email: String,
        warranty: String,
        priority: String,
        issue: String
    ) -> Unit,
    onTrackTicket: (String) -> Unit,
    onNavigate: (AppPage) -> Unit
) {
    var manufacturer by remember { mutableStateOf("") }
    var printerModel by remember { mutableStateOf("") }
    var customerName by remember { mutableStateOf(user?.name.orEmpty()) }
    var mobileNumber by remember { mutableStateOf(user?.phone.orEmpty()) }
    var email by remember { mutableStateOf(user?.email.orEmpty()) }
    var warrantyStatus by remember { mutableStateOf("Out of Warranty") }
    var priority by remember { mutableStateOf("Low") }
    var issueDetails by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf("") }

    var trackInput by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .cyberGridBackground()
            .verticalScroll(rememberScrollState())
            .testTag("service_screen")
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            Text(
                text = "Printer Service Request",
                style = MaterialTheme.typography.displayMedium.copy(color = Slate900),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Raise a service ticket for printer issues and our team will contact you.",
                style = MaterialTheme.typography.bodyLarge.copy(color = Slate600),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(20.dp))

            // Service Ticket Form Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = manufacturer,
                        onValueChange = { manufacturer = it },
                        label = { Text("Manufacturer Name *") },
                        placeholder = { Text("Ex: HP, Canon, Epson") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = printerModel,
                        onValueChange = { printerModel = it },
                        label = { Text("Printer Model *") },
                        placeholder = { Text("Ex: LaserJet Pro M404dn") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customerName,
                        onValueChange = { customerName = it },
                        label = { Text("Customer Name *") },
                        placeholder = { Text("Your full name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = mobileNumber,
                        onValueChange = { mobileNumber = it },
                        label = { Text("Mobile Number *") },
                        placeholder = { Text("+91 98765 43210") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = { email = it },
                        label = { Text("E-mail ID *") },
                        placeholder = { Text("yourname@email.com") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Warranty Status *", style = MaterialTheme.typography.labelMedium.copy(color = Slate700))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("In Warranty", "Out of Warranty").forEach { option ->
                            FilterChip(
                                selected = warrantyStatus == option,
                                onClick = { warrantyStatus = option },
                                label = { Text(option) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BrandBlue,
                                    selectedLabelColor = SurfaceWhite
                                )
                            )
                        }
                    }

                    Text("Priority Level *", style = MaterialTheme.typography.labelMedium.copy(color = Slate700))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Low", "Medium", "High").forEach { level ->
                            FilterChip(
                                selected = priority == level,
                                onClick = { priority = level },
                                label = { Text(level) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = BrandSoft,
                                    selectedLabelColor = BrandBlueDark
                                )
                            )
                        }
                    }

                    OutlinedTextField(
                        value = issueDetails,
                        onValueChange = { issueDetails = it },
                        label = { Text("Issue with Product *") },
                        placeholder = { Text("Describe the printer issue in detail...") },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (formError.isNotEmpty()) {
                        Text(formError, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    }

                    Button(
                        onClick = {
                            if (manufacturer.isBlank() || printerModel.isBlank() || customerName.isBlank() ||
                                mobileNumber.isBlank() || email.isBlank() || issueDetails.isBlank()
                            ) {
                                formError = "Please complete all required fields to raise a service ticket."
                            } else {
                                formError = ""
                                onRaiseTicket(
                                    manufacturer,
                                    printerModel,
                                    customerName,
                                    mobileNumber,
                                    email,
                                    warrantyStatus,
                                    priority,
                                    issueDetails
                                )
                                manufacturer = ""
                                printerModel = ""
                                issueDetails = ""
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                        contentPadding = PaddingValues(vertical = 15.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("raise_service_ticket_button")
                    ) {
                        Text("Raise Service Ticket", style = MaterialTheme.typography.titleSmall)
                    }

                    if (lastRaisedTicketNumber != null) {
                        Surface(
                            color = SuccessSoft,
                            border = BorderStroke(1.dp, SuccessBorder),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(
                                    "Service ticket raised successfully.",
                                    style = MaterialTheme.typography.titleSmall.copy(color = SuccessText)
                                )
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    color = SurfaceWhite,
                                    border = BorderStroke(1.dp, SuccessBorder),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            "Ticket: $lastRaisedTicketNumber",
                                            style = MaterialTheme.typography.titleSmall.copy(color = SuccessText)
                                        )
                                        Button(
                                            onClick = {
                                                trackInput = lastRaisedTicketNumber
                                                onTrackTicket(lastRaisedTicketNumber)
                                            },
                                            colors = ButtonDefaults.buttonColors(containerColor = SuccessGreen),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text("Track Now", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Track Service Ticket Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text("Track Service Ticket", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Enter your ticket number to check current status (sample: TKT-0485DCE3).",
                        style = MaterialTheme.typography.bodyMedium.copy(color = Slate600)
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = trackInput,
                            onValueChange = { trackInput = it },
                            placeholder = { Text("Ex: TKT-0485DCE3") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("track_ticket_input")
                        )
                        Button(
                            onClick = { onTrackTicket(trackInput) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = BrandBlue),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                            modifier = Modifier.testTag("track_ticket_button")
                        ) {
                            Text("Track")
                        }
                    }

                    if (ticketTrackError.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(ticketTrackError, color = DangerRed, style = MaterialTheme.typography.bodySmall)
                    }

                    if (trackedTicket != null) {
                        Spacer(Modifier.height(16.dp))
                        Surface(
                            color = BrandSoft,
                            border = BorderStroke(1.dp, BrandBlue200),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Ticket: ${trackedTicket.ticketNumber}",
                                        style = MaterialTheme.typography.titleSmall.copy(color = BrandBlueDark)
                                    )
                                    Surface(
                                        color = SurfaceWhite,
                                        border = BorderStroke(1.dp, BrandBlue200),
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text(
                                            trackedTicket.status,
                                            style = MaterialTheme.typography.labelMedium.copy(color = BrandBlue),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                Text("Printer: ${trackedTicket.formattedPrinter}", style = MaterialTheme.typography.bodySmall.copy(color = BrandBlueDark))
                                Text("Customer: ${trackedTicket.customerName}", style = MaterialTheme.typography.bodySmall.copy(color = BrandBlueDark))
                                HorizontalDivider(color = BrandBlue200, modifier = Modifier.padding(vertical = 4.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Warranty: ${trackedTicket.warrantyStatus}", style = MaterialTheme.typography.labelMedium.copy(color = Slate900))
                                    Text("Priority: ${trackedTicket.priority}", style = MaterialTheme.typography.labelMedium.copy(color = Slate900))
                                }
                                Text("Issue: ${trackedTicket.issueDetails}", style = MaterialTheme.typography.bodySmall.copy(color = Slate700))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            // Service History Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceWhite),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.History, contentDescription = null, tint = BrandBlue, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Recent Service Tickets", style = MaterialTheme.typography.headlineSmall.copy(color = Slate900))
                    }
                    Spacer(Modifier.height(14.dp))

                    if (serviceTickets.isEmpty()) {
                        Surface(
                            color = Slate50,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                "You haven't raised any service tickets yet.",
                                style = MaterialTheme.typography.bodyMedium.copy(color = Slate500),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(24.dp)
                            )
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            serviceTickets.forEach { ticket ->
                                val (priorityBg, priorityFg) = when (ticket.priority) {
                                    "High" -> DangerSoft to DangerRedDark
                                    "Medium" -> WarningSoft to WarningText
                                    else -> Slate100 to Slate700
                                }
                                Surface(
                                    onClick = {
                                        trackInput = ticket.ticketNumber
                                        onTrackTicket(ticket.ticketNumber)
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, Slate200),
                                    color = SurfaceWhite,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(ticket.ticketNumber, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                                Surface(color = priorityBg, shape = RoundedCornerShape(50)) {
                                                    Text(
                                                        "${ticket.priority} Priority",
                                                        style = MaterialTheme.typography.labelSmall.copy(color = priorityFg),
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                    )
                                                }
                                            }
                                            Surface(
                                                color = BrandSoft,
                                                border = BorderStroke(1.dp, BrandBlue100),
                                                shape = RoundedCornerShape(50)
                                            ) {
                                                Text(
                                                    ticket.status,
                                                    style = MaterialTheme.typography.labelSmall.copy(color = BrandBlue),
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            "${ticket.formattedPrinter} • ${ticket.warrantyStatus} • ${formatDisplayDate(ticket.createdAt)}",
                                            style = MaterialTheme.typography.bodySmall.copy(color = Slate600)
                                        )
                                        Surface(
                                            color = Slate50,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                ticket.issueDetails,
                                                style = MaterialTheme.typography.bodySmall.copy(color = Slate700),
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        MbFooter(isLoggedIn = user != null, onNavigate = onNavigate)
    }
}
