package com.manavahana.ui.screens

import android.app.DatePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.manavahana.data.model.*
import com.manavahana.ocr.ImageTextExtractor
import com.manavahana.ocr.RecordImageParsers
import com.manavahana.ui.ManaVahanaViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.*

fun copyUriToInternalStorage(context: android.content.Context, uri: android.net.Uri, prefix: String = "file"): String? {
    return try {
        val resolver = context.contentResolver
        val inputStream = resolver.openInputStream(uri) ?: return null
        val type = resolver.getType(uri)
        val ext = when {
            type != null && type.contains("pdf", ignoreCase = true) -> "pdf"
            type != null && type.contains("png", ignoreCase = true) -> "png"
            type != null && type.contains("jpeg", ignoreCase = true) -> "jpg"
            type != null && type.contains("jpg", ignoreCase = true) -> "jpg"
            else -> {
                val lastSeg = uri.lastPathSegment ?: ""
                val dotIdx = lastSeg.lastIndexOf('.')
                if (dotIdx != -1 && dotIdx < lastSeg.length - 1) {
                    lastSeg.substring(dotIdx + 1)
                } else {
                    "jpg"
                }
            }
        }
        val file = java.io.File(context.filesDir, "${prefix}_${System.currentTimeMillis()}.$ext")
        val outputStream = java.io.FileOutputStream(file)
        val buffer = ByteArray(8 * 1024)
        var bytesRead: Int
        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            outputStream.write(buffer, 0, bytesRead)
        }
        outputStream.flush()
        outputStream.close()
        inputStream.close()
        "file://${file.absolutePath}"
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddVehicleScreen(
    viewModel: ManaVahanaViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val langCode = com.manavahana.ui.LocalAppLanguage.current

    var name by remember { mutableStateOf("") }
    var number by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var vehicleImage by remember { mutableStateOf<String?>(null) }

    val vehicleTypes = listOf("Bike", "Car", "Auto", "Truck")
    var selectedType by remember { mutableStateOf("Car") }

    val fuelTypes = listOf("Petrol", "Diesel", "CNG", "Electric", "Hybrid")
    var selectedFuel by remember { mutableStateOf("Petrol") }

    var purchaseDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var insuranceExpiry by remember { mutableStateOf(System.currentTimeMillis() + 365L * 24 * 60 * 60 * 1000) }
    var pollutionExpiry by remember { mutableStateOf(System.currentTimeMillis() + 180L * 24 * 60 * 60 * 1000) }

    val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
    val coroutineScope = rememberCoroutineScope()
    var vehicleScanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }

    fun handleAddVehicleScan(uri: android.net.Uri) {
        coroutineScope.launch {
            vehicleScanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromUri(context, uri)
                val parsed = RecordImageParsers.parseVehicleInfo(ocr.orderedLines)
                val count = parsed.detectedFieldCount()
                if (count == 0) {
                    vehicleScanState = RecordScanUiState.NoTextFound
                } else {
                    parsed.vehicleNumber?.let { number = it }
                    parsed.brand?.let { brand = it }
                    parsed.model?.let { model = it }
                    parsed.vehicleType?.let { if (it in vehicleTypes) selectedType = it }
                    parsed.fuelType?.let { if (it in fuelTypes) selectedFuel = it }
                    parsed.purchaseDateMillis?.let { purchaseDate = it }
                    parsed.insuranceExpiryMillis?.let { insuranceExpiry = it }
                    parsed.pollutionExpiryMillis?.let { pollutionExpiry = it }
                    if (name.isBlank()) {
                        val suggested = listOfNotNull(parsed.brand, parsed.model).joinToString(" ").trim()
                        if (suggested.isNotBlank()) name = suggested
                    }
                    val msg = when (langCode) {
                        "te" -> "$count ఫీల్డ్‌లు పూరించబడ్డాయి — సేవ్ చేసే ముందు సరిచూసుకోండి"
                        "hi" -> "$count फ़ील्ड भरे गए — सेव करने से पहले जांचें"
                        else -> "$count field(s) pre-filled from image — review before saving"
                    }
                    vehicleScanState = RecordScanUiState.Success(summary = msg, scannedUri = uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                vehicleScanState = RecordScanUiState.Error(e.localizedMessage ?: "Failed to scan image.")
            }
        }
    }

    // Photo picker launcher
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                val localPath = copyUriToInternalStorage(context, uri, "vehicle_img")
                if (localPath != null) {
                    vehicleImage = localPath
                } else {
                    vehicleImage = uri.toString()
                }
            }
        }
    )

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .testTag("add_vehicle_screen")
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
        item {
            Text(
                if (langCode == "te") "వాహనాన్ని చేర్చండి" else if (langCode == "hi") "वाहन शामिल करें" else "Add Vehicle",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                "Save your motor vehicle credentials offline with high privacy",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
            )
        }

        // Circular Image Selector
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (vehicleImage != null) {
                        AsyncImage(
                            model = PathUtils.getResolutionUriString(context, vehicleImage),
                            contentDescription = "Vehicle Photo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = "App Icon Placeholder",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Add Photo",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(getLocalizedText("Select vehicle photo", langCode), fontSize = 13.sp)
                }
            }
        }

        // Scan RC Card / PUC / Number Plate (Offline OCR)
        item {
            ScanImageActionCard(
                title = when (langCode) {
                    "te" -> "RC / PUC / నంబర్ ప్లేట్ స్కాన్"
                    "hi" -> "RC / PUC / नंबर प्लेट स्कैन"
                    else -> "Scan RC / PUC / Number Plate"
                },
                subtitle = when (langCode) {
                    "te" -> "నంబర్, బ్రాండ్, మోడల్, PUC & ఇన్సూరెన్స్ గడువు తేదీలను నింపండి"
                    "hi" -> "नंबर, ब्रांड, मॉडल, PUC और बीमा समाप्ति तिथि भरें"
                    else -> "Pre-fill plate, brand, model, fuel, insurance & PUC expiry"
                },
                scanState = vehicleScanState,
                accentColor = MaterialTheme.colorScheme.primary,
                onImageUriReady = { handleAddVehicleScan(it) },
                onClearStatus = { vehicleScanState = RecordScanUiState.Idle },
                extraSuccessActionLabel = when (langCode) {
                    "te" -> "వాహన ఫోటోగా సెట్ చేయండి"
                    "hi" -> "वाहन फ़ोटो के रूप में सेट करें"
                    else -> "Set as Vehicle Photo"
                },
                onExtraSuccessAction = { scannedUri ->
                    val localPath = copyUriToInternalStorage(context, scannedUri, "vehicle_img")
                    vehicleImage = localPath ?: scannedUri.toString()
                    Toast.makeText(context, "Vehicle photo updated", Toast.LENGTH_SHORT).show()
                }
            )
        }

        item {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(getLocalizedText("Vehicle Nickname (e.g., My Bullet, Red Swift)", langCode)) },
                modifier = Modifier.fillMaxWidth().testTag("vehicle_name_input"),
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
            )
        }

        item {
            OutlinedTextField(
                value = number,
                onValueChange = { number = it.uppercase() },
                label = { Text(getLocalizedText("Vehicle registration Number (e.g., AP39UZ1234)", langCode)) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters)
            )
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = brand,
                    onValueChange = { brand = it },
                    label = { Text(getLocalizedText("Brand", langCode)) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
                )

                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text(getLocalizedText("Model Name", langCode)) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
                )
            }
        }

        item {
            Column {
                Text(getLocalizedText("Select Vehicle Type", langCode), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    for (type in vehicleTypes) {
                        val isSel = type == selectedType
                        FilterChip(
                            selected = isSel,
                            onClick = { selectedType = type },
                            label = { Text(getLocalizedText(type, langCode)) },
                            leadingIcon = { Icon(getVehicleIcon(type), contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }

        item {
            Column {
                Text(getLocalizedText("Select Fuel Type", langCode), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    for (fuel in fuelTypes) {
                        val isSel = fuel == selectedFuel
                        FilterChip(
                            selected = isSel,
                            onClick = { selectedFuel = fuel },
                            label = { Text(getLocalizedText(fuel, langCode)) }
                        )
                    }
                }
            }
        }

        // Date select dialog actions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DatePickerField(
                    label = getLocalizedText("Purchase Date", langCode),
                    timestamp = purchaseDate,
                    onDateSelected = { purchaseDate = it },
                    context = context,
                    sdf = sdf
                )
                DatePickerField(
                    label = getLocalizedText("Insurance Expiry", langCode),
                    timestamp = insuranceExpiry,
                    onDateSelected = { insuranceExpiry = it },
                    context = context,
                    sdf = sdf
                )
                DatePickerField(
                    label = getLocalizedText("Pollution Certificate (PUC) Expiry", langCode),
                    timestamp = pollutionExpiry,
                    onDateSelected = { pollutionExpiry = it },
                    context = context,
                    sdf = sdf
                )
            }
        }

        item {
            Spacer(modifier = Modifier.height(16.dp))
            Button(
                onClick = {
                    if (name.isNotBlank() && number.isNotBlank()) {
                        viewModel.addVehicle(
                            Vehicle(
                                vehicleName = name,
                                vehicleNumber = number,
                                brand = brand,
                                model = model,
                                vehicleType = selectedType,
                                fuelType = selectedFuel,
                                purchaseDate = purchaseDate,
                                insuranceExpiry = insuranceExpiry,
                                pollutionExpiry = pollutionExpiry,
                                vehicleImage = vehicleImage
                            )
                        )
                        onNavigateBack()
                    }
                },
                enabled = name.isNotBlank() && number.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("save_vehicle_button")
            ) {
                Text(getLocalizedText("Save Vehicle Record", langCode), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
}

@Composable
fun DatePickerField(
    label: String,
    timestamp: Long,
    onDateSelected: (Long) -> Unit,
    context: android.content.Context,
    sdf: SimpleDateFormat
) {
    val cal = Calendar.getInstance().apply { timeInMillis = if (timestamp > 0) timestamp else System.currentTimeMillis() }
    val formattedDate = if (timestamp > 0) sdf.format(Date(timestamp)) else "Select Date"

    val showPicker = {
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                val selectedCal = Calendar.getInstance().apply {
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, dayOfMonth)
                }
                onDateSelected(selectedCal.timeInMillis)
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showPicker() }
    ) {
        OutlinedTextField(
            value = formattedDate,
            onValueChange = {},
            label = { Text(label) },
            readOnly = true,
            enabled = false,
            colors = OutlinedTextFieldDefaults.colors(
                disabledTextColor = MaterialTheme.colorScheme.onSurface,
                disabledBorderColor = MaterialTheme.colorScheme.outline,
                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
            ),
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                Icon(Icons.Default.CalendarToday, contentDescription = "Select Date")
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehicleDetailsScreen(
    viewModel: ManaVahanaViewModel,
    vehicleId: Int,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val langCode = com.manavahana.ui.LocalAppLanguage.current
    val coroutineScope = rememberCoroutineScope()
    LaunchedEffect(vehicleId) {
        viewModel.selectVehicle(vehicleId)
    }

    val vehicle by viewModel.selectedVehicle.collectAsState()
    val services by viewModel.selectedVehicleServiceLogs.collectAsState()
    val fuels by viewModel.selectedVehicleFuelLogs.collectAsState()
    val expenses by viewModel.selectedVehicleExpenses.collectAsState()
    val documents by viewModel.selectedVehicleDocuments.collectAsState()

    var activeTab by remember { mutableStateOf(0) }

    val tabs = listOf("Profile", "Services", "Fuel Logs", "Expenses", "Vault")

    // Edit Vehicle Dialog states:
    var showEditDialog by remember { mutableStateOf(false) }
    var editName by remember { mutableStateOf("") }
    var editNumber by remember { mutableStateOf("") }
    var editBrand by remember { mutableStateOf("") }
    var editModel by remember { mutableStateOf("") }
    var editType by remember { mutableStateOf("") }
    var editFuel by remember { mutableStateOf("") }
    var editPurchaseDate by remember { mutableStateOf(0L) }
    var editInsuranceExpiry by remember { mutableStateOf(0L) }
    var editPollutionExpiry by remember { mutableStateOf(0L) }
    var editImage by remember { mutableStateOf<String?>(null) }

    // CRUD state variables for sub-items
    var showAddServiceDialog by remember { mutableStateOf(false) }
    var editingServiceLog by remember { mutableStateOf<ServiceLog?>(null) }
    var serviceDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var serviceOdometer by remember { mutableStateOf("") }
    var serviceType by remember { mutableStateOf("General") }
    var serviceCenter by remember { mutableStateOf("") }
    var serviceCost by remember { mutableStateOf("") }
    var serviceNotes by remember { mutableStateOf("") }
    var nextServiceDate by remember { mutableStateOf(0L) }
    var serviceBillPhoto by remember { mutableStateOf<String?>(null) }
    var serviceScanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }

    var showAddFuelDialog by remember { mutableStateOf(false) }
    var editingFuelLog by remember { mutableStateOf<FuelLog?>(null) }

    var showAddExpenseDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var expenseDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var expenseCategory by remember { mutableStateOf("Fuel") }
    var expenseAmount by remember { mutableStateOf("") }
    var expenseNotes by remember { mutableStateOf("") }
    var expenseScanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }
    var editVehicleScanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }

    var showAddDocumentDialog by remember { mutableStateOf(false) }
    var editingDocument by remember { mutableStateOf<Document?>(null) }
    var previewingDocument by remember { mutableStateOf<Document?>(null) }
    var renewingDocument by remember { mutableStateOf<Document?>(null) }
    var docType by remember { mutableStateOf("RC") }
    var docTitle by remember { mutableStateOf("") }
    var docExpiryDate by remember { mutableStateOf(0L) }
    var docDocumentPath by remember { mutableStateOf<String?>(null) }
    var docScanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }

    val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    var showDeleteVehicleConfirm by remember { mutableStateOf(false) }
    var serviceLogToDelete by remember { mutableStateOf<ServiceLog?>(null) }
    var fuelLogToDelete by remember { mutableStateOf<FuelLog?>(null) }
    var expenseToDelete by remember { mutableStateOf<Expense?>(null) }
    var documentToDelete by remember { mutableStateOf<Document?>(null) }

    fun resetServiceFields() {
        editingServiceLog = null
        serviceDate = System.currentTimeMillis()
        serviceOdometer = ""
        serviceType = "General"
        serviceCenter = ""
        serviceCost = ""
        serviceNotes = ""
        nextServiceDate = 0L
        serviceBillPhoto = null
        serviceScanState = RecordScanUiState.Idle
    }

    fun handleDetailServiceScan(uri: android.net.Uri) {
        coroutineScope.launch {
            serviceScanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromUri(context, uri)
                val parsed = RecordImageParsers.parseServiceBill(ocr.orderedLines)
                serviceBillPhoto = copyUriToInternalStorage(context, uri, "service_bill") ?: uri.toString()
                val count = parsed.detectedFieldCount()
                if (count == 0) {
                    serviceScanState = RecordScanUiState.NoTextFound
                } else {
                    parsed.serviceCenter?.let { serviceCenter = it }
                    parsed.cost?.let { serviceCost = FuelEntryCalculations.formatDecimal(it) }
                    parsed.odometerReading?.let { serviceOdometer = FuelEntryCalculations.formatDecimal(it) }
                    parsed.serviceType?.let { serviceType = it }
                    parsed.serviceDateMillis?.let { serviceDate = it }
                    parsed.nextServiceDateMillis?.let { nextServiceDate = it }
                    parsed.notes?.let { serviceNotes = it }
                    val msg = when (langCode) {
                        "te" -> "$count ఫీల్డ్‌లు పూరించబడ్డాయి & బిల్ ఫోటో జతచేయబడింది"
                        "hi" -> "$count फ़ील्ड भरे गए और बिल फ़ोटो जोड़ी गई"
                        else -> "$count field(s) pre-filled & bill photo attached"
                    }
                    serviceScanState = RecordScanUiState.Success(summary = msg, scannedUri = uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                serviceScanState = RecordScanUiState.Error(e.localizedMessage ?: "Failed to scan bill.")
            }
        }
    }

    fun resetExpenseFields() {
        editingExpense = null
        expenseDate = System.currentTimeMillis()
        expenseCategory = "Fuel"
        expenseAmount = ""
        expenseNotes = ""
        expenseScanState = RecordScanUiState.Idle
    }

    fun handleDetailExpenseScan(uri: android.net.Uri) {
        coroutineScope.launch {
            expenseScanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromUri(context, uri)
                val parsed = RecordImageParsers.parseExpenseReceipt(ocr.orderedLines)
                val count = parsed.detectedFieldCount()
                if (count == 0) {
                    expenseScanState = RecordScanUiState.NoTextFound
                } else {
                    parsed.amount?.let { expenseAmount = FuelEntryCalculations.formatDecimal(it) }
                    parsed.category?.let { expenseCategory = it }
                    parsed.expenseDateMillis?.let { expenseDate = it }
                    parsed.notes?.let { expenseNotes = it }
                    val msg = when (langCode) {
                        "te" -> "$count ఫీల్డ్‌లు పూరించబడ్డాయి — సరిచూసుకోండి"
                        "hi" -> "$count फ़ील्ड भरे गए — जांचें"
                        else -> "$count field(s) pre-filled — review before saving"
                    }
                    expenseScanState = RecordScanUiState.Success(summary = msg, scannedUri = uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                expenseScanState = RecordScanUiState.Error(e.localizedMessage ?: "Failed to scan receipt.")
            }
        }
    }

    fun handleEditVehicleScan(uri: android.net.Uri) {
        coroutineScope.launch {
            editVehicleScanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromUri(context, uri)
                val parsed = RecordImageParsers.parseVehicleInfo(ocr.orderedLines)
                val count = parsed.detectedFieldCount()
                if (count == 0) {
                    editVehicleScanState = RecordScanUiState.NoTextFound
                } else {
                    parsed.vehicleNumber?.let { editNumber = it }
                    parsed.brand?.let { editBrand = it }
                    parsed.model?.let { editModel = it }
                    parsed.vehicleType?.let { editType = it }
                    parsed.fuelType?.let { editFuel = it }
                    parsed.purchaseDateMillis?.let { editPurchaseDate = it }
                    parsed.insuranceExpiryMillis?.let { editInsuranceExpiry = it }
                    parsed.pollutionExpiryMillis?.let { editPollutionExpiry = it }
                    val msg = when (langCode) {
                        "te" -> "$count ఫీల్డ్‌లు పూరించబడ్డాయి — సరిచూసుకోండి"
                        "hi" -> "$count फ़ील्ड भरे गए — जांचें"
                        else -> "$count field(s) pre-filled — review before saving"
                    }
                    editVehicleScanState = RecordScanUiState.Success(summary = msg, scannedUri = uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                editVehicleScanState = RecordScanUiState.Error(e.localizedMessage ?: "Failed to scan image.")
            }
        }
    }

    fun resetDocumentFields() {
        editingDocument = null
        docType = "RC"
        docTitle = ""
        docExpiryDate = 0L
        docDocumentPath = null
        docScanState = RecordScanUiState.Idle
    }

    fun handleDetailDocumentScan(uri: android.net.Uri) {
        val localPath = copyUriToInternalStorage(context, uri, "doc")
        docDocumentPath = localPath ?: uri.toString()
        val allowedDocTypes = listOf("RC", "Insurance", "Pollution Certificate", "License", "Service Bills")
        coroutineScope.launch {
            docScanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromDocumentUri(context, uri)
                val parsed = RecordImageParsers.parseDocumentInfo(ocr.orderedLines, hintDocType = docType)
                parsed.docType?.let { detected ->
                    if (detected in allowedDocTypes) docType = detected
                }
                if (docTitle.isBlank()) {
                    docTitle = parsed.title ?: "$docType Document"
                }
                parsed.expiryDateMillis?.let { docExpiryDate = it }
                val count = parsed.detectedFieldCount()
                if (count == 0) {
                    docScanState = RecordScanUiState.NoTextFound
                } else {
                    val msg = if (parsed.expiryDateMillis != null) {
                        when (langCode) {
                            "te" -> "గడువు తేదీ & పత్రం వివరాలు పూరించబడ్డాయి"
                            "hi" -> "समाप्ति तिथि और विवरण भरे गए"
                            else -> "Expiry date & details pre-filled — review before saving"
                        }
                    } else {
                        when (langCode) {
                            "te" -> "$count వివరాలు కనుగొనబడ్డాయి — గడువు తేదీ సరిచూసుకోండి"
                            "hi" -> "$count विवरण मिले — समाप्ति तिथि जांचें"
                            else -> "$count detail(s) detected — review expiry date"
                        }
                    }
                    docScanState = RecordScanUiState.Success(summary = msg, scannedUri = uri)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                docScanState = RecordScanUiState.Error(e.localizedMessage ?: "Failed to scan document.")
            }
        }
    }

    // Picker launcher for Editing:
    val editPhotoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                val localPath = copyUriToInternalStorage(context, uri, "vehicle_img")
                if (localPath != null) {
                    editImage = localPath
                } else {
                    editImage = uri.toString()
                }
            }
        }
    )

    val docLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            handleDetailDocumentScan(uri)
        }
    }

    val docPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: android.net.Uri? ->
        if (uri != null) {
            handleDetailDocumentScan(uri)
        }
    }

    if (vehicle == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        val activeVehicle = vehicle!!

        // Dialogs for additions / edits
        if (showAddServiceDialog) {
            val titleText = if (editingServiceLog != null) "Edit Service Detail" else "Log Service Detail"
            AlertDialog(
                onDismissRequest = {
                    showAddServiceDialog = false
                    resetServiceFields()
                },
                title = { Text(titleText) },
                text = {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            ScanImageActionCard(
                                title = when (langCode) {
                                    "te" -> "సర్వీస్ బిల్ స్కాన్ చేయండి"
                                    "hi" -> "सर्विस बिल स्कैन करें"
                                    else -> "Scan Service Bill / Invoice"
                                },
                                subtitle = when (langCode) {
                                    "te" -> "సెంటర్, ఖర్చు, ఓడోమీటర్ & బిల్ ఫోటో పూరించండి"
                                    "hi" -> "सर्विस सेंटर, खर्च, ओडोमीटर और बिल फ़ोटो भरें"
                                    else -> "Pre-fill center, cost, odometer & attach bill photo"
                                },
                                scanState = serviceScanState,
                                accentColor = MaterialTheme.colorScheme.primary,
                                onImageUriReady = { handleDetailServiceScan(it) },
                                onClearStatus = { serviceScanState = RecordScanUiState.Idle }
                            )
                        }
                        if (!serviceBillPhoto.isNullOrBlank()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(Icons.Default.ReceiptLong, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            Text(
                                                text = when (langCode) {
                                                    "te" -> "సర్వీస్ బిల్ ఫోటో జతచేయబడింది"
                                                    "hi" -> "सर्विस बिल फ़ोटो संलग्न है"
                                                    else -> "Service bill photo attached"
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                        IconButton(onClick = { serviceBillPhoto = null }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove bill photo", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = serviceType,
                                onValueChange = { serviceType = it },
                                label = { Text(getLocalizedText("Service Type (e.g., Oil change, Wash)", langCode)) },
                                modifier = Modifier.fillMaxWidth().testTag("service_type_input")
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = serviceCenter,
                                onValueChange = { serviceCenter = it },
                                label = { Text(getLocalizedText("Service Center Name", langCode)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = serviceOdometer,
                                onValueChange = { serviceOdometer = it },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                label = { Text(getLocalizedText("Odometer Reading (km)", langCode)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = serviceCost,
                                onValueChange = { serviceCost = it },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                label = { Text(getLocalizedText("Total Service Cost (₹)", langCode)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = serviceNotes,
                                onValueChange = { serviceNotes = it },
                                maxLines = 3,
                                label = { Text(getLocalizedText("Additional Notes", langCode)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        item {
                            DatePickerField(
                                label = getLocalizedText("Service Date", langCode),
                                timestamp = serviceDate,
                                onDateSelected = { serviceDate = it },
                                context = context,
                                sdf = sdf
                            )
                        }
                        item {
                            DatePickerField(
                                label = getLocalizedText("Next Recall Date", langCode),
                                timestamp = nextServiceDate,
                                onDateSelected = { nextServiceDate = it },
                                context = context,
                                sdf = sdf
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (serviceType.isNotBlank()) {
                                val newLog = ServiceLog(
                                    id = editingServiceLog?.id ?: 0,
                                    vehicleId = activeVehicle.id,
                                    serviceDate = serviceDate,
                                    odometerReading = serviceOdometer.trim().toDoubleOrNull() ?: 0.0,
                                    serviceType = serviceType,
                                    serviceCenter = serviceCenter,
                                    cost = serviceCost.trim().toDoubleOrNull() ?: 0.0,
                                    notes = serviceNotes,
                                    nextServiceDate = nextServiceDate,
                                    billPhoto = serviceBillPhoto
                                )
                                if (editingServiceLog != null) {
                                    viewModel.updateServiceLog(newLog)
                                } else {
                                    viewModel.addServiceLog(newLog)
                                }
                                showAddServiceDialog = false
                                resetServiceFields()
                            }
                        }
                    ) {
                        Text(getLocalizedText("Save Log", langCode))
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showAddServiceDialog = false
                        resetServiceFields()
                    }) { Text(getLocalizedText("Cancel", langCode)) }
                }
            )
        }

        if (showAddFuelDialog) {
            FuelEntryDialog(
                vehicles = listOf(activeVehicle),
                allFuelLogs = fuels,
                initialVehicleId = activeVehicle.id,
                allowVehicleSelection = false,
                editingFuel = editingFuelLog,
                onDismiss = {
                    showAddFuelDialog = false
                    editingFuelLog = null
                },
                onSave = { newFuelLog ->
                    if (editingFuelLog != null) {
                        viewModel.updateFuelLog(newFuelLog)
                    } else {
                        viewModel.addFuelLog(newFuelLog)
                    }
                    showAddFuelDialog = false
                    editingFuelLog = null
                }
            )
        }

        if (showAddExpenseDialog) {
            val titleText = if (editingExpense != null) "Edit Expense Record" else "Add Expense Record"
            AlertDialog(
                onDismissRequest = {
                    showAddExpenseDialog = false
                    resetExpenseFields()
                },
                title = { Text(titleText) },
                text = {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            ScanImageActionCard(
                                title = when (langCode) {
                                    "te" -> "ఖర్చు రసీదు స్కాన్ చేయండి"
                                    "hi" -> "खर्च रसीद स्कैन करें"
                                    else -> "Scan Expense Receipt"
                                },
                                subtitle = when (langCode) {
                                    "te" -> "మొత్తం, వర్గం & తేదీని ఆఫ్‌లైన్‌లో పూరించండి"
                                    "hi" -> "राशि, श्रेणी और तारीख ऑफ़लाइन भरें"
                                    else -> "Pre-fill amount, category, date & notes offline"
                                },
                                scanState = expenseScanState,
                                accentColor = MaterialTheme.colorScheme.primary,
                                onImageUriReady = { handleDetailExpenseScan(it) },
                                onClearStatus = { expenseScanState = RecordScanUiState.Idle }
                            )
                        }
                        item {
                            var expandedCat by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { expandedCat = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(getLocalizedText("Category:", langCode) + " " + getLocalizedText(expenseCategory, langCode))
                                }
                                DropdownMenu(expanded = expandedCat, onDismissRequest = { expandedCat = false }) {
                                    listOf("Fuel", "Service", "Insurance", "Washing", "Accessories", "Parking", "Toll", "Miscellaneous").forEach { cat ->
                                        DropdownMenuItem(
                                            text = { Text(getLocalizedText(cat, langCode)) },
                                            onClick = {
                                                expenseCategory = cat
                                                expandedCat = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = expenseAmount,
                                onValueChange = { expenseAmount = it },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                label = { Text(getLocalizedText("Amount (₹)", langCode)) },
                                modifier = Modifier.fillMaxWidth().testTag("expense_amount_input")
                            )
                        }
                        item {
                            OutlinedTextField(
                                value = expenseNotes,
                                onValueChange = { expenseNotes = it },
                                label = { Text(getLocalizedText("Notes / Description", langCode)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        item {
                            DatePickerField(
                                label = getLocalizedText("Expense Date", langCode),
                                timestamp = expenseDate,
                                onDateSelected = { expenseDate = it },
                                context = context,
                                sdf = sdf
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (expenseAmount.isNotBlank()) {
                                val newExpense = Expense(
                                    id = editingExpense?.id ?: 0,
                                    vehicleId = activeVehicle.id,
                                    expenseDate = expenseDate,
                                    category = expenseCategory,
                                    amount = expenseAmount.toDoubleOrNull() ?: 0.0,
                                    notes = expenseNotes.ifBlank { "General $expenseCategory expense" }
                                )
                                if (editingExpense != null) {
                                    viewModel.updateExpense(newExpense)
                                } else {
                                    viewModel.addExpense(newExpense)
                                }
                                showAddExpenseDialog = false
                                resetExpenseFields()
                            }
                        }
                    ) {
                        Text(getLocalizedText("Save Expense", langCode))
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showAddExpenseDialog = false
                        resetExpenseFields()
                    }) { Text(getLocalizedText("Cancel", langCode)) }
                }
            )
        }

        if (showAddDocumentDialog) {
            val titleText = if (editingDocument != null) "Edit Document Securely" else "Store Document Securely"
            AlertDialog(
                onDismissRequest = {
                    showAddDocumentDialog = false
                    resetDocumentFields()
                },
                title = { Text(titleText) },
                text = {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        item {
                            ScanImageActionCard(
                                title = when (langCode) {
                                    "te" -> "PUC / ఇన్సూరెన్స్ / RC స్కాన్ చేయండి"
                                    "hi" -> "PUC / बीमा / RC स्कैन करें"
                                    else -> "Scan PUC / Insurance / RC"
                                },
                                subtitle = when (langCode) {
                                    "te" -> "ఫోటో నుండి గడువు తేదీ, రకం & శీర్షికను ఆటోమేటిక్‌గా నింపండి"
                                    "hi" -> "फ़ोटो से समाप्ति तिथि, प्रकार और शीर्षक ऑटो-भरें"
                                    else -> "Auto-fill expiry date & type from photo offline"
                                },
                                scanState = docScanState,
                                accentColor = MaterialTheme.colorScheme.primary,
                                onImageUriReady = { handleDetailDocumentScan(it) },
                                onClearStatus = { docScanState = RecordScanUiState.Idle }
                            )
                        }
                        item {
                            var expandedDoc by remember { mutableStateOf(false) }
                            Box {
                                OutlinedButton(onClick = { expandedDoc = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text(getLocalizedText("Doc Type:", langCode) + " " + getLocalizedText(docType, langCode))
                                }
                                DropdownMenu(expanded = expandedDoc, onDismissRequest = { expandedDoc = false }) {
                                    listOf("RC", "Insurance", "Pollution Certificate", "License", "Service Bills").forEach { type ->
                                        DropdownMenuItem(
                                            text = { Text(getLocalizedText(type, langCode)) },
                                            onClick = {
                                                docType = type
                                                expandedDoc = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        item {
                            OutlinedTextField(
                                value = docTitle,
                                onValueChange = { docTitle = it },
                                label = { Text(getLocalizedText("Document Title (e.g., My RC Copy)", langCode)) },
                                modifier = Modifier.fillMaxWidth().testTag("document_title_input")
                            )
                        }
                        item {
                            val displayExpiry = if (docExpiryDate > 0) sdf.format(Date(docExpiryDate)) else "No Expiry / Lifetime"
                            Box(modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    val c = Calendar.getInstance()
                                    DatePickerDialog(context, { _, y, m, d ->
                                        val sel = Calendar.getInstance().apply { set(y, m, d) }
                                        docExpiryDate = sel.timeInMillis
                                    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                                }
                            ) {
                                OutlinedTextField(
                                    value = displayExpiry,
                                    onValueChange = {},
                                    readOnly = true,
                                    enabled = false,
                                    label = { Text(getLocalizedText("Expiry Date", langCode)) },
                                    modifier = Modifier.fillMaxWidth().testTag("document_expiry_date_input"),
                                    trailingIcon = {
                                        if (docExpiryDate > 0) {
                                            IconButton(onClick = { docExpiryDate = 0L }) {
                                                Icon(Icons.Default.Clear, contentDescription = "Clear Date")
                                            }
                                        } else {
                                            Icon(Icons.Default.CalendarToday, contentDescription = "Select Expiry Date")
                                        }
                                    },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        disabledTextColor = MaterialTheme.colorScheme.onSurface,
                                        disabledBorderColor = MaterialTheme.colorScheme.outline,
                                        disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        disabledPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        disabledPrefixColor = MaterialTheme.colorScheme.onSurface,
                                        disabledSuffixColor = MaterialTheme.colorScheme.onSurface,
                                        disabledTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = if (docDocumentPath != null) getLocalizedText("Attached File:", langCode) + " ${docDocumentPath?.substringAfterLast("/")} 👍" else getLocalizedText("Document Paper / Image (Optional)", langCode),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            docPhotoLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Photo", fontSize = 11.sp)
                                    }

                                    OutlinedButton(
                                        onClick = { docLauncher.launch("*/*") },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(8.dp)
                                    ) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("PDF / File", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (docTitle.isNotBlank()) {
                                val newDoc = Document(
                                    id = editingDocument?.id ?: 0,
                                    vehicleId = activeVehicle.id,
                                    docType = docType,
                                    title = docTitle,
                                    expiryDate = if (docExpiryDate > 0) docExpiryDate else null,
                                    documentPath = docDocumentPath?.takeIf { DocumentFileUtils.isRealDocumentPath(it) },
                                    isEncrypted = true
                                )
                                if (editingDocument != null) {
                                    viewModel.updateDocument(context, newDoc)
                                } else {
                                    viewModel.addDocument(context, newDoc)
                                }
                                showAddDocumentDialog = false
                                resetDocumentFields()
                            }
                        }
                    ) {
                        Text(getLocalizedText("Encrypt and Save", langCode))
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showAddDocumentDialog = false
                        resetDocumentFields()
                    }) { Text(getLocalizedText("Cancel", langCode)) }
                }
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            floatingActionButton = {
                if (activeTab > 0) {
                    FloatingActionButton(
                        onClick = {
                            when (activeTab) {
                                1 -> {
                                    resetServiceFields()
                                    showAddServiceDialog = true
                                }
                                2 -> {
                                    editingFuelLog = null
                                    showAddFuelDialog = true
                                }
                                3 -> {
                                    resetExpenseFields()
                                    showAddExpenseDialog = true
                                }
                                4 -> {
                                    resetDocumentFields()
                                    showAddDocumentDialog = true
                                }
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("add_subitem_fab")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add log")
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 600.dp)
                        .testTag("vehicle_details_screen"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                // Header: Vehicle Name and registration
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onNavigateBack,
                                modifier = Modifier.testTag("back_button_vehicle_details")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(54.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    val fileExists = if (!activeVehicle.vehicleImage.isNullOrBlank() && (activeVehicle.vehicleImage.startsWith("file://") || activeVehicle.vehicleImage.startsWith("/"))) {
                                        val file = PathUtils.getResolutionFile(context, activeVehicle.vehicleImage)
                                        file != null && file.exists()
                                    } else {
                                        true
                                    }
                                    if (!activeVehicle.vehicleImage.isNullOrBlank() && fileExists) {
                                        AsyncImage(
                                            model = PathUtils.getResolutionUriString(context, activeVehicle.vehicleImage),
                                            contentDescription = "Vehicle Profile Photo",
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                    } else {
                                        Icon(
                                            getVehicleIcon(activeVehicle.vehicleType),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.width(16.dp))
                            Column {
                                Text(activeVehicle.vehicleName, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                Text(activeVehicle.vehicleNumber, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            }
                        }

                        Row {
                            IconButton(
                                onClick = {
                                    editName = activeVehicle.vehicleName
                                    editNumber = activeVehicle.vehicleNumber
                                    editBrand = activeVehicle.brand
                                    editModel = activeVehicle.model
                                    editType = activeVehicle.vehicleType
                                    editFuel = activeVehicle.fuelType
                                    editPurchaseDate = activeVehicle.purchaseDate
                                    editInsuranceExpiry = activeVehicle.insuranceExpiry
                                    editPollutionExpiry = activeVehicle.pollutionExpiry
                                    editImage = activeVehicle.vehicleImage
                                    editVehicleScanState = RecordScanUiState.Idle
                                    showEditDialog = true
                                }
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Edit Vehicle details", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(
                                onClick = {
                                    showDeleteVehicleConfirm = true
                                }
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Vehicle", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }

                // Tab selectors
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tabs.forEachIndexed { idx, title ->
                            val isSel = activeTab == idx
                            val colCont = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                            val colText = if (isSel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            Card(
                                onClick = { activeTab = idx },
                                colors = CardDefaults.cardColors(containerColor = colCont),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.padding(2.dp)
                            ) {
                                Text(
                                    text = title,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = colText
                                )
                            }
                        }
                    }
                }

                // Tab Content delegation
                when (activeTab) {
                    0 -> { // Profile / Info tab
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    val fileExists = if (!activeVehicle.vehicleImage.isNullOrBlank() && (activeVehicle.vehicleImage.startsWith("file://") || activeVehicle.vehicleImage.startsWith("/"))) {
                                        val file = PathUtils.getResolutionFile(context, activeVehicle.vehicleImage)
                                        file != null && file.exists()
                                    } else {
                                        true
                                    }
                                    if (!activeVehicle.vehicleImage.isNullOrBlank() && fileExists) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(180.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AsyncImage(
                                                model = PathUtils.getResolutionUriString(context, activeVehicle.vehicleImage),
                                                contentDescription = "Vehicle Portrait",
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                            )
                                        }
                                    }

                                    ProfileRow(label = "Brand / Model", value = "${activeVehicle.brand} ${activeVehicle.model}")
                                    ProfileRow(label = "Vehicle Type", value = activeVehicle.vehicleType)
                                    ProfileRow(label = "Fuel Type", value = activeVehicle.fuelType)
                                    
                                    val format = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                                    ProfileRow(label = "Purchase Date", value = format.format(Date(activeVehicle.purchaseDate)))
                                    ProfileRow(label = "Insurance Renewal Date", value = format.format(Date(activeVehicle.insuranceExpiry)))
                                    ProfileRow(label = "Pollution Certificate Expiry", value = format.format(Date(activeVehicle.pollutionExpiry)))
                                }
                            }
                        }
                    }
                    1 -> { // Custom vehicle services
                        if (services.isEmpty()) {
                            item { EmptyTabMessage("No service history logged.") }
                        } else {
                            items(services) { service ->
                                ServiceLogItem(
                                    log = service,
                                    onEdit = {
                                        editingServiceLog = service
                                        serviceDate = service.serviceDate
                                        serviceOdometer = service.odometerReading.toString()
                                        serviceType = service.serviceType
                                        serviceCenter = service.serviceCenter
                                        serviceCost = service.cost.toString()
                                        serviceNotes = service.notes
                                        nextServiceDate = service.nextServiceDate
                                        serviceBillPhoto = service.billPhoto
                                        serviceScanState = RecordScanUiState.Idle
                                        showAddServiceDialog = true
                                    },
                                    onDelete = { serviceLogToDelete = service }
                                )
                            }
                        }
                    }
                    2 -> { // Custom vehicle fuel logs
                        if (fuels.isEmpty()) {
                            item { EmptyTabMessage("No fuel logs recorded.") }
                        } else {
                            val sortedFuels = fuels.sortedBy { it.odometerReading }
                            items(fuels) { fuel ->
                                val idx = sortedFuels.indexOf(fuel)
                                val mileage = if (idx > 0) {
                                    val prev = sortedFuels[idx - 1]
                                    val dist = fuel.odometerReading - prev.odometerReading
                                    if (fuel.litersFilled > 0) dist / fuel.litersFilled else null
                                } else null
                                FuelLogItem(
                                    log = fuel,
                                    mileage = mileage,
                                    onEdit = {
                                        editingFuelLog = fuel
                                        showAddFuelDialog = true
                                    },
                                    onDelete = { fuelLogToDelete = fuel }
                                )
                            }
                        }
                    }
                    3 -> { // Custom vehicle expenses
                        if (expenses.isEmpty()) {
                            item { EmptyTabMessage("No expenses recorded yet.") }
                        } else {
                            items(expenses) { exp ->
                                ExpenseItem(
                                    expense = exp,
                                    onEdit = {
                                        editingExpense = exp
                                        expenseDate = exp.expenseDate
                                        expenseCategory = exp.category
                                        expenseAmount = exp.amount.toString()
                                        expenseNotes = exp.notes
                                        showAddExpenseDialog = true
                                    },
                                    onDelete = { expenseToDelete = exp }
                                )
                            }
                        }
                    }
                    4 -> { // Document Vault files
                        if (documents.isEmpty()) {
                            item { EmptyTabMessage("No document cards stored.") }
                        } else {
                            items(documents) { doc ->
                                DocumentItem(
                                    doc = doc,
                                    onView = { previewingDocument = doc },
                                    onEdit = {
                                        editingDocument = doc
                                        docType = doc.docType
                                        docTitle = doc.title
                                        docExpiryDate = doc.expiryDate ?: 0L
                                        docDocumentPath = if (DocumentFileUtils.isRealDocumentPath(doc.documentPath)) doc.documentPath else null
                                        docScanState = RecordScanUiState.Idle
                                        showAddDocumentDialog = true
                                    },
                                    onDelete = { documentToDelete = doc },
                                    onRenew = { renewingDocument = doc }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

        if (previewingDocument != null) {
            val doc = previewingDocument!!
            DocumentViewerDialog(
                document = doc,
                vehicleName = activeVehicle.vehicleName,
                onDismiss = { previewingDocument = null },
                onEditAttach = {
                    editingDocument = doc
                    docType = doc.docType
                    docTitle = doc.title
                    docExpiryDate = doc.expiryDate ?: 0L
                    docDocumentPath = if (DocumentFileUtils.isRealDocumentPath(doc.documentPath)) doc.documentPath else null
                    docScanState = RecordScanUiState.Idle
                    showAddDocumentDialog = true
                },
                onRenew = { renewingDocument = doc }
            )
        }

        if (renewingDocument != null) {
            RenewDocumentDialog(
                document = renewingDocument!!,
                vehicleName = activeVehicle.vehicleName,
                onDismiss = { renewingDocument = null },
                onRenewConfirmed = { updatedDoc, renewalExpenseAmount, expenseNotes ->
                    viewModel.updateDocument(context, updatedDoc)
                    if (renewalExpenseAmount != null && renewalExpenseAmount > 0) {
                        val cat = if (updatedDoc.docType.contains("Insurance", ignoreCase = true)) "Insurance"
                        else if (updatedDoc.docType.contains("Pollution", ignoreCase = true)) "Pollution"
                        else "Service"
                        viewModel.addExpense(
                            Expense(
                                vehicleId = updatedDoc.vehicleId,
                                expenseDate = System.currentTimeMillis(),
                                category = cat,
                                amount = renewalExpenseAmount,
                                notes = expenseNotes ?: "Renewed ${updatedDoc.title}"
                            )
                        )
                    }
                    android.widget.Toast.makeText(
                        context,
                        if (langCode == "te") "పత్రం విజయవంతంగా పునరుద్ధరించబడింది!" else "Document renewed successfully with updated paper!",
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                    renewingDocument = null
                }
            )
        }

        // Edit Vehicle Overlay Dialog
        if (showEditDialog) {
            AlertDialog(
                onDismissRequest = { showEditDialog = false },
                title = { Text("Edit Vehicle Specifications") },
                text = {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Image picker inside edit form
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(80.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .clickable {
                                            editPhotoPickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (editImage != null) {
                                        AsyncImage(
                                            model = PathUtils.getResolutionUriString(context, editImage),
                                            contentDescription = "Edit Vehicle",
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.DirectionsCar,
                                            contentDescription = "Logo",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = {
                                        editPhotoPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                ) {
                                    Text("Change Photo", fontSize = 12.sp)
                                }
                            }
                        }

                        item {
                            ScanImageActionCard(
                                title = when (langCode) {
                                    "te" -> "RC / PUC / నంబర్ ప్లేట్ స్కాన్"
                                    "hi" -> "RC / PUC / नंबर प्लेट स्कैन"
                                    else -> "Scan RC / PUC / Number Plate"
                                },
                                subtitle = when (langCode) {
                                    "te" -> "నంబర్, బ్రాండ్, మోడల్, PUC & ఇన్సూరెన్స్ గడువు అప్‌డేట్ చేయండి"
                                    "hi" -> "नंबर, ब्रांड, मॉडल, PUC और बीमा समाप्ति तारीख अपडेट करें"
                                    else -> "Auto-fill registration, brand, model, insurance & PUC dates"
                                },
                                scanState = editVehicleScanState,
                                accentColor = MaterialTheme.colorScheme.primary,
                                onImageUriReady = { handleEditVehicleScan(it) },
                                onClearStatus = { editVehicleScanState = RecordScanUiState.Idle },
                                extraSuccessActionLabel = when (langCode) {
                                    "te" -> "వాహన ఫోటోగా సెట్ చేయండి"
                                    "hi" -> "वाहन फ़ोटो के रूप में सेट करें"
                                    else -> "Set as Vehicle Photo"
                                },
                                onExtraSuccessAction = { scannedUri ->
                                    val localPath = copyUriToInternalStorage(context, scannedUri, "vehicle_img")
                                    editImage = localPath ?: scannedUri.toString()
                                    Toast.makeText(context, "Vehicle photo updated", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }

                        item {
                            OutlinedTextField(
                                value = editName,
                                onValueChange = { editName = it },
                                label = { Text("Vehicle Nickname") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }

                        item {
                            OutlinedTextField(
                                value = editNumber,
                                onValueChange = { editNumber = it.uppercase() },
                                label = { Text("Registration Number") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }

                        item {
                            OutlinedTextField(
                                value = editBrand,
                                onValueChange = { editBrand = it },
                                label = { Text("Brand") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }

                        item {
                            OutlinedTextField(
                                value = editModel,
                                onValueChange = { editModel = it },
                                label = { Text("Model Name") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }

                        item {
                            Column {
                                Text("Vehicle Type", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    listOf("Bike", "Car", "Auto", "Truck").forEach { ty ->
                                        FilterChip(
                                            selected = ty == editType,
                                            onClick = { editType = ty },
                                            label = { Text(ty) }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Column {
                                Text("Fuel Type", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.horizontalScroll(rememberScrollState())
                                ) {
                                    listOf("Petrol", "Diesel", "CNG", "Electric", "Hybrid").forEach { fu ->
                                        FilterChip(
                                            selected = fu == editFuel,
                                            onClick = { editFuel = fu },
                                            label = { Text(fu) }
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            DatePickerField(
                                label = "Purchase Date",
                                timestamp = editPurchaseDate,
                                onDateSelected = { editPurchaseDate = it },
                                context = context,
                                sdf = sdf
                            )
                        }

                        item {
                            DatePickerField(
                                label = "Insurance Expiry",
                                timestamp = editInsuranceExpiry,
                                onDateSelected = { editInsuranceExpiry = it },
                                context = context,
                                sdf = sdf
                            )
                        }

                        item {
                            DatePickerField(
                                label = "PUC Expiry",
                                timestamp = editPollutionExpiry,
                                onDateSelected = { editPollutionExpiry = it },
                                context = context,
                                sdf = sdf
                            )
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            if (editName.isNotBlank() && editNumber.isNotBlank()) {
                                val updatedVeh = activeVehicle.copy(
                                    vehicleName = editName,
                                    vehicleNumber = editNumber,
                                    brand = editBrand,
                                    model = editModel,
                                    vehicleType = editType,
                                    fuelType = editFuel,
                                    purchaseDate = editPurchaseDate,
                                    insuranceExpiry = editInsuranceExpiry,
                                    pollutionExpiry = editPollutionExpiry,
                                    vehicleImage = editImage
                                )
                                viewModel.updateVehicle(updatedVeh)
                                viewModel.selectVehicle(activeVehicle.id) // Refresh details
                                showEditDialog = false
                            }
                        }
                    ) {
                        Text("Save Changes")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showEditDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (showDeleteVehicleConfirm) {
            AlertDialog(
                onDismissRequest = { showDeleteVehicleConfirm = false },
                title = { Text("Confirm Deletion") },
                text = { Text("Are you sure you want to delete this ?") },
                confirmButton = {
                    Button(
                        onClick = {
                            showDeleteVehicleConfirm = false
                            viewModel.deleteVehicle(activeVehicle)
                            onNavigateBack()
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showDeleteVehicleConfirm = false }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (serviceLogToDelete != null) {
            AlertDialog(
                onDismissRequest = { serviceLogToDelete = null },
                title = { Text("Confirm Deletion") },
                text = { Text("Are you sure you want to delete this ?") },
                confirmButton = {
                    Button(
                        onClick = {
                            serviceLogToDelete?.let { viewModel.deleteServiceLog(it) }
                            serviceLogToDelete = null
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { serviceLogToDelete = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (fuelLogToDelete != null) {
            AlertDialog(
                onDismissRequest = { fuelLogToDelete = null },
                title = { Text("Confirm Deletion") },
                text = { Text("Are you sure you want to delete this ?") },
                confirmButton = {
                    Button(
                        onClick = {
                            fuelLogToDelete?.let { viewModel.deleteFuelLog(it) }
                            fuelLogToDelete = null
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { fuelLogToDelete = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (expenseToDelete != null) {
            AlertDialog(
                onDismissRequest = { expenseToDelete = null },
                title = { Text("Confirm Deletion") },
                text = { Text("Are you sure you want to delete this ?") },
                confirmButton = {
                    Button(
                        onClick = {
                            expenseToDelete?.let { viewModel.deleteExpense(it) }
                            expenseToDelete = null
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { expenseToDelete = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (documentToDelete != null) {
            AlertDialog(
                onDismissRequest = { documentToDelete = null },
                title = { Text("Confirm Deletion") },
                text = { Text("Are you sure you want to delete this ?") },
                confirmButton = {
                    Button(
                        onClick = {
                            documentToDelete?.let { viewModel.deleteDocument(context, it) }
                            documentToDelete = null
                        }
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { documentToDelete = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
fun ProfileRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        Text(value, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun EmptyTabMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), modifier = Modifier.size(44.dp))
            Spacer(modifier = Modifier.height(10.dp))
            Text(message, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), fontSize = 14.sp)
        }
    }
}

@Composable
fun ServiceLogItem(log: ServiceLog, onEdit: () -> Unit, onDelete: () -> Unit) {
    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(log.serviceType, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("Center: ${log.serviceCenter}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                Text("Odo: ${log.odometerReading} km | Notes: ${log.notes}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(4.dp))
                Text("Logged: ${sdf.format(Date(log.serviceDate))}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("₹${log.cost}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Log", Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Log", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun FuelLogItem(log: FuelLog, mileage: Double? = null, onEdit: () -> Unit, onDelete: () -> Unit) {
    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    val langCode = com.manavahana.ui.LocalAppLanguage.current
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (langCode == "te") {
                        "ఇంధనం నింపడం | ${log.litersFilled} లీటర్లు"
                    } else if (langCode == "hi") {
                        "ईंधन भरना | ${log.litersFilled} लीटर"
                    } else {
                        "Fuel Fill | ${log.litersFilled} Liters"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = if (langCode == "te") {
                        "కేంద్రం: ${log.fuelStationName}"
                    } else if (langCode == "hi") {
                        "स्टेशन: ${log.fuelStationName}"
                    } else {
                        "Station: ${log.fuelStationName}"
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                )
                Text(
                    text = if (langCode == "te") {
                        "ఓడో: ${log.odometerReading} కి.మీ."
                    } else if (langCode == "hi") {
                        "ओडो: ${log.odometerReading} किमी"
                    } else {
                        "Odo: ${log.odometerReading} km"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                )
                if (mileage != null && mileage > 0) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = if (langCode == "te") {
                            "మైలేజ్: ${String.format("%.2f", mileage)} కి.మీ./లీ."
                        } else if (langCode == "hi") {
                            "माइलेज: ${String.format("%.2f", mileage)} किमी/लीटर"
                        } else {
                            "Mileage: ${String.format("%.2f", mileage)} km/L"
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (langCode == "te") {
                        "నమోదైంది: ${sdf.format(Date(log.fuelDate))}"
                    } else if (langCode == "hi") {
                        "लॉग किया गया: ${sdf.format(Date(log.fuelDate))}"
                    } else {
                        "Logged: ${sdf.format(Date(log.fuelDate))}"
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("₹${log.totalAmount}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Log", Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Log", Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ExpenseItem(expense: Expense, onEdit: () -> Unit, onDelete: () -> Unit) {
    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(expense.category, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                Text(expense.notes, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
                Spacer(modifier = Modifier.height(4.dp))
                Text(sdf.format(Date(expense.expenseDate)), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f))
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("₹${expense.amount}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit Log", Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete Log", Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun DocumentItem(
    doc: Document,
    onView: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRenew: (() -> Unit)? = null
) {
    val langCode = com.manavahana.ui.LocalAppLanguage.current
    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
    val now = System.currentTimeMillis()
    val isExpired = doc.expiryDate != null && doc.expiryDate > 0 && doc.expiryDate < now
    val daysLeft = if (doc.expiryDate != null && doc.expiryDate > 0) ((doc.expiryDate - now) / (24 * 60 * 60 * 1000L)).toInt() else null
    val isExpiringSoon = daysLeft != null && daysLeft in 0..30
    val hasAttachedFile = DocumentFileUtils.isRealDocumentPath(doc.documentPath)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onView() }
            .testTag("vehicle_doc_card_${doc.id}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isExpired) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
            else if (isExpiringSoon) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.surface
        ),
        border = if (isExpired) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
        else if (isExpiringSoon) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
        else null,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when {
                                doc.docType.contains("Insurance", ignoreCase = true) -> Icons.Default.Shield
                                doc.docType.contains("Pollution", ignoreCase = true) -> Icons.Default.Co2
                                else -> Icons.Default.Topic
                            },
                            contentDescription = null,
                            tint = if (isExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(doc.title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Text("Category: ${doc.docType}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                    if (doc.expiryDate != null && doc.expiryDate > 0) {
                        Spacer(modifier = Modifier.height(2.dp))
                        val badgeText = when {
                            isExpired -> if (langCode == "te") "🔴 కాలపరిమితి ముగిసింది (${-daysLeft!!} రోజుల క్రితం)" else "🔴 Expired ${-daysLeft!!} days ago"
                            isExpiringSoon -> if (langCode == "te") "⚠️ ${daysLeft} రోజుల్లో ముగుస్తుంది" else "⚠️ Expires in $daysLeft days"
                            else -> if (langCode == "te") "🟢 గడువు: ${sdf.format(Date(doc.expiryDate))}" else "🟢 Valid till: ${sdf.format(Date(doc.expiryDate))}"
                        }
                        val badgeColor = when {
                            isExpired -> MaterialTheme.colorScheme.error
                            isExpiringSoon -> Color(0xFFB45309)
                            else -> Color(0xFF047857)
                        }
                        Text(badgeText, fontSize = 11.sp, color = badgeColor, fontWeight = FontWeight.Bold)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onView,
                        modifier = Modifier.testTag("btn_vehicle_view_icon_${doc.id}")
                    ) {
                        Icon(
                            Icons.Default.Visibility,
                            contentDescription = "View Doc",
                            modifier = Modifier.size(18.dp),
                            tint = if (hasAttachedFile) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit Doc File", Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete Doc File", Modifier.size(18.dp))
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onView,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("btn_vehicle_view_doc_${doc.id}")
                ) {
                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when (langCode) {
                            "te" -> "పత్రం చూడండి"
                            "hi" -> "दस्तावेज़ देखें"
                            else -> "View Doc"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (onRenew != null) {
                    Button(
                        onClick = onRenew,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("btn_vehicle_renew_doc_${doc.id}")
                    ) {
                        Icon(Icons.Default.Autorenew, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = when (langCode) {
                                "te" -> "పునరుద్ధరణ"
                                "hi" -> "नवीनीकरण"
                                else -> "Renew"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

fun getLocalizedText(text: String, langCode: String): String {
    return com.manavahana.ui.Localizer.getLocalizedText(text, langCode)
}

