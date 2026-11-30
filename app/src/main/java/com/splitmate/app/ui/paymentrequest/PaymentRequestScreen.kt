package com.splitmate.app.ui.paymentrequest

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.splitmate.app.data.integration.UpiLinkResult
import com.splitmate.app.data.integration.UpiQrCodeHelper
import com.splitmate.app.data.integration.WhatsAppLaunchResult
import com.splitmate.app.domain.util.MoneyCalculator
import com.splitmate.app.ui.components.PaymentStatusBadge
import com.splitmate.app.ui.components.PersonAvatar
import com.splitmate.app.ui.theme.StitchPrimaryBright

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentRequestScreen(
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: PaymentRequestViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is PaymentRequestEvent.Message -> snackbarHostState.showSnackbar(event.text)
            }
        }
    }

        val person = state.person
        val symbol = state.currencySymbol
        val linkSuccess = state.upiLinkResult as? UpiLinkResult.Success

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = { Text("Request Payment", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            if (!state.isLoading && person != null && linkSuccess != null) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    shadowElevation = 6.dp
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Button(
                            onClick = {
                                val amountFormatted = MoneyCalculator.formatRupees(
                                    state.amountToBePaidPaise,
                                    symbol
                                )
                                val cardBitmap = UpiQrCodeHelper.generateShareableQrCardBitmap(
                                    upiLink = linkSuccess.linkString,
                                    payeeName = state.creditorName,
                                    payeeUpiId = state.creditorUpiId,
                                    amountFormatted = amountFormatted,
                                    expenseLabel = state.expenseDescription
                                )
                                when (
                                    viewModel.whatsAppLauncher.launchWithQr(
                                        context = context,
                                        phoneNumber = person.phoneNumber,
                                        message = state.whatsappMessage,
                                        qrBitmap = cardBitmap
                                    )
                                ) {
                                    WhatsAppLaunchResult.Launched -> {
                                        viewModel.recordReminderAttempt(person.id, state.amountToBePaidPaise)
                                        viewModel.emitMessage(
                                            "Opened WhatsApp with UPI QR & payment details for ${person.name}."
                                        )
                                    }
                                    WhatsAppLaunchResult.InvalidPhoneNumber -> {
                                        viewModel.emitMessage(
                                            "Add a valid phone number for ${person.name} to send via WhatsApp"
                                        )
                                    }
                                    WhatsAppLaunchResult.WhatsAppNotAvailable -> {
                                        viewModel.emitMessage("WhatsApp is not installed on this device")
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StitchPrimaryBright,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Request Payment via WhatsApp",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        if (person == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Debtor record not found")
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Debtor & Amount Summary Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                PersonAvatar(name = person.name, size = 46.dp)
                                Column {
                                    Text(
                                        text = person.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = person.phoneNumber.ifBlank { "No phone number saved" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            PaymentStatusBadge(status = state.paymentStatus)
                        }

                        HorizontalDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Expense Description",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = state.expenseDescription,
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text = "Amount to Be Paid",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = MoneyCalculator.formatRupees(state.amountToBePaidPaise, symbol),
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Owed: ${MoneyCalculator.formatRupees(state.totalOwedPaise, symbol)}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = "Paid: ${MoneyCalculator.formatRupees(state.alreadyPaidPaise, symbol)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Creditor UPI Details & Generated UPI Deep Link
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Creditor UPI Details",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Account Holder", style = MaterialTheme.typography.bodyMedium)
                            Text(state.creditorName, style = MaterialTheme.typography.titleMedium)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Creditor's UPI ID", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = state.creditorUpiId.ifBlank { "Not configured" },
                                style = MaterialTheme.typography.titleMedium,
                                color = if (state.creditorUpiId.isBlank()) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                        }

                        if (linkSuccess != null) {
                            HorizontalDivider()
                            val qrBitmap = remember(linkSuccess.linkString) {
                                UpiQrCodeHelper.generateQrBitmap(linkSuccess.linkString, sizePx = 560)
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Scan & Pay UPI QR Code",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    color = Color.White,
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = "UPI Payment QR Code",
                                        modifier = Modifier
                                            .size(196.dp)
                                            .padding(10.dp)
                                    )
                                }
                                Text(
                                    text = "Direct QR scan or UPI ID avoids P2P deep-link declines in PhonePe & GPay.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        clipboard.setPrimaryClip(
                                            ClipData.newPlainText("UPI ID", state.creditorUpiId)
                                        )
                                        viewModel.emitMessage("UPI ID copied: ${state.creditorUpiId}")
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy UPI ID", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val amountFormatted = MoneyCalculator.formatRupees(
                                            state.amountToBePaidPaise,
                                            symbol
                                        )
                                        val cardBitmap = UpiQrCodeHelper.generateShareableQrCardBitmap(
                                            upiLink = linkSuccess.linkString,
                                            payeeName = state.creditorName,
                                            payeeUpiId = state.creditorUpiId,
                                            amountFormatted = amountFormatted,
                                            expenseLabel = state.expenseDescription
                                        )
                                        val shared = UpiQrCodeHelper.shareQrOnWhatsApp(
                                            context = context,
                                            qrBitmap = cardBitmap,
                                            captionText = state.whatsappMessage,
                                            phoneNumber = person.phoneNumber
                                        )
                                        if (shared) {
                                            viewModel.recordReminderAttempt(person.id, state.amountToBePaidPaise)
                                            viewModel.emitMessage("Opened WhatsApp for ${person.name} with UPI QR")
                                        } else {
                                            viewModel.emitMessage("No app available to share QR code")
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.QrCode2, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Share QR", maxLines = 1)
                                }
                            }

                            HorizontalDivider()
                            Text(
                                text = "Generated UPI Payment Link",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = linkSuccess.linkString,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(
                                        ClipData.newPlainText("UPI Payment Link", linkSuccess.linkString)
                                    )
                                    viewModel.emitMessage("UPI payment link copied")
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.ContentCopy, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy UPI Link")
                            }
                        } else {
                            val errorMessage = when (state.upiLinkResult) {
                                UpiLinkResult.MissingPayeeUpiId ->
                                    "Please configure your UPI ID in Settings before requesting payment."
                                UpiLinkResult.InvalidUpiId ->
                                    "Your saved UPI ID (${state.creditorUpiId}) is invalid. Update it in Settings."
                                UpiLinkResult.RequestsDisabled ->
                                    "UPI payment requests are currently disabled in Settings."
                                UpiLinkResult.InvalidAmount ->
                                    "This balance is already settled (₹0 remaining)."
                                is UpiLinkResult.Success -> ""
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Text(
                                        text = errorMessage,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            if (state.upiLinkResult != UpiLinkResult.InvalidAmount) {
                                OutlinedButton(
                                    onClick = onOpenSettings,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Settings, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Configure UPI in Settings")
                                }
                            }
                        }
                    }
                }
            }

            // WhatsApp Message Preview
            if (linkSuccess != null) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "WhatsApp Message Preview",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = state.whatsappMessage,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(14.dp)
                                )
                            }
                            Text(
                                text = "Request Payment via WhatsApp sends both the scannable QR card and payment text. Payment status updates only after you confirm receipt.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    when (
                                        viewModel.whatsAppLauncher.launch(
                                            context = context,
                                            phoneNumber = person.phoneNumber,
                                            message = state.whatsappMessage
                                        )
                                    ) {
                                        WhatsAppLaunchResult.Launched -> {
                                            viewModel.recordReminderAttempt(person.id, state.amountToBePaidPaise)
                                            viewModel.emitMessage(
                                                "Opened direct WhatsApp chat for ${person.name}."
                                            )
                                        }
                                        WhatsAppLaunchResult.InvalidPhoneNumber -> {
                                            viewModel.emitMessage(
                                                "Add a valid phone number for ${person.name} for direct chat"
                                            )
                                        }
                                        WhatsAppLaunchResult.WhatsAppNotAvailable -> {
                                            viewModel.emitMessage("WhatsApp is not installed on this device")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Send Text Only (Direct Chat)")
                            }
                        }
                    }
                }
            }
        }
    }
}
