package com.manavahana.ui.screens

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.manavahana.data.model.Document
import com.manavahana.ui.LocalAppLanguage
import com.manavahana.ui.Localizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object DocumentFileUtils {
    private const val MOCK_PLACEHOLDER_PATH = "content://media/external_mock_path.pdf"

    fun isRealDocumentPath(pathString: String?): Boolean {
        if (pathString.isNullOrBlank()) return false
        return pathString.trim() != MOCK_PLACEHOLDER_PATH
    }

    fun resolveLocalFile(context: Context, pathString: String?): File? {
        if (!isRealDocumentPath(pathString)) return null
        val raw = pathString!!.trim()
        val cleanPath = if (raw.startsWith("file://")) Uri.parse(raw).path ?: raw.substring(7) else raw
        val direct = File(cleanPath)
        if (direct.exists() && direct.isFile) return direct
        val fileName = cleanPath.substringAfterLast('/')
        if (fileName.isNotBlank()) {
            val inFilesDir = File(context.filesDir, fileName)
            if (inFilesDir.exists() && inFilesDir.isFile) return inFilesDir
        }
        return null
    }

    fun getShareableUri(context: Context, pathString: String?): Uri? {
        if (!isRealDocumentPath(pathString)) return null
        return try {
            val localFile = resolveLocalFile(context, pathString)
            if (localFile != null) {
                FileProvider.getUriForFile(context, "${context.packageName}.provider", localFile)
            } else {
                val uri = Uri.parse(pathString)
                when (uri.scheme) {
                    "content" -> uri
                    "file" -> {
                        val f = File(uri.path ?: "")
                        if (f.exists()) FileProvider.getUriForFile(context, "${context.packageName}.provider", f) else null
                    }
                    else -> null
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    fun detectMimeType(context: Context, pathString: String?): String {
        if (!isRealDocumentPath(pathString)) return "*/*"
        val raw = pathString!!.trim()
        val lower = raw.lowercase(Locale.US)
        when {
            lower.endsWith(".pdf") -> return "application/pdf"
            lower.endsWith(".png") -> return "image/png"
            lower.endsWith(".jpg") || lower.endsWith(".jpeg") -> return "image/jpeg"
            lower.endsWith(".webp") -> return "image/webp"
            lower.endsWith(".gif") -> return "image/gif"
            lower.endsWith(".heic") || lower.endsWith(".heif") -> return "image/heic"
        }

        val uri = Uri.parse(raw)
        if (uri.scheme == "content") {
            try {
                val crType = context.contentResolver.getType(uri)
                if (!crType.isNullOrBlank()) return crType
            } catch (_: Exception) {
            }
        }

        val localFile = resolveLocalFile(context, raw)
        if (localFile != null) {
            try {
                localFile.inputStream().use { stream ->
                    val header = ByteArray(12)
                    val read = stream.read(header)
                    if (read >= 4) {
                        // %PDF
                        if (header[0] == 0x25.toByte() && header[1] == 0x50.toByte() &&
                            header[2] == 0x44.toByte() && header[3] == 0x46.toByte()
                        ) {
                            return "application/pdf"
                        }
                        // PNG
                        if (header[0] == 0x89.toByte() && header[1] == 0x50.toByte() &&
                            header[2] == 0x4E.toByte() && header[3] == 0x47.toByte()
                        ) {
                            return "image/png"
                        }
                        // JPEG
                        if (header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte()) {
                            return "image/jpeg"
                        }
                        // WEBP
                        if (read >= 12 &&
                            header[0] == 'R'.code.toByte() && header[1] == 'I'.code.toByte() &&
                            header[2] == 'F'.code.toByte() && header[3] == 'F'.code.toByte() &&
                            header[8] == 'W'.code.toByte() && header[9] == 'E'.code.toByte()
                        ) {
                            return "image/webp"
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return "*/*"
    }

    suspend fun renderPdfPage(
        context: Context,
        pathString: String,
        pageIndex: Int
    ): Pair<Bitmap, Int>? = withContext(Dispatchers.IO) {
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            val localFile = resolveLocalFile(context, pathString)
            pfd = if (localFile != null) {
                ParcelFileDescriptor.open(localFile, ParcelFileDescriptor.MODE_READ_ONLY)
            } else {
                val uri = Uri.parse(pathString)
                if (uri.scheme == "content") {
                    context.contentResolver.openFileDescriptor(uri, "r")
                } else {
                    null
                }
            }
            if (pfd == null) return@withContext null

            renderer = PdfRenderer(pfd)
            val totalPages = renderer.pageCount
            if (totalPages <= 0) return@withContext null

            val clampedIndex = pageIndex.coerceIn(0, totalPages - 1)
            renderer.openPage(clampedIndex).use { page ->
                val maxWidth = 1200
                val scale = (maxWidth.toFloat() / page.width.coerceAtLeast(1)).coerceIn(1f, 3f)
                val targetW = (page.width * scale).toInt().coerceAtLeast(1)
                val targetH = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(AndroidColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap to totalPages
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        } finally {
            try {
                renderer?.close()
            } catch (_: Exception) {
            }
            try {
                pfd?.close()
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
fun DocumentViewerDialog(
    document: Document,
    vehicleName: String? = null,
    onDismiss: () -> Unit,
    onEditAttach: (() -> Unit)? = null,
    onRenew: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val langCode = LocalAppLanguage.current
    val sdf = remember { SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH) }
    val hasRealFile = remember(document.documentPath) {
        DocumentFileUtils.isRealDocumentPath(document.documentPath)
    }
    val mimeType = remember(document.documentPath) {
        DocumentFileUtils.detectMimeType(context, document.documentPath)
    }
    val resolvedFile = remember(document.documentPath) {
        DocumentFileUtils.resolveLocalFile(context, document.documentPath)
    }
    val isPdf = mimeType == "application/pdf"
    val isImage = mimeType.startsWith("image/")

    var pdfPageIndex by remember(document.id, document.documentPath) { mutableIntStateOf(0) }
    var pdfTotalPages by remember(document.id, document.documentPath) { mutableIntStateOf(0) }
    var pdfBitmap by remember(document.id, document.documentPath) { mutableStateOf<Bitmap?>(null) }
    var isLoadingPdf by remember(document.id, document.documentPath) { mutableStateOf(false) }

    LaunchedEffect(document.documentPath, pdfPageIndex, isPdf) {
        if (hasRealFile && isPdf && !document.documentPath.isNullOrBlank()) {
            isLoadingPdf = true
            val rendered = DocumentFileUtils.renderPdfPage(context, document.documentPath, pdfPageIndex)
            if (rendered != null) {
                pdfBitmap = rendered.first
                pdfTotalPages = rendered.second
            } else {
                pdfBitmap = null
                pdfTotalPages = 0
            }
            isLoadingPdf = false
        } else {
            pdfBitmap = null
            pdfTotalPages = 0
            isLoadingPdf = false
        }
    }

    val currentTime = System.currentTimeMillis()
    val expiry = document.expiryDate
    val hasExpiry = expiry != null && expiry > 0L
    val daysLeft = if (hasExpiry) ((expiry!! - currentTime) / (24 * 60 * 60 * 1000L)).toInt() else null

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("dialog_view_document"),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when {
                            document.docType.contains("Insurance", ignoreCase = true) -> Icons.Default.Shield
                            document.docType.contains("Pollution", ignoreCase = true) -> Icons.Default.Co2
                            isPdf -> Icons.Default.PictureAsPdf
                            else -> Icons.Default.Description
                        },
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = document.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    val meta = buildString {
                        if (!vehicleName.isNullOrBlank()) append("$vehicleName • ")
                        append(Localizer.getLocalizedText(document.docType, langCode))
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("btn_doc_viewer_close")
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close document viewer")
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Expiry Badge
                if (hasExpiry && daysLeft != null) {
                    val (statusText, badgeColor, badgeBg) = when {
                        daysLeft < 0 -> Triple(
                            when (langCode) {
                                "te" -> "గడువు ముగిసింది (${-daysLeft} రోజుల క్రితం • ${sdf.format(Date(expiry!!))})"
                                "hi" -> "समय सीमा समाप्त (${-daysLeft} दिन पहले • ${sdf.format(Date(expiry!!))})"
                                else -> "Expired ${-daysLeft} days ago (${sdf.format(Date(expiry!!))})"
                            },
                            MaterialTheme.colorScheme.error,
                            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                        )
                        daysLeft <= 30 -> Triple(
                            when (langCode) {
                                "te" -> "$daysLeft రోజుల్లో ముగుస్తుంది (${sdf.format(Date(expiry!!))})"
                                "hi" -> "$daysLeft दिनों में समाप्त होगा (${sdf.format(Date(expiry!!))})"
                                else -> "Expires in $daysLeft days (${sdf.format(Date(expiry!!))})"
                            },
                            Color(0xFFB45309),
                            Color(0xFFFEF3C7)
                        )
                        else -> Triple(
                            when (langCode) {
                                "te" -> "చెల్లుబాటు తేదీ: ${sdf.format(Date(expiry!!))}"
                                "hi" -> "वैधता तिथि: ${sdf.format(Date(expiry!!))}"
                                else -> "Valid till ${sdf.format(Date(expiry!!))}"
                            },
                            Color(0xFF047857),
                            Color(0xFFECFDF5)
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = badgeBg
                    ) {
                        Text(
                            text = statusText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Document Preview Surface
                when {
                    hasRealFile && isImage -> {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp, max = 340.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            AsyncImage(
                                model = resolvedFile ?: Uri.parse(document.documentPath),
                                contentDescription = document.title,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 330.dp)
                                    .padding(6.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }

                    hasRealFile && isPdf -> {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 220.dp, max = 360.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                when {
                                    isLoadingPdf -> {
                                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                                    }
                                    pdfBitmap != null -> {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Image(
                                                bitmap = pdfBitmap!!.asImageBitmap(),
                                                contentDescription = "${document.title} page ${pdfPageIndex + 1}",
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(max = 290.dp)
                                                    .clip(RoundedCornerShape(8.dp)),
                                                contentScale = ContentScale.Fit
                                            )
                                            if (pdfTotalPages > 1) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                ) {
                                                    IconButton(
                                                        onClick = { if (pdfPageIndex > 0) pdfPageIndex-- },
                                                        enabled = pdfPageIndex > 0
                                                    ) {
                                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Page")
                                                    }
                                                    Text(
                                                        text = "${pdfPageIndex + 1} / $pdfTotalPages",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                    IconButton(
                                                        onClick = { if (pdfPageIndex < pdfTotalPages - 1) pdfPageIndex++ },
                                                        enabled = pdfPageIndex < pdfTotalPages - 1
                                                    ) {
                                                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Page")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    else -> {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            modifier = Modifier.padding(16.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PictureAsPdf,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(48.dp)
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            Text(
                                                text = when (langCode) {
                                                    "te" -> "PDF ఫైల్ సిద్ధంగా ఉంది. ఓపెన్ బటన్ నొక్కండి."
                                                    "hi" -> "PDF फ़ाइल तैयार है। ओपन बटन दबाएं।"
                                                    else -> "PDF document attached. Tap Open below to view in your PDF reader."
                                                },
                                                fontSize = 12.sp,
                                                textAlign = TextAlign.Center,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    hasRealFile -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = resolvedFile?.name ?: (document.documentPath?.substringAfterLast('/') ?: document.title),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = when (langCode) {
                                        "te" -> "ఫైల్‌ను చూడటానికి క్రింద 'Open' నొక్కండి."
                                        "hi" -> "फ़ाइल देखने के लिए नीचे 'Open' दबाएं।"
                                        else -> "Tap Open below to view this file."
                                    },
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }

                    else -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.InsertDriveFile,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(44.dp)
                                )
                                Text(
                                    text = when (langCode) {
                                        "te" -> "ఈ రికార్డుకు ఇంకా ఫోటో లేదా PDF జోడించబడలేదు."
                                        "hi" -> "इस दस्तावेज़ के साथ अभी तक कोई फ़ोटो या PDF संलग्न नहीं है।"
                                        else -> "No paper photo or PDF file attached to this record yet."
                                    },
                                    fontSize = 12.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                if (onEditAttach != null) {
                                    FilledTonalButton(
                                        onClick = {
                                            onDismiss()
                                            onEditAttach()
                                        }
                                    ) {
                                        Icon(Icons.Default.AttachFile, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = when (langCode) {
                                                "te" -> "ఫోటో / PDF జోడించండి"
                                                "hi" -> "फ़ोटो / PDF संलग्न करें"
                                                else -> "Attach Photo / PDF"
                                            },
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Text(
                    text = when (langCode) {
                        "te" -> "ఈ డాక్యుమెంట్ మీ పరికరంలోని ప్రైవేట్ వాల్ట్‌లో సురక్షితంగా భద్రపరచబడింది."
                        "hi" -> "यह दस्तावेज़ आपके डिवाइस की निजी तिजोरी में सुरक्षित रूप से संग्रहीत है।"
                        else -> "Stored privately in your on-device ManaVahana Vault."
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onRenew != null) {
                    Button(
                        onClick = {
                            onDismiss()
                            onRenew()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("btn_doc_viewer_renew")
                    ) {
                        Icon(Icons.Default.Autorenew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when (langCode) {
                                "te" -> "పత్రం పునరుద్ధరణ / మార్పు"
                                "hi" -> "दस्तावेज़ नवीनीकरण / बदलें"
                                else -> "Renew / Replace Paper"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (hasRealFile) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                try {
                                    val shareableUri = DocumentFileUtils.getShareableUri(context, document.documentPath)
                                    if (shareableUri != null) {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(shareableUri, mimeType)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(
                                                intent,
                                                when (langCode) {
                                                    "te" -> "డాక్యుమెంట్ ఓపెన్ చేయండి"
                                                    "hi" -> "दस्तावेज़ खोलें"
                                                    else -> "Open Document"
                                                }
                                            )
                                        )
                                    } else {
                                        Toast.makeText(context, "Unable to locate attached file.", Toast.LENGTH_SHORT).show()
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, "No app available to open this file format.", Toast.LENGTH_LONG).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_doc_viewer_open")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when (langCode) {
                                    "te" -> "ఓపెన్"
                                    "hi" -> "खोलें"
                                    else -> "Open"
                                },
                                fontSize = 12.5.sp
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                try {
                                    val shareableUri = DocumentFileUtils.getShareableUri(context, document.documentPath)
                                    if (shareableUri != null) {
                                        val intent = Intent(Intent.ACTION_SEND).apply {
                                            type = mimeType
                                            putExtra(Intent.EXTRA_STREAM, shareableUri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(
                                                intent,
                                                when (langCode) {
                                                    "te" -> "డాక్యుమెంట్ షేర్ చేయండి"
                                                    "hi" -> "दस्तावेज़ साझा करें"
                                                    else -> "Share Document"
                                                }
                                            )
                                        )
                                    } else {
                                        Toast.makeText(context, "Unable to locate attached file.", Toast.LENGTH_SHORT).show()
                                    }
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Failed to share document.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("btn_doc_viewer_share")
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when (langCode) {
                                    "te" -> "షేర్"
                                    "hi" -> "साझा करें"
                                    else -> "Share"
                                },
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            }
        }
    )
}
