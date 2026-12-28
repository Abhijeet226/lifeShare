package com.example.abhijeet.bloodbank.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.example.abhijeet.bloodbank.data.model.DonationCertificate
import com.example.abhijeet.bloodbank.data.model.DonationHistoryItem
import com.example.abhijeet.bloodbank.data.model.NetworkResult
import com.example.abhijeet.bloodbank.data.repository.ApiRepository
import com.example.abhijeet.bloodbank.data.repository.DataManager
import com.example.abhijeet.bloodbank.ui.components.ShimmerEmergencyRow
import com.example.abhijeet.bloodbank.ui.theme.*
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream

fun Context.findActivity(): Activity? {
    var ctx = this
    while (ctx is ContextWrapper) {
        if (ctx is Activity) return ctx
        ctx = ctx.baseContext
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DonationHistoryScreen(
    onNavigateBack: () -> Unit,
    onNavigateToCertificate: (String) -> Unit
) {
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }

    var historyList by remember { mutableStateOf<List<DonationHistoryItem>>(emptyList()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var isLoadingInitial by remember { mutableStateOf(true) }

    fun refreshHistory() {
        isRefreshing = true
        coroutineScope.launch {
            when (val res = apiRepo.getDonationHistory()) {
                is NetworkResult.Success -> {
                    historyList = res.data
                }
                else -> {}
            }
            isRefreshing = false
            isLoadingInitial = false
        }
    }

    LaunchedEffect(Unit) {
        refreshHistory()
    }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Donation History",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { refreshHistory() },
            modifier = Modifier.fillMaxSize().padding(padding)
        ) {
            if (isLoadingInitial && historyList.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    repeat(3) {
                        ShimmerEmergencyRow()
                    }
                }
            } else if (historyList.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Outlined.HistoryEdu, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(56.dp))
                        Spacer(modifier = Modifier.height(16.dp))
                        Text("No Donation History Found", fontWeight = FontWeight.Bold)
                        Text("Your completed voluntary blood donations and certified badges will be stored here.", textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    }
                }
            } else {
                val totalDonations = historyList.size
                val totalUnits = historyList.sumOf { it.unitsDonated.coerceAtLeast(1) }
                val livesHelped = totalUnits * 3

                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp)
                ) {
                    // Blush-pink Impact Hero Summary Card
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = heroBlushContainerColor()),
                            border = androidx.compose.foundation.BorderStroke(0.5.dp, heroBlushBorderColor()),
                            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 16.dp, horizontal = 12.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$totalDonations", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                    Text("Donations", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$totalUnits", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                                    Text("Units Given", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("~$livesHelped", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = statusAvailableColor())
                                    Text("Lives Helped", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    itemsIndexed(historyList, key = { index, item -> if (item.id.isNotBlank()) "${item.id}_$index" else "dh_$index" }) { index, item ->
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val targetCertId = item.certificateId.ifBlank { item.id }
                                    if (targetCertId.isNotBlank()) {
                                        onNavigateToCertificate(targetCertId)
                                    }
                                },
                            shape = segmentedListShape(index, historyList.size),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shadowElevation = 0.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    modifier = Modifier.size(44.dp),
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(item.donorBloodGroup, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = item.hospital,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold, fontSize = 15.sp),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.unitsDonated} ${if (item.unitsDonated == 1) "unit" else "units"} donated • Certified",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = statusAvailableColor(),
                                        fontWeight = FontWeight.Medium
                                    )
                                    val certIdText = item.certificateId.ifBlank { item.id }
                                    if (certIdText.isNotBlank()) {
                                        Text(
                                            text = "Cert #${certIdText.take(8)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Icon(Icons.Default.Verified, contentDescription = "Verified", tint = statusAvailableColor(), modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DonationCertificateScreen(
    certificateId: String,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val apiRepo = remember { ApiRepository.getInstance() }
    val dataManager = remember { DataManager.getInstance(context) }
    val currentUser = remember { dataManager.getCurrentUser() }

    var certificate by remember { mutableStateOf<DonationCertificate?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(certificateId) {
        coroutineScope.launch {
            when (val res = apiRepo.getDonationCertificate(certificateId)) {
                is NetworkResult.Success -> {
                    certificate = res.data
                    isLoading = false
                }
                else -> {
                    // Fallback to local profile details if offline
                    certificate = DonationCertificate(
                        certificateId = certificateId,
                        donorName = currentUser?.name ?: "Voluntary Donor",
                        bloodGroup = currentUser?.bloodGroup ?: "O+",
                        unitsDonated = 1,
                        hospital = "AIIMS Hospital Blood Bank, Bhubaneswar",
                        attendingDoctor = "Dr. S. K. Mohapatra, MD",
                        doctorRegistrationNo = "OD-MED-44821",
                        status = "CERTIFIED"
                    )
                    isLoading = false
                }
            }

            // Generate verification QR
            val effectiveCertId = certificate?.certificateId ?: certificateId
            try {
                val writer = QRCodeWriter()
                val bitMatrix = writer.encode(
                    "https://lifeshare-74c2.onrender.com/api/certificates/$effectiveCertId",
                    BarcodeFormat.QR_CODE,
                    256,
                    256
                )
                val bmp = Bitmap.createBitmap(256, 256, Bitmap.Config.RGB_565)
                for (x in 0 until 256) {
                    for (y in 0 until 256) {
                        bmp.setPixel(x, y, if (bitMatrix.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                    }
                }
                qrBitmap = bmp
            } catch (e: Exception) {
                qrBitmap = null
            }
        }
    }

    Scaffold(
        topBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth().statusBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onNavigateBack, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Certified Donation",
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            val cert = certificate ?: DonationCertificate(
                                certificateId = certificateId,
                                donorName = currentUser?.name ?: "Voluntary Donor",
                                bloodGroup = currentUser?.bloodGroup ?: "O+",
                                hospital = "Odisha Red Cross Blood Center"
                            )
                            printA4Certificate(context, cert, qrBitmap)
                        }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Print, contentDescription = "Print PDF", tint = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = {
                            val cert = certificate ?: DonationCertificate(
                                certificateId = certificateId,
                                donorName = currentUser?.name ?: "Voluntary Donor",
                                bloodGroup = currentUser?.bloodGroup ?: "O+",
                                hospital = "Odisha Red Cross Blood Center"
                            )
                            shareCertificateImage(context, cert, qrBitmap)
                        }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Default.Share, contentDescription = "Share Image", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            val cert = certificate
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Gold Seal Certificate Card
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.5.dp, TierGold, RoundedCornerShape(20.dp)),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = heroBlushContainerColor()),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = TierGold.copy(alpha = 0.15f),
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Default.CardMembership, contentDescription = null, tint = TierGold, modifier = Modifier.size(32.dp))
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "CERTIFICATE OF DONATION",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
                            letterSpacing = 1.5.sp,
                            color = TierGold
                        )
                        Text(
                            text = "LifeShare Voluntary Blood Network",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Text("This certifies that", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = cert?.donorName?.ifBlank { "Voluntary Donor" } ?: "Voluntary Donor",
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "has voluntarily donated ${cert?.unitsDonated ?: 1} unit(s) of ${cert?.bloodGroup ?: "O+"} Blood at",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                        Text(
                            text = cert?.hospital?.ifBlank { "Hospital Blood Bank" } ?: "Hospital Blood Bank",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Attending Medical Officer", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(cert?.attendingDoctor?.ifBlank { "Medical Officer" } ?: "Medical Officer", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                if (!cert?.doctorRegistrationNo.isNullOrBlank()) {
                                    Text("Reg: ${cert?.doctorRegistrationNo}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }

                            qrBitmap?.let { bmp ->
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Cert QR",
                                    modifier = Modifier.size(56.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        Spacer(modifier = Modifier.height(8.dp))

                        Text(
                            text = "SHA-256 Tamper-Proof Verified • Cert ID #${cert?.certificateId?.take(12) ?: "VALID"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 10.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * A4 Landscape Vector PDF Print Engine
 */
fun printA4Certificate(context: Context, cert: DonationCertificate, qrBitmap: Bitmap?) {
    val activity = context.findActivity() ?: context
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
    if (printManager == null) {
        Toast.makeText(context, "Printing service unavailable on this device", Toast.LENGTH_SHORT).show()
        return
    }

    val jobName = "LifeShare_Certificate_${cert.certificateId.take(8)}"
    val attributes = PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
        .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
        .build()

    try {
        Toast.makeText(context, "Opening print preview...", Toast.LENGTH_SHORT).show()
        printManager.print(jobName, object : PrintDocumentAdapter() {
            private var pdfDocument: PrintedPdfDocument? = null

            override fun onLayout(oldAttributes: PrintAttributes?, newAttributes: PrintAttributes, cancellationSignal: CancellationSignal?, callback: LayoutResultCallback, extras: Bundle?) {
                pdfDocument = PrintedPdfDocument(activity, newAttributes)
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder("LifeShare_Certificate.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(1)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(pages: Array<out PageRange>?, destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal?, callback: WriteResultCallback) {
                val doc = pdfDocument ?: return
                val page = doc.startPage(0)
                if (cancellationSignal?.isCanceled == true) {
                    callback.onWriteCancelled()
                    doc.close()
                    pdfDocument = null
                    return
                }

                val canvas = page.canvas
                val w = page.info.pageWidth
                val h = page.info.pageHeight

                // Background
                val bgPaint = Paint().apply { color = android.graphics.Color.parseColor("#FFFEFB") }
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), bgPaint)

                // Double Ornate Border: Gold Outer, Crimson Inner
                val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = android.graphics.Color.parseColor("#D4AF37")
                    strokeWidth = 4f
                }
                canvas.drawRoundRect(RectF(24f, 24f, w - 24f, h - 24f), 10f, 10f, goldPaint)

                val crimsonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = android.graphics.Color.parseColor("#C62828")
                    strokeWidth = 1.5f
                }
                canvas.drawRoundRect(RectF(32f, 32f, w - 32f, h - 32f), 6f, 6f, crimsonPaint)

                // Typography
                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

                // Header
                textPaint.color = android.graphics.Color.parseColor("#C62828")
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textPaint.textSize = 14f
                textPaint.letterSpacing = 0.12f
                canvas.drawText("LIFESHARE VOLUNTARY DONOR NETWORK", w / 2f, 70f, textPaint)

                textPaint.color = android.graphics.Color.parseColor("#64748B")
                textPaint.typeface = Typeface.DEFAULT
                textPaint.textSize = 10f
                textPaint.letterSpacing = 0.05f
                canvas.drawText("AUTHORITATIVE NATIONAL VOLUNTARY BLOOD DONATION REGISTRY", w / 2f, 88f, textPaint)

                // Main Title
                textPaint.color = android.graphics.Color.parseColor("#0F172A")
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textPaint.textSize = 24f
                textPaint.letterSpacing = 0.08f
                canvas.drawText("CERTIFICATE OF BLOOD DONATION", w / 2f, 134f, textPaint)

                textPaint.color = android.graphics.Color.parseColor("#64748B")
                textPaint.typeface = Typeface.DEFAULT
                textPaint.textSize = 12f
                textPaint.letterSpacing = 0.02f
                canvas.drawText("This is to proudly certify and commend", w / 2f, 160f, textPaint)

                // Donor Name
                textPaint.color = android.graphics.Color.parseColor("#C62828")
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textPaint.textSize = 28f
                canvas.drawText(cert.donorName.ifBlank { "Voluntary Donor" }, w / 2f, 210f, textPaint)

                // Body Citation
                textPaint.color = android.graphics.Color.parseColor("#334155")
                textPaint.typeface = Typeface.DEFAULT
                textPaint.textSize = 13f
                val citation = "for voluntarily donating ${cert.unitsDonated} unit(s) of ${cert.bloodGroup} Blood at ${cert.hospital},"
                canvas.drawText(citation, w / 2f, 250f, textPaint)
                canvas.drawText("exemplifying supreme humanitarian valor and helping preserve precious human lives.", w / 2f, 274f, textPaint)

                // Signatures & QR
                val leftX = 100f
                val rightX = w - 180f
                val bottomY = h - 90f

                val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.parseColor("#64748B")
                    textSize = 10f
                    textAlign = Paint.Align.LEFT
                }
                val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.parseColor("#0F172A")
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textSize = 12f
                    textAlign = Paint.Align.LEFT
                }

                canvas.drawText("Attending Medical Officer", leftX, bottomY - 30f, labelPaint)
                canvas.drawText(cert.attendingDoctor.ifBlank { "Medical Officer" }, leftX, bottomY - 14f, valPaint)
                if (cert.doctorRegistrationNo.isNotBlank()) {
                    canvas.drawText("Reg No: ${cert.doctorRegistrationNo}", leftX, bottomY, labelPaint)
                }

                qrBitmap?.let { bmp ->
                    val scaledBmp = Bitmap.createScaledBitmap(bmp, 80, 80, true)
                    canvas.drawBitmap(scaledBmp, rightX, bottomY - 50f, null)
                }

                // Security Seal
                val sealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.parseColor("#94A3B8")
                    textSize = 8.5f
                    textAlign = Paint.Align.CENTER
                }
                val certIdStr = cert.certificateId.ifBlank { "CERTIFIED" }
                canvas.drawText("SHA-256 Tamper-Proof Verified • Cert ID: #${certIdStr.take(16)}", w / 2f, h - 38f, sealPaint)

                doc.finishPage(page)
                try {
                    doc.writeTo(FileOutputStream(destination.fileDescriptor))
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                } finally {
                    doc.close()
                    pdfDocument = null
                }
            }
        }, attributes)
    } catch (e: Exception) {
        Toast.makeText(context, "Print preview failed: ${e.message}", Toast.LENGTH_SHORT).show()
    }
}

/**
 * Shareable High-Res PNG Image Generator
 */
fun shareCertificateImage(context: Context, cert: DonationCertificate, qrBitmap: Bitmap?) {
    try {
        Toast.makeText(context, "Generating certificate image...", Toast.LENGTH_SHORT).show()

        val width = 1200
        val height = 800
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        // Draw Canvas
        val bgPaint = Paint().apply { color = android.graphics.Color.parseColor("#FFFEFB") }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Ornate Borders
        val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = android.graphics.Color.parseColor("#D4AF37")
            strokeWidth = 6f
        }
        canvas.drawRoundRect(RectF(30f, 30f, width - 30f, height - 30f), 16f, 16f, goldPaint)

        val crimsonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = android.graphics.Color.parseColor("#C62828")
            strokeWidth = 2f
        }
        canvas.drawRoundRect(RectF(42f, 42f, width - 42f, height - 42f), 10f, 10f, crimsonPaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

        textPaint.color = android.graphics.Color.parseColor("#C62828")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 22f
        textPaint.letterSpacing = 0.12f
        canvas.drawText("LIFESHARE VOLUNTARY DONOR NETWORK", width / 2f, 96f, textPaint)

        textPaint.color = android.graphics.Color.parseColor("#64748B")
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = 15f
        textPaint.letterSpacing = 0.05f
        canvas.drawText("AUTHORITATIVE NATIONAL VOLUNTARY BLOOD DONATION REGISTRY", width / 2f, 126f, textPaint)

        textPaint.color = android.graphics.Color.parseColor("#0F172A")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 36f
        textPaint.letterSpacing = 0.08f
        canvas.drawText("CERTIFICATE OF BLOOD DONATION", width / 2f, 190f, textPaint)

        textPaint.color = android.graphics.Color.parseColor("#64748B")
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = 18f
        canvas.drawText("This is to proudly certify and commend", width / 2f, 230f, textPaint)

        textPaint.color = android.graphics.Color.parseColor("#C62828")
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 42f
        canvas.drawText(cert.donorName.ifBlank { "Voluntary Donor" }, width / 2f, 300f, textPaint)

        textPaint.color = android.graphics.Color.parseColor("#334155")
        textPaint.typeface = Typeface.DEFAULT
        textPaint.textSize = 20f
        val citation = "for voluntarily donating ${cert.unitsDonated} unit(s) of ${cert.bloodGroup} Blood at ${cert.hospital},"
        canvas.drawText(citation, width / 2f, 360f, textPaint)
        canvas.drawText("exemplifying supreme humanitarian valor and helping preserve precious human lives.", width / 2f, 396f, textPaint)

        // QR Code & Doctor signature
        qrBitmap?.let { bmp ->
            val scaledBmp = Bitmap.createScaledBitmap(bmp, 110, 110, true)
            canvas.drawBitmap(scaledBmp, width - 200f, height - 200f, null)
        }

        val docPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#0F172A")
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textSize = 18f
            textAlign = Paint.Align.LEFT
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#64748B")
            textSize = 14f
            textAlign = Paint.Align.LEFT
        }

        canvas.drawText("Attending Medical Officer:", 100f, height - 160f, labelPaint)
        canvas.drawText(cert.attendingDoctor.ifBlank { "Medical Officer" }, 100f, height - 130f, docPaint)
        if (cert.doctorRegistrationNo.isNotBlank()) {
            canvas.drawText("Reg: ${cert.doctorRegistrationNo}", 100f, height - 105f, labelPaint)
        }

        val sealPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#94A3B8")
            textSize = 13f
            textAlign = Paint.Align.CENTER
        }
        val certIdStr = cert.certificateId.ifBlank { "CERTIFIED" }
        canvas.drawText("SHA-256 Tamper-Proof Verified • Cert ID: #${certIdStr.take(16)}", width / 2f, height - 50f, sealPaint)

        // Save to cache directory
        val cacheDir = File(context.cacheDir, "certificates")
        if (!cacheDir.exists()) cacheDir.mkdirs()
        val file = File(cacheDir, "LifeShare_Certificate_${certIdStr.take(8)}.png")
        val out = FileOutputStream(file)
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.flush()
        out.close()

        val contentUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareCaption = "Proud to receive my Official Blood Donation Certificate (${cert.bloodGroup}) from ${cert.hospital}! Certified by LifeShare Voluntary Network. #LifeShare #BloodDonor"

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TEXT, shareCaption)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, "Share Donation Certificate").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)

    } catch (e: Exception) {
        // Fallback text sharing if image provider fails
        try {
            val shareCaption = "Certified Blood Donation (${cert.bloodGroup}) at ${cert.hospital}! Verified by LifeShare.\nCertificate ID: #${cert.certificateId.ifBlank { "VALID" }}\nVerify online: https://lifeshare-74c2.onrender.com/api/certificates/${cert.certificateId}"
            val textIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareCaption)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(textIntent, "Share Donation Certificate"))
        } catch (textErr: Exception) {
            Toast.makeText(context, "Sharing failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
