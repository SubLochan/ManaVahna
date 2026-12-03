package com.manavahana.ui.screens

import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.manavahana.data.model.*
import com.manavahana.ocr.ImageTextExtractor
import com.manavahana.ocr.RecordImageParsers
import com.manavahana.ui.ManaVahanaViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceLogsScreen(
    viewModel: ManaVahanaViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val langCode = com.manavahana.ui.LocalAppLanguage.current
    val vehicles by viewModel.vehicles.collectAsState()
    val allServiceLogs by viewModel.allServiceLogs.collectAsState()
    val selectedVehicle by viewModel.selectedVehicle.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var editingLog by remember { mutableStateOf<ServiceLog?>(null) }
    var itemToDelete by remember { mutableStateOf<ServiceLog?>(null) }

    // Form states
    var vehicleId by remember { mutableStateOf(0) }
    var serviceDate by remember { mutableStateOf(System.currentTimeMillis()) }
    var odometerReading by remember { mutableStateOf("") }
    var serviceType by remember { mutableStateOf("General") }
    var serviceCenter by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var nextServiceDate by remember { mutableStateOf(0L) }
    var billPhoto by remember { mutableStateOf<String?>(null) }

    val coroutineScope = rememberCoroutineScope()
    var serviceScanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }

    val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    fun resetFields() {
        editingLog = null
        vehicleId = selectedVehicle?.id ?: vehicles.firstOrNull()?.id ?: 0
        serviceDate = System.currentTimeMillis()
        odometerReading = ""
        serviceType = "General"
        serviceCenter = ""
        cost = ""
        notes = ""
        nextServiceDate = 0L
        billPhoto = null
        serviceScanState = RecordScanUiState.Idle
    }

    fun handleServiceBillScan(uri: Uri) {
        coroutineScope.launch {
            serviceScanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromUri(context, uri)
                val parsed = RecordImageParsers.parseServiceBill(ocr.orderedLines)
                val savedBillPath = copyUriToInternalStorage(context, uri, "service_bill") ?: uri.toString()
                billPhoto = savedBillPath
                val count = parsed.detectedFieldCount()
                if (count == 0) {
                    serviceScanState = RecordScanUiState.NoTextFound
                } else {
                    parsed.serviceCenter?.let { serviceCenter = it }
                    parsed.cost?.let { cost = FuelEntryCalculations.formatDecimal(it) }
                    parsed.odometerReading?.let { odometerReading = FuelEntryCalculations.formatDecimal(it) }
                    parsed.serviceType?.let { serviceType = it }
                    parsed.serviceDateMillis?.let { serviceDate = it }
                    parsed.nextServiceDateMillis?.let { nextServiceDate = it }
                    parsed.notes?.let { notes = it }
                    val msg = when (langCode) {
                        "te" -> "$count ఫీల్డ్‌లు పూరించబడ్డాయి & బిల్ ఫోటో జతచేయబడింది"
                        "hi" -> "$count फ़ील्ड भरे गए और बिल फ़ोटो जोड़ी गई"
                        else -> "$count field(s) pre-filled & bill photo attached — review before saving"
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

    // Auto-populate active vehicle
    LaunchedEffect(selectedVehicle, showAddDialog) {
        if (showAddDialog && editingLog == null) {
            vehicleId = selectedVehicle?.id ?: vehicles.firstOrNull()?.id ?: 0
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("service_logs_screen"),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (vehicles.isEmpty()) {
                        android.widget.Toast.makeText(context, "Please add a vehicle from the Dashboard first!", android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        resetFields()
                        showAddDialog = true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_service_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add Service Log")
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = if (langCode == "te") "సర్వీస్ రికార్డులు" else if (langCode == "hi") "सेवा इतिहास" else "Service History",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                if (vehicles.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (langCode == "te") "వాహన వివరాలు లేవు" else if (langCode == "hi") "कोई वाहन नहीं है" else "No Vehicle Added",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Please add a vehicle first on the Dashboard before tracking logs.",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else if (allServiceLogs.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No services logged. Tap + to record details.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(allServiceLogs) { log ->
                            val vehicleName = vehicles.find { it.id == log.vehicleId }?.vehicleName ?: "Vehicle"
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("$vehicleName - ${log.serviceType}", fontWeight = FontWeight.Bold)
                                        Text("Center: ${log.serviceCenter}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                        Text("Odo: ${log.odometerReading} km | Notes: ${log.notes}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Date: ${sdf.format(Date(log.serviceDate))}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("₹${log.cost}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    editingLog = log
                                                    vehicleId = log.vehicleId
                                                    serviceDate = log.serviceDate
                                                    odometerReading = log.odometerReading.toString()
                                                    serviceType = log.serviceType
                                                    serviceCenter = log.serviceCenter
                                                    cost = log.cost.toString()
                                                    notes = log.notes
                                                    nextServiceDate = log.nextServiceDate
                                                    billPhoto = log.billPhoto
                                                    serviceScanState = RecordScanUiState.Idle
                                                    showAddDialog = true
                                                }
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit Log", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { itemToDelete = log }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete Log", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                resetFields()
            },
            title = { Text(if (editingLog != null) "Edit Service Detail" else "Log Service Detail") },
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
                                "te" -> "సెంటర్, మొత్తం ఖర్చు, ఓడోమీటర్ & బిల్ ఫోటోను పూరించండి"
                                "hi" -> "सर्विस सेंटर, कुल खर्च, ओडोमीटर और बिल फ़ोटो भरें"
                                else -> "Pre-fill center, cost, odometer, date & attach bill photo"
                            },
                            scanState = serviceScanState,
                            accentColor = MaterialTheme.colorScheme.primary,
                            onImageUriReady = { handleServiceBillScan(it) },
                            onClearStatus = { serviceScanState = RecordScanUiState.Idle }
                        )
                    }

                    if (!billPhoto.isNullOrBlank()) {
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
                                    IconButton(onClick = { billPhoto = null }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Default.Close, contentDescription = "Remove bill photo", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }

                    item {
                        var expandedVeh by remember { mutableStateOf(false) }
                        Box {
                            val activeVehName = vehicles.find { it.id == vehicleId }?.vehicleName ?: "Select Vehicle"
                            OutlinedButton(onClick = { expandedVeh = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Vehicle: $activeVehName")
                            }
                            DropdownMenu(expanded = expandedVeh, onDismissRequest = { expandedVeh = false }) {
                                vehicles.forEach { veh ->
                                    DropdownMenuItem(
                                        text = { Text(veh.vehicleName) },
                                        onClick = {
                                            vehicleId = veh.id
                                            expandedVeh = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = serviceType,
                            onValueChange = { serviceType = it },
                            label = { Text("Service Type (e.g., Oil, Engine, Wash)") },
                            modifier = Modifier.fillMaxWidth().testTag("service_type_input")
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = serviceCenter,
                            onValueChange = { serviceCenter = it },
                            label = { Text("Service Center Name") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = odometerReading,
                            onValueChange = { odometerReading = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text("Odometer Reading (km)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = cost,
                            onValueChange = { cost = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = { Text("Total Service Cost (₹)") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            maxLines = 3,
                            label = { Text("Additional Notes") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        DatePickerField(
                            label = "Service Date",
                            timestamp = serviceDate,
                            onDateSelected = { serviceDate = it },
                            context = context,
                            sdf = sdf
                        )
                    }

                    item {
                        DatePickerField(
                            label = "Next Recall Date",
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
                        if (vehicleId > 0 && serviceType.isNotBlank()) {
                            val newLog = ServiceLog(
                                id = editingLog?.id ?: 0,
                                vehicleId = vehicleId,
                                serviceDate = serviceDate,
                                odometerReading = odometerReading.trim().toDoubleOrNull() ?: 0.0,
                                serviceType = serviceType,
                                serviceCenter = serviceCenter,
                                cost = cost.trim().toDoubleOrNull() ?: 0.0,
                                notes = notes,
                                nextServiceDate = nextServiceDate,
                                billPhoto = billPhoto
                            )
                            if (editingLog != null) {
                                viewModel.updateServiceLog(newLog)
                            } else {
                                viewModel.addServiceLog(newLog)
                            }
                            showAddDialog = false
                            resetFields()
                        }
                    }
                ) {
                    Text("Save Log")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddDialog = false
                    resetFields()
                }) { Text("Cancel") }
            }
        )
    }

    if (itemToDelete != null) {
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Confirm Deletion") },
            text = { Text("Are you sure you want to delete this ?") },
            confirmButton = {
                Button(
                    onClick = {
                        itemToDelete?.let { viewModel.deleteServiceLog(it) }
                        itemToDelete = null
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelLogsScreen(
    viewModel: ManaVahanaViewModel,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val langCode = com.manavahana.ui.LocalAppLanguage.current
    val vehicles by viewModel.vehicles.collectAsState()
    val fuelLogs by viewModel.allFuelLogs.collectAsState()
    val selectedVehicle by viewModel.selectedVehicle.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var editingFuel by remember { mutableStateOf<FuelLog?>(null) }
    var itemToDelete by remember { mutableStateOf<FuelLog?>(null) }

    val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("fuel_logs_screen"),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (vehicles.isEmpty()) {
                        android.widget.Toast.makeText(context, "Please add a vehicle from the Dashboard first!", android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        editingFuel = null
                        showAddDialog = true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_fuel_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Log Fuel")
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = if (langCode == "te") "ఇంధన లాగ్‌లు" else if (langCode == "hi") "ईंधन लॉग" else "Fuel Logs",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                if (vehicles.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (langCode == "te") "వాహన వివరాలు లేవు" else if (langCode == "hi") "कोई वाहन नहीं है" else "No Vehicle Added",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Please add a vehicle first on the Dashboard before tracking logs.",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else if (fuelLogs.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No fuel fills logged. Tap + to add logs.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                } else {
                    val sortedVehiclesLogs = remember(fuelLogs) {
                        fuelLogs.groupBy { it.vehicleId }.mapValues { (_, list) ->
                            list.sortedBy { it.odometerReading }
                        }
                    }
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(fuelLogs) { log ->
                            val vehicle = vehicles.find { it.id == log.vehicleId }
                            val vehicleName = vehicle?.vehicleName ?: "Vehicle"
                            val vehicleType = vehicle?.vehicleType ?: "Car"
                            val vehicleLogs = sortedVehiclesLogs[log.vehicleId] ?: emptyList()
                            val idx = vehicleLogs.indexOf(log)
                            val mileage = if (idx > 0) {
                                val prev = vehicleLogs[idx - 1]
                                val dist = log.odometerReading - prev.odometerReading
                                if (log.litersFilled > 0) dist / log.litersFilled else null
                            } else null

                            Card(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = getVehicleIcon(vehicleType),
                                                contentDescription = vehicleType,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = if (langCode == "te") {
                                                    "$vehicleName - ${log.litersFilled} లీటర్లు నింపారు"
                                                } else if (langCode == "hi") {
                                                    "$vehicleName - ${log.litersFilled} लीटर भरा"
                                                } else {
                                                    "$vehicleName - Filled ${log.litersFilled}L"
                                                },
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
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
                                                "తేదీ: ${sdf.format(Date(log.fuelDate))}"
                                            } else if (langCode == "hi") {
                                                "तारीख: ${sdf.format(Date(log.fuelDate))}"
                                            } else {
                                                "Date: ${sdf.format(Date(log.fuelDate))}"
                                            },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("₹${log.totalAmount}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    editingFuel = log
                                                    showAddDialog = true
                                                }
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit Fuel", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { itemToDelete = log }) {
                                                Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        FuelEntryDialog(
            vehicles = vehicles,
            allFuelLogs = fuelLogs,
            initialVehicleId = selectedVehicle?.id ?: vehicles.firstOrNull()?.id ?: 0,
            allowVehicleSelection = true,
            editingFuel = editingFuel,
            onDismiss = {
                showAddDialog = false
                editingFuel = null
            },
            onSave = { newFuelLog ->
                if (editingFuel != null) {
                    viewModel.updateFuelLog(newFuelLog)
                } else {
                    viewModel.addFuelLog(newFuelLog)
                }
                showAddDialog = false
                editingFuel = null
            }
        )
    }

    if (itemToDelete != null) {
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Confirm Deletion") },
            text = { Text("Are you sure you want to delete this ?") },
            confirmButton = {
                Button(
                    onClick = {
                        itemToDelete?.let { viewModel.deleteFuelLog(it) }
                        itemToDelete = null
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    viewModel: ManaVahanaViewModel
) {
    val context = LocalContext.current
    val langCode = com.manavahana.ui.LocalAppLanguage.current
    val vehicles by viewModel.vehicles.collectAsState()
    val allExpenses by viewModel.allExpenses.collectAsState()
    val selectedVehicle by viewModel.selectedVehicle.collectAsState()

    var showAddDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<Expense?>(null) }
    var itemToDelete by remember { mutableStateOf<Expense?>(null) }

    // Form items
    var vehicleId by remember { mutableStateOf(0) }
    var category by remember { mutableStateOf("Fuel") }
    val categories = listOf("Fuel", "Service", "Insurance", "Washing", "Accessories", "Parking", "Toll", "Miscellaneous")
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var expenseDate by remember { mutableStateOf(System.currentTimeMillis()) }

    val coroutineScope = rememberCoroutineScope()
    var expenseScanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }

    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())

    fun resetFields() {
        editingExpense = null
        vehicleId = selectedVehicle?.id ?: vehicles.firstOrNull()?.id ?: 0
        category = "Fuel"
        amount = ""
        notes = ""
        expenseDate = System.currentTimeMillis()
        expenseScanState = RecordScanUiState.Idle
    }

    fun handleExpenseReceiptScan(uri: Uri) {
        coroutineScope.launch {
            expenseScanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromUri(context, uri)
                val parsed = RecordImageParsers.parseExpenseReceipt(ocr.orderedLines)
                val count = parsed.detectedFieldCount()
                if (count == 0) {
                    expenseScanState = RecordScanUiState.NoTextFound
                } else {
                    parsed.amount?.let { amount = FuelEntryCalculations.formatDecimal(it) }
                    parsed.category?.let { if (it in categories) category = it }
                    parsed.expenseDateMillis?.let { expenseDate = it }
                    parsed.notes?.let { notes = it }
                    val msg = when (langCode) {
                        "te" -> "$count ఫీల్డ్‌లు పూరించబడ్డాయి — సేవ్ చేసే ముందు సరిచూసుకోండి"
                        "hi" -> "$count फ़ील्ड भरे गए — सेव करने से पहले जांचें"
                        else -> "$count field(s) pre-filled from receipt — review before saving"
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

    LaunchedEffect(selectedVehicle, showAddDialog) {
        if (showAddDialog && editingExpense == null) {
            vehicleId = selectedVehicle?.id ?: vehicles.firstOrNull()?.id ?: 0
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("expense_screen"),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (vehicles.isEmpty()) {
                        android.widget.Toast.makeText(context, "Please add a vehicle from the Dashboard first!", android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        resetFields()
                        showAddDialog = true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_expense_fab")
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add General Expense")
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = if (langCode == "te") "ఖర్చుల నివేదిక" else if (langCode == "hi") "व्यय रिपोर्ट" else "Expenses Report",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                if (vehicles.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (langCode == "te") "వాహన వివరాలు లేవు" else if (langCode == "hi") "कोई वाहन नहीं है" else "No Vehicle Added",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Please add a vehicle first on the Dashboard before tracking logs.",
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else if (allExpenses.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No expenses logged. Tap + to add logs.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(allExpenses) { exp ->
                            val vehicleName = vehicles.find { it.id == exp.vehicleId }?.vehicleName ?: "Vehicle"
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(modifier = Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("$vehicleName - ${exp.category}", fontWeight = FontWeight.Bold)
                                        Text(exp.notes, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Logged: ${sdf.format(Date(exp.expenseDate))}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("₹${exp.amount}", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        IconButton(
                                            onClick = {
                                                editingExpense = exp
                                                vehicleId = exp.vehicleId
                                                category = exp.category
                                                amount = exp.amount.toString()
                                                notes = exp.notes
                                                expenseDate = exp.expenseDate
                                                showAddDialog = true
                                            }
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Edit Expense", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { itemToDelete = exp }) {
                                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                resetFields()
            },
            title = { Text(if (editingExpense != null) "Edit Expense Record" else "Add Expense Record") },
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
                                "te" -> "టోల్, పార్కింగ్, వాషింగ్ లేదా షాప్ బిల్ నుండి మొత్తం & తేదీ నింపండి"
                                "hi" -> "टोल, पार्किंग, वॉश या दुकान बिल से राशि और तारीख भरें"
                                else -> "Pre-fill amount, category, date & notes offline"
                            },
                            scanState = expenseScanState,
                            accentColor = MaterialTheme.colorScheme.primary,
                            onImageUriReady = { handleExpenseReceiptScan(it) },
                            onClearStatus = { expenseScanState = RecordScanUiState.Idle }
                        )
                    }

                    item {
                        var expandedVeh by remember { mutableStateOf(false) }
                        Box {
                            val activeVehName = vehicles.find { it.id == vehicleId }?.vehicleName ?: "Select Vehicle"
                            OutlinedButton(onClick = { expandedVeh = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Vehicle: $activeVehName")
                            }
                            DropdownMenu(expanded = expandedVeh, onDismissRequest = { expandedVeh = false }) {
                                vehicles.forEach { veh ->
                                    DropdownMenuItem(
                                        text = { Text(veh.vehicleName) },
                                        onClick = {
                                            vehicleId = veh.id
                                            expandedVeh = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        var expandedCat by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { expandedCat = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Category: $category")
                            }
                            DropdownMenu(expanded = expandedCat, onDismissRequest = { expandedCat = false }) {
                                categories.forEach { cat ->
                                    DropdownMenuItem(
                                        text = { Text(cat) },
                                        onClick = {
                                            category = cat
                                            expandedCat = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = amount,
                            onValueChange = { amount = it },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = { Text("Amount (₹)") },
                            modifier = Modifier.fillMaxWidth().testTag("expense_amount_input")
                        )
                    }

                    item {
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("Notes / Description") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    item {
                        DatePickerField(
                            label = "Expense Date",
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
                        if (vehicleId > 0 && amount.isNotBlank()) {
                            val newExpense = Expense(
                                id = editingExpense?.id ?: 0,
                                vehicleId = vehicleId,
                                expenseDate = expenseDate,
                                category = category,
                                amount = amount.toDoubleOrNull() ?: 0.0,
                                notes = notes.ifBlank { "General $category expense" }
                            )
                            if (editingExpense != null) {
                                viewModel.updateExpense(newExpense)
                            } else {
                                viewModel.addExpense(newExpense)
                            }
                            showAddDialog = false
                            resetFields()
                        }
                    }
                ) {
                    Text("Save Expense")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddDialog = false
                    resetFields()
                }) { Text("Cancel") }
            }
        )
    }

    if (itemToDelete != null) {
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Confirm Deletion") },
            text = { Text("Are you sure you want to delete this ?") },
            confirmButton = {
                Button(
                    onClick = {
                        itemToDelete?.let { viewModel.deleteExpense(it) }
                        itemToDelete = null
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentVaultScreen(
    viewModel: ManaVahanaViewModel
) {
    val context = LocalContext.current
    val langCode = com.manavahana.ui.LocalAppLanguage.current
    val contentResolver = context.contentResolver
    val vehicles by viewModel.vehicles.collectAsState()
    val allDocuments by viewModel.allDocuments.collectAsState()
    val selectedVehicle by viewModel.selectedVehicle.collectAsState()
    val pendingReminders by viewModel.pendingReminders.collectAsState()

    val coroutineScope = rememberCoroutineScope()
    var showAddDialog by remember { mutableStateOf(false) }
    var editingDoc by remember { mutableStateOf<Document?>(null) }
    var previewingDoc by remember { mutableStateOf<Document?>(null) }
    var renewingDoc by remember { mutableStateOf<Document?>(null) }
    var itemToDelete by remember { mutableStateOf<Document?>(null) }

    // Form attributes
    var vehicleId by remember { mutableStateOf(0) }
    var docType by remember { mutableStateOf("RC") }
    val docTypes = listOf("RC", "Insurance", "Pollution Certificate", "License", "Service Bills")
    var title by remember { mutableStateOf("") }
    var expiryDate by remember { mutableStateOf(0L) }
    var documentPath by remember { mutableStateOf<String?>(null) }
    var docScanState by remember { mutableStateOf<RecordScanUiState>(RecordScanUiState.Idle) }

    fun handleVaultDocumentScan(uri: Uri) {
        val localPath = copyUriToInternalStorage(context, uri, "doc")
        documentPath = localPath ?: uri.toString()
        coroutineScope.launch {
            docScanState = RecordScanUiState.Scanning
            try {
                val ocr = ImageTextExtractor.extractTextFromDocumentUri(context, uri)
                val parsed = RecordImageParsers.parseDocumentInfo(ocr.orderedLines, hintDocType = docType)
                parsed.docType?.let { detected ->
                    if (detected in docTypes) docType = detected
                }
                if (title.isBlank()) {
                    title = parsed.title ?: "$docType Document"
                }
                parsed.expiryDateMillis?.let { expiryDate = it }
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

    if (previewingDoc != null) {
        val doc = previewingDoc!!
        val vehicleName = vehicles.find { it.id == doc.vehicleId }?.vehicleName
        DocumentViewerDialog(
            document = doc,
            vehicleName = vehicleName,
            onDismiss = { previewingDoc = null },
            onEditAttach = {
                editingDoc = doc
                vehicleId = doc.vehicleId
                docType = doc.docType
                title = doc.title
                expiryDate = doc.expiryDate ?: 0L
                documentPath = if (DocumentFileUtils.isRealDocumentPath(doc.documentPath)) doc.documentPath else null
                docScanState = RecordScanUiState.Idle
                showAddDialog = true
            },
            onRenew = { renewingDoc = doc }
        )
    }

    val fileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            handleVaultDocumentScan(uri)
        }
    }

    val photoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            handleVaultDocumentScan(uri)
        }
    }

    val sdf = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())

    fun resetFields() {
        editingDoc = null
        vehicleId = selectedVehicle?.id ?: vehicles.firstOrNull()?.id ?: 0
        docType = "RC"
        title = ""
        expiryDate = 0L
        documentPath = null
        docScanState = RecordScanUiState.Idle
    }

    LaunchedEffect(selectedVehicle, showAddDialog) {
        if (showAddDialog && editingDoc == null) {
            vehicleId = selectedVehicle?.id ?: vehicles.firstOrNull()?.id ?: 0
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().testTag("document_vault_screen"),
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    if (vehicles.isEmpty()) {
                        android.widget.Toast.makeText(context, "Please add a vehicle from the Dashboard first!", android.widget.Toast.LENGTH_LONG).show()
                    } else {
                        resetFields()
                        showAddDialog = true
                    }
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("add_document_fab")
            ) {
                Icon(Icons.Default.FolderZip, contentDescription = "Add Document card")
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 600.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = if (langCode == "te") "డాక్యుమెంట్ వాల్ట్" else if (langCode == "hi") "दस्तावेज़ तिजोरी" else "Document Vault",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Store RC, Insurance cards, license files locally with secure local encryption tags.",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f)
                )

                // Upcoming Expiries & Expiry Reminders (పరిమితి ముగింపు రిమైండర్లు)
                val currentTime = System.currentTimeMillis()
                val loomingReminders = remember(pendingReminders) {
                    pendingReminders.filter { reminder ->
                        val isDocCategory = reminder.category in listOf("Insurance", "Pollution", "License") ||
                                reminder.title.contains("Expiry", ignoreCase = true) ||
                                reminder.title.contains("Renew", ignoreCase = true)
                        val timeDiff = reminder.reminderDate - currentTime
                        isDocCategory && (timeDiff < 30L * 24 * 60 * 60 * 1000L) // Under 30 days
                    }.sortedBy { it.reminderDate }
                }

                if (loomingReminders.isNotEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth().testTag("expiry_reminders_card"),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f)),
                        shape = RoundedCornerShape(16.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (langCode == "te") "త్వరలో ముగిసే పరిమితులు" else if (langCode == "hi") "शीघ्र समाप्त होने वाले" else "Near Expiries",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            loomingReminders.forEach { reminder ->
                                val daysLeft = ((reminder.reminderDate - currentTime) / (24 * 60 * 60 * 1000L)).toInt()
                                val statusText = when {
                                    daysLeft < 0 -> if (langCode == "te") "🔴 కాలపరిమితి ముగిసింది (Missed ${-daysLeft} రోజుల క్రితం)" else if (langCode == "hi") "🔴 Missed (${-daysLeft} दिन पहले)" else "🔴 Missed (${-daysLeft} days ago)"
                                    daysLeft == 0 -> if (langCode == "te") "⚠️ ఈరోజే ముగుస్తుంది (Due Today)" else if (langCode == "hi") "⚠️ Due Today" else "⚠️ Due Today!"
                                    daysLeft == 1 -> if (langCode == "te") "⏳ రేపే ముగుస్తుంది (Due Tomorrow)" else if (langCode == "hi") "⏳ Due Tomorrow" else "⏳ Due Tomorrow!"
                                    else -> if (langCode == "te") "⏳ ${daysLeft} రోజుల్లో ముగుస్తుంది (Due in ${daysLeft}d)" else if (langCode == "hi") "⏳ Due in ${daysLeft} days" else "⏳ Due in ${daysLeft} days"
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(reminder.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onErrorContainer)
                                        Text(
                                            statusText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (daysLeft < 0) Color(0xFFFF6E6E) else if (daysLeft <= 3) Color(0xFFFFB74D) else MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        val matchedDoc = allDocuments.find { d ->
                                            d.vehicleId == reminder.vehicleId && (
                                                d.title.equals(reminder.title.removeSuffix(" Expiry"), ignoreCase = true) ||
                                                reminder.title.contains(d.title, ignoreCase = true) ||
                                                d.docType.equals(reminder.category, ignoreCase = true)
                                            )
                                        }
                                        if (matchedDoc != null) {
                                            FilledTonalButton(
                                                onClick = { renewingDoc = matchedDoc },
                                                modifier = Modifier.height(30.dp),
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                            ) {
                                                Icon(Icons.Default.Autorenew, contentDescription = null, modifier = Modifier.size(13.dp))
                                                Spacer(modifier = Modifier.width(3.dp))
                                                Text(if (langCode == "te") "పునరుద్ధరణ" else "Renew", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        IconButton(
                                            onClick = { viewModel.toggleReminderCompleted(reminder) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "Mark Cleared",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (vehicles.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                            Icon(
                                imageVector = Icons.Default.DirectionsCar,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (langCode == "te") "వాహన వివరాలు లేవు" else if (langCode == "hi") "कोई वाहन नहीं है" else "No Vehicle Added",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (langCode == "te") {
                                    "లాగ్స్ ట్రాక్ చేయడానికి ముందు దయచేసి డాష్‌బోర్డ్‌లో వాహనాన్ని మొదట చేర్చండి."
                                } else if (langCode == "hi") {
                                    "लॉग्स को ट्रैक करने से पहले कृपया डैशबोर्ड पर पहले वाहन जोड़ें।"
                                } else {
                                    "Please add a vehicle first on the Dashboard before tracking logs."
                                },
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }
                    }
                } else if (allDocuments.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No documents saved. Tap + to store documents.", color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f))
                    }
                } else {
                    LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        items(allDocuments) { doc ->
                            val vehicleName = vehicles.find { it.id == doc.vehicleId }?.vehicleName ?: "Vehicle"
                            val isDocExpired = doc.expiryDate != null && doc.expiryDate > 0 && doc.expiryDate < currentTime
                            val docDaysLeft = if (doc.expiryDate != null && doc.expiryDate > 0) ((doc.expiryDate - currentTime) / (24 * 60 * 60 * 1000L)).toInt() else null
                            val isDocExpiringSoon = docDaysLeft != null && docDaysLeft in 0..30

                            val hasAttachedFile = DocumentFileUtils.isRealDocumentPath(doc.documentPath)

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { previewingDoc = doc }
                                    .testTag("doc_card_${doc.id}"),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isDocExpired) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                                    else if (isDocExpiringSoon) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    else MaterialTheme.colorScheme.surface
                                ),
                                border = if (isDocExpired) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                                else if (isDocExpiringSoon) androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.5f))
                                else null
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
                                                        else -> Icons.Default.Lock
                                                    },
                                                    contentDescription = null,
                                                    tint = if (isDocExpired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("$vehicleName - ${doc.title}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                            }
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text("Doc Type: ${doc.docType}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))

                                            // Expiry status indicator badge
                                            if (doc.expiryDate != null && doc.expiryDate > 0) {
                                                Spacer(modifier = Modifier.height(4.dp))
                                                val (statusBadgeText, badgeColor, badgeBg) = when {
                                                    isDocExpired -> Triple(
                                                        if (langCode == "te") "🔴 కాలపరిమితి ముగిసింది (${-docDaysLeft!!} రోజుల క్రితం)" else "🔴 Expired ${-docDaysLeft!!} days ago",
                                                        MaterialTheme.colorScheme.error,
                                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                                                    )
                                                    isDocExpiringSoon -> Triple(
                                                        if (langCode == "te") "⚠️ ${docDaysLeft} రోజుల్లో ముగుస్తుంది" else "⚠️ Expires in $docDaysLeft days",
                                                        Color(0xFFB45309),
                                                        Color(0xFFFEF3C7)
                                                    )
                                                    else -> Triple(
                                                        if (langCode == "te") "🟢 గడువు: ${sdf.format(Date(doc.expiryDate))}" else "🟢 Valid till ${sdf.format(Date(doc.expiryDate))}",
                                                        Color(0xFF047857),
                                                        Color(0xFFECFDF5)
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(badgeBg)
                                                        .padding(horizontal = 8.dp, vertical = 2.dp)
                                                ) {
                                                    Text(statusBadgeText, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = badgeColor)
                                                }
                                            }
                                        }

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = { previewingDoc = doc },
                                                modifier = Modifier.testTag("btn_view_icon_${doc.id}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Visibility,
                                                    contentDescription = "View Doc",
                                                    modifier = Modifier.size(18.dp),
                                                    tint = if (hasAttachedFile) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    editingDoc = doc
                                                    vehicleId = doc.vehicleId
                                                    docType = doc.docType
                                                    title = doc.title
                                                    expiryDate = doc.expiryDate ?: 0L
                                                    documentPath = if (hasAttachedFile) doc.documentPath else null
                                                    docScanState = RecordScanUiState.Idle
                                                    showAddDialog = true
                                                }
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Edit Doc", modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(onClick = { itemToDelete = doc }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete Doc", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = if (!hasAttachedFile) {
                                            when (langCode) {
                                                "te" -> "ఫైల్ / ఫోటో జతచేయబడలేదు"
                                                "hi" -> "कोई फ़ाइल संलग्न नहीं"
                                                else -> "No paper attached"
                                            }
                                        } else {
                                            when (langCode) {
                                                "te" -> "📄 డాక్యుమెంట్ జతచేయబడింది"
                                                "hi" -> "📄 दस्तावेज़ संलग्न है"
                                                else -> "📄 Paper attached"
                                            }
                                        },
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    // Action Row: View Doc + Renew / Replace Paper
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        FilledTonalButton(
                                            onClick = { previewingDoc = doc },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("btn_view_doc_${doc.id}")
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

                                        Button(
                                            onClick = { renewingDoc = doc },
                                            colors = if (isDocExpired) {
                                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                            } else if (isDocExpiringSoon) {
                                                ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706))
                                            } else {
                                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp)
                                                .testTag("btn_renew_doc_${doc.id}")
                                        ) {
                                            Icon(Icons.Default.Autorenew, contentDescription = null, modifier = Modifier.size(15.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isDocExpired) {
                                                    when (langCode) {
                                                        "te" -> "పునరుద్ధరించండి"
                                                        "hi" -> "नवीनीकरण"
                                                        else -> "Renew Now"
                                                    }
                                                } else {
                                                    when (langCode) {
                                                        "te" -> "పునరుద్ధరణ"
                                                        "hi" -> "नवीनीकरण"
                                                        else -> "Renew"
                                                    }
                                                },
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold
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
    }

    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddDialog = false
                resetFields()
            },
            title = { Text(if (editingDoc != null) "Edit Document Securely" else "Store Document Securely") },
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
                            onImageUriReady = { handleVaultDocumentScan(it) },
                            onClearStatus = { docScanState = RecordScanUiState.Idle }
                        )
                    }

                    item {
                        var expandedVeh by remember { mutableStateOf(false) }
                        Box {
                            val activeVehName = vehicles.find { it.id == vehicleId }?.vehicleName ?: "Select Vehicle"
                            OutlinedButton(onClick = { expandedVeh = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Vehicle: $activeVehName")
                            }
                            DropdownMenu(expanded = expandedVeh, onDismissRequest = { expandedVeh = false }) {
                                vehicles.forEach { veh ->
                                    DropdownMenuItem(
                                        text = { Text(veh.vehicleName) },
                                        onClick = {
                                            vehicleId = veh.id
                                            expandedVeh = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    item {
                        var expandedDoc by remember { mutableStateOf(false) }
                        Box {
                            OutlinedButton(onClick = { expandedDoc = true }, modifier = Modifier.fillMaxWidth()) {
                                Text("Doc Type: $docType")
                            }
                            DropdownMenu(expanded = expandedDoc, onDismissRequest = { expandedDoc = false }) {
                                docTypes.forEach { type ->
                                    DropdownMenuItem(
                                        text = { Text(type) },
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
                            value = title,
                            onValueChange = { title = it },
                            label = { Text("Document Title (e.g., My RC Copy)") },
                            modifier = Modifier.fillMaxWidth().testTag("document_title_input")
                        )
                    }

                    item {
                        val displayExpiry = if (expiryDate > 0) sdf.format(Date(expiryDate)) else "No Expiry / Lifetime"
                        Box(modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val c = Calendar.getInstance()
                                DatePickerDialog(context, { _, y, m, d ->
                                    val sel = Calendar.getInstance().apply { set(y, m, d) }
                                    expiryDate = sel.timeInMillis
                                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                            }
                        ) {
                            OutlinedTextField(
                                value = displayExpiry,
                                onValueChange = {},
                                readOnly = true,
                                enabled = false,
                                label = { Text("Expiry Date") },
                                modifier = Modifier.fillMaxWidth().testTag("document_expiry_date_input"),
                                trailingIcon = {
                                    if (expiryDate > 0) {
                                        IconButton(onClick = { expiryDate = 0L }) {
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
                        val selectedFileName = remember(documentPath) {
                            if (documentPath.isNullOrEmpty()) {
                                null
                            } else {
                                try {
                                    val uri = Uri.parse(documentPath)
                                    var resolvedName: String? = null
                                    if (uri.scheme == "content") {
                                        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                                            if (cursor.moveToFirst()) {
                                                val nameIdx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                                                if (nameIdx != -1) {
                                                    resolvedName = cursor.getString(nameIdx)
                                                }
                                            }
                                        }
                                    }
                                    resolvedName ?: uri.lastPathSegment
                                } catch (e: Exception) {
                                    "Selected Document"
                                }
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (selectedFileName != null) "Attached: $selectedFileName 👍" else "Document Paper / Image (Optional)",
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
                                        photoLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(Icons.Default.AddAPhoto, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Pick Photo", fontSize = 11.sp)
                                }

                                OutlinedButton(
                                    onClick = { fileLauncher.launch("*/*") },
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
                        if (vehicleId > 0 && title.isNotBlank()) {
                            val newDoc = Document(
                                id = editingDoc?.id ?: 0,
                                vehicleId = vehicleId,
                                docType = docType,
                                title = title,
                                expiryDate = if (expiryDate > 0) expiryDate else null,
                                documentPath = documentPath?.takeIf { DocumentFileUtils.isRealDocumentPath(it) },
                                isEncrypted = true
                            )
                            if (editingDoc != null) {
                                viewModel.updateDocument(context, newDoc)
                            } else {
                                viewModel.addDocument(context, newDoc)
                            }
                            showAddDialog = false
                            resetFields()
                        }
                    }
                ) {
                    Text("Encrypt and Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddDialog = false
                    resetFields()
                }) { Text("Cancel") }
            }
        )
    }

    if (itemToDelete != null) {
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Confirm Deletion") },
            text = { Text("Are you sure you want to delete this ?") },
            confirmButton = {
                Button(
                    onClick = {
                        itemToDelete?.let { viewModel.deleteDocument(context, it) }
                        itemToDelete = null
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (renewingDoc != null) {
        val docToRenew = renewingDoc!!
        val vehicleName = vehicles.find { it.id == docToRenew.vehicleId }?.vehicleName ?: "Vehicle"
        RenewDocumentDialog(
            document = docToRenew,
            vehicleName = vehicleName,
            onDismiss = { renewingDoc = null },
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
                    if (langCode == "te") "పత్రం విజయవంతంగా పునరుద్ధరించబడింది! కొత్త పత్రం భద్రపరచబడింది." else "Document renewed successfully with new paper and expiry date!",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                renewingDoc = null
            }
        )
    }
}
