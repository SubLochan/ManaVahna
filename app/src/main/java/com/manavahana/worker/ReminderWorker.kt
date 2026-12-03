package com.manavahana.worker

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.manavahana.MainActivity
import com.manavahana.ManaVahanaApplication
import com.manavahana.data.model.Vehicle
import com.manavahana.data.model.Document
import com.manavahana.data.model.Reminder
import kotlinx.coroutines.flow.firstOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    data class ExpiryResolution(
        val latestDocExpiryByVehicleAndCat: Map<Pair<Int, String>, Long>,
        val effectiveVehicleInsuranceExpiry: Map<Int, Long>,
        val effectiveVehiclePollutionExpiry: Map<Int, Long>,
        val effectiveExpiryByVehicleAndCat: Map<Pair<Int, String>, Long>
    )

    data class NotificationContent(
        val title: String,
        val message: String
    )

    companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
        const val NOTIFY_THRESHOLD_MS = 7 * DAY_MS

        fun normalizeCategory(typeOrCategory: String?): String? {
            if (typeOrCategory.isNullOrBlank()) return null
            return when {
                typeOrCategory.contains("Insurance", ignoreCase = true) -> "Insurance"
                typeOrCategory.contains("Pollution", ignoreCase = true) ||
                    typeOrCategory.equals("PUC", ignoreCase = true) ||
                    typeOrCategory.contains("PUC ", ignoreCase = true) -> "Pollution"
                typeOrCategory.contains("License", ignoreCase = true) -> "License"
                else -> null
            }
        }

        fun shouldTriggerDirectedDocAlert(
            expiryDate: Long?,
            alertType: String,
            expectedExpiry: Long,
            currentTime: Long
        ): Boolean {
            if (expiryDate == null || expiryDate <= 0L) return false
            if (expectedExpiry > 0L && expiryDate != expectedExpiry) return false
            val diff = expiryDate - currentTime
            return when (alertType) {
                "7_days_before" -> diff <= 8 * DAY_MS
                "1_day_before" -> diff <= 2 * DAY_MS
                else -> diff <= 1 * DAY_MS
            }
        }

        fun resolveExpiries(
            vehicles: List<Vehicle>,
            documents: List<Document>
        ): ExpiryResolution {
            val latestDocExpiryByVehicleAndCat = mutableMapOf<Pair<Int, String>, Long>()
            for (doc in documents) {
                val expiry = doc.expiryDate ?: continue
                if (expiry <= 0L) continue
                val cat = normalizeCategory(doc.docType) ?: continue
                val key = doc.vehicleId to cat
                val currentMax = latestDocExpiryByVehicleAndCat[key] ?: 0L
                if (expiry > currentMax) {
                    latestDocExpiryByVehicleAndCat[key] = expiry
                }
            }

            val effectiveVehicleInsuranceExpiry = mutableMapOf<Int, Long>()
            val effectiveVehiclePollutionExpiry = mutableMapOf<Int, Long>()
            val effectiveExpiryByVehicleAndCat = latestDocExpiryByVehicleAndCat.toMutableMap()

            for (vehicle in vehicles) {
                val docIns = latestDocExpiryByVehicleAndCat[vehicle.id to "Insurance"] ?: 0L
                val effIns = maxOf(vehicle.insuranceExpiry, docIns)
                effectiveVehicleInsuranceExpiry[vehicle.id] = effIns
                if (effIns > 0L) {
                    effectiveExpiryByVehicleAndCat[vehicle.id to "Insurance"] = effIns
                }

                val docPol = latestDocExpiryByVehicleAndCat[vehicle.id to "Pollution"] ?: 0L
                val effPol = maxOf(vehicle.pollutionExpiry, docPol)
                effectiveVehiclePollutionExpiry[vehicle.id] = effPol
                if (effPol > 0L) {
                    effectiveExpiryByVehicleAndCat[vehicle.id to "Pollution"] = effPol
                }
            }

            return ExpiryResolution(
                latestDocExpiryByVehicleAndCat = latestDocExpiryByVehicleAndCat,
                effectiveVehicleInsuranceExpiry = effectiveVehicleInsuranceExpiry,
                effectiveVehiclePollutionExpiry = effectiveVehiclePollutionExpiry,
                effectiveExpiryByVehicleAndCat = effectiveExpiryByVehicleAndCat
            )
        }

        fun isDocumentSuperseded(
            document: Document,
            latestDocExpiryByVehicleAndCat: Map<Pair<Int, String>, Long>,
            currentTime: Long,
            notifyThresholdMs: Long = NOTIFY_THRESHOLD_MS
        ): Boolean {
            val expiry = document.expiryDate ?: return false
            if (expiry <= 0L) return false
            val cat = normalizeCategory(document.docType)
            if (cat != "Insurance" && cat != "Pollution") return false
            val latest = latestDocExpiryByVehicleAndCat[document.vehicleId to cat] ?: return false
            return latest > expiry && (latest - currentTime) > notifyThresholdMs
        }

        fun isStalePreRenewalReminder(
            reminder: Reminder,
            effectiveExpiryByVehicleAndCat: Map<Pair<Int, String>, Long>,
            currentTime: Long,
            notifyThresholdMs: Long = NOTIFY_THRESHOLD_MS
        ): Boolean {
            if (reminder.isCompleted) return false
            val vehicleId = reminder.vehicleId ?: return false
            val cat = normalizeCategory(reminder.category) ?: normalizeCategory(reminder.title) ?: return false
            val effectiveExpiry = effectiveExpiryByVehicleAndCat[vehicleId to cat] ?: return false
            if (effectiveExpiry <= currentTime + notifyThresholdMs) return false
            val looksLikeAutoExpiryReminder =
                reminder.title.endsWith("Expiry", ignoreCase = true) ||
                    reminder.title.contains("Renewal", ignoreCase = true) ||
                    reminder.description.contains("expiring", ignoreCase = true) ||
                    reminder.description.contains("Renew", ignoreCase = true)
            return looksLikeAutoExpiryReminder && reminder.reminderDate < effectiveExpiry - (3 * DAY_MS)
        }

        fun resolveLanguageCode(rawLang: String?): String = when (rawLang) {
            "te" -> "te"
            "hi" -> "hi"
            else -> "en"
        }

        fun formatNotificationDate(timestampMillis: Long): String {
            val sdf = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
            return sdf.format(Date(timestampMillis))
        }

        fun localizeReminderTitle(title: String, langCode: String?): String {
            val code = resolveLanguageCode(langCode)
            val trimmed = title.trim()
            return when (code) {
                "te" -> when {
                    trimmed == "Next Service Due" -> "తదుపరి సర్వీస్ గడువు"
                    trimmed.endsWith(" - Insurance Renewal", ignoreCase = true) ->
                        "${trimmed.substringBeforeLast(" - Insurance Renewal")} - ఇన్సూరెన్స్ రెన్యువల్"
                    trimmed.endsWith(" - PUC Renewal", ignoreCase = true) ->
                        "${trimmed.substringBeforeLast(" - PUC Renewal")} - పొల్యూషన్ (PUC) రెన్యువల్"
                    trimmed.endsWith(" Expiry", ignoreCase = true) ->
                        "${trimmed.substringBeforeLast(" Expiry")} గడువు"
                    else -> com.manavahana.ui.Localizer.translate(trimmed, "te")
                }
                "hi" -> when {
                    trimmed == "Next Service Due" -> "अगली सर्विस देय"
                    trimmed.endsWith(" - Insurance Renewal", ignoreCase = true) ->
                        "${trimmed.substringBeforeLast(" - Insurance Renewal")} - बीमा नवीनीकरण"
                    trimmed.endsWith(" - PUC Renewal", ignoreCase = true) ->
                        "${trimmed.substringBeforeLast(" - PUC Renewal")} - प्रदूषण (PUC) नवीनीकरण"
                    trimmed.endsWith(" Expiry", ignoreCase = true) ->
                        "${trimmed.substringBeforeLast(" Expiry")} समाप्ति"
                    else -> com.manavahana.ui.Localizer.translate(trimmed, "hi")
                }
                else -> com.manavahana.ui.Localizer.translate(trimmed, "en")
            }
        }

        fun localizeReminderDescription(description: String, langCode: String?): String {
            val code = resolveLanguageCode(langCode)
            val trimmed = description.trim()
            if (trimmed.isEmpty()) return ""
            return when (code) {
                "te" -> when {
                    trimmed == "Upcoming scheduled service. Logged from previous service notes." ->
                        "రాబోయే షెడ్యూల్డ్ సర్వీస్. మునుపటి సర్వీస్ నోట్స్ నుండి నమోదు చేయబడింది."
                    trimmed == "Insurance is expiring. Renew with insurance provider." ->
                        "ఇన్సూరెన్స్ గడువు ముగియనుంది. మీ ఇన్సూరెన్స్ ప్రొవైడర్‌తో రెన్యువల్ చేయండి."
                    trimmed == "Pollution Certificate is expiring. Visit nearest emission center." ->
                        "పొల్యూషన్ సర్టిఫికేట్ గడువు ముగియనుంది. సమీపంలోని ఎమిషన్ సెంటర్‌ను సందర్శించండి."
                    trimmed.startsWith("Document ") && trimmed.endsWith(" is expiring. Renew in time.") -> {
                        val docTitle = trimmed.removePrefix("Document ").removeSuffix(" is expiring. Renew in time.")
                        "డాక్యుమెంట్ $docTitle గడువు ముగియనుంది. సమయానికి రెన్యువల్ చేయండి."
                    }
                    else -> com.manavahana.ui.Localizer.translate(trimmed, "te")
                }
                "hi" -> when {
                    trimmed == "Upcoming scheduled service. Logged from previous service notes." ->
                        "आगामी निर्धारित सर्विस। पिछली सर्विस नोट्स से दर्ज किया गया।"
                    trimmed == "Insurance is expiring. Renew with insurance provider." ->
                        "बीमा समाप्त होने वाला है। अपने बीमा प्रदाता से नवीनीकरण करें।"
                    trimmed == "Pollution Certificate is expiring. Visit nearest emission center." ->
                        "प्रदूषण प्रमाणपत्र समाप्त होने वाला है। नजदीकी जांच केंद्र पर जाएं।"
                    trimmed.startsWith("Document ") && trimmed.endsWith(" is expiring. Renew in time.") -> {
                        val docTitle = trimmed.removePrefix("Document ").removeSuffix(" is expiring. Renew in time.")
                        "दस्तावेज़ $docTitle समाप्त होने वाला है। समय पर नवीनीकरण करें।"
                    }
                    else -> com.manavahana.ui.Localizer.translate(trimmed, "hi")
                }
                else -> com.manavahana.ui.Localizer.translate(trimmed, "en")
            }
        }

        fun buildDirectedDocumentAlertContent(
            docType: String,
            docTitle: String,
            expiryDate: Long,
            alertType: String,
            langCode: String?
        ): NotificationContent {
            val code = resolveLanguageCode(langCode)
            val formattedDate = formatNotificationDate(expiryDate)
            val localizedType = com.manavahana.ui.Localizer.getLocalizedText(docType, code)
            return when (code) {
                "te" -> when (alertType) {
                    "7_days_before" -> NotificationContent(
                        title = "$localizedType: $docTitle (7 రోజుల్లో గడువు ముగుస్తుంది)",
                        message = "మీ సేవ్ చేసిన డాక్యుమెంట్ గడువు 7 రోజుల్లో ($formattedDate) ముగుస్తుంది. దయచేసి అప్‌డేట్ చూసుకోండి!"
                    )
                    "1_day_before" -> NotificationContent(
                        title = "$localizedType: $docTitle (రేపటితో ముగియనుంది)",
                        message = "మీ సేవ్ చేసిన డాక్యుమెంట్ గడువు రేపటితో ($formattedDate) ముగుస్తుంది. దయచేసి సిద్ధం చేసుకోండి!"
                    )
                    else -> NotificationContent(
                        title = "$localizedType: $docTitle (కాలపరిమితి ముగిసింది)",
                        message = "మీ సేవ్ చేసిన డాక్యుమెంట్ గడువు ($formattedDate) నాటికి ముగిసింది. దయచేసి వెంటనే అప్‌డేట్ చేయండి!"
                    )
                }
                "hi" -> when (alertType) {
                    "7_days_before" -> NotificationContent(
                        title = "$localizedType: $docTitle (7 दिनों में समाप्ति)",
                        message = "आपका सहेजा हुआ दस्तावेज़ 7 दिनों में ($formattedDate) समाप्त हो जाएगा। कृपया अपडेट करें!"
                    )
                    "1_day_before" -> NotificationContent(
                        title = "$localizedType: $docTitle (कल समाप्त होगा)",
                        message = "आपका सहेजा हुआ दस्तावेज़ कल ($formattedDate) समाप्त हो जाएगा। कृपया तैयार रखें!"
                    )
                    else -> NotificationContent(
                        title = "$localizedType: $docTitle (समय सीमा समाप्त)",
                        message = "आपका सहेजा हुआ दस्तावेज़ $formattedDate को समाप्त हो गया। कृपया तुरंत अपडेट करें!"
                    )
                }
                else -> when (alertType) {
                    "7_days_before" -> NotificationContent(
                        title = "$localizedType: $docTitle (Due in 7 Days)",
                        message = "Your saved document expires in 7 days ($formattedDate). Please plan to update it."
                    )
                    "1_day_before" -> NotificationContent(
                        title = "$localizedType: $docTitle (Due Tomorrow)",
                        message = "Your saved document expires tomorrow ($formattedDate). Please get it ready!"
                    )
                    else -> NotificationContent(
                        title = "$localizedType: $docTitle (Expired)",
                        message = "Your saved document expired on $formattedDate. Please update it immediately!"
                    )
                }
            }
        }

        fun buildReminderNotificationContent(
            title: String,
            description: String,
            reminderDate: Long,
            isOverdue: Boolean,
            langCode: String?
        ): NotificationContent {
            val code = resolveLanguageCode(langCode)
            val formattedDate = formatNotificationDate(reminderDate)
            val localizedTitle = localizeReminderTitle(title, code)
            val localizedDesc = localizeReminderDescription(description, code)
            return when (code) {
                "te" -> if (isOverdue) {
                    NotificationContent(
                        title = "మనవాహన: $localizedTitle (గడువు ముగిసింది)",
                        message = if (localizedDesc.isNotEmpty()) {
                            "గడువు తేదీ: $formattedDate. $localizedDesc"
                        } else {
                            "గడువు తేదీ: $formattedDate."
                        }
                    )
                } else {
                    NotificationContent(
                        title = "మనవాహన: $localizedTitle (త్వరలో ఉంది)",
                        message = localizedDesc.ifEmpty { "మీకు ఒక రిమైండర్ టాస్క్ ఉంది. గడువు తేదీ: $formattedDate" }
                    )
                }
                "hi" -> if (isOverdue) {
                    NotificationContent(
                        title = "ManaVahana: $localizedTitle (समय सीमा पार)",
                        message = if (localizedDesc.isNotEmpty()) {
                            "अंतिम तिथि: $formattedDate। $localizedDesc"
                        } else {
                            "अंतिम तिथि: $formattedDate।"
                        }
                    )
                } else {
                    NotificationContent(
                        title = "ManaVahana: $localizedTitle (आगामी)",
                        message = localizedDesc.ifEmpty { "आपके पास एक अनुस्मारक कार्य है। अंतिम तिथि: $formattedDate" }
                    )
                }
                else -> if (isOverdue) {
                    NotificationContent(
                        title = "ManaVahana: $localizedTitle (Overdue)",
                        message = if (localizedDesc.isNotEmpty()) {
                            "Due date: $formattedDate. $localizedDesc"
                        } else {
                            "Due date: $formattedDate."
                        }
                    )
                } else {
                    NotificationContent(
                        title = "ManaVahana: $localizedTitle (Due Soon)",
                        message = localizedDesc.ifEmpty { "You have a reminder task due on $formattedDate." }
                    )
                }
            }
        }

        fun buildVehicleInsuranceNotificationContent(
            vehicleName: String,
            expiryDate: Long,
            isOverdue: Boolean,
            langCode: String?
        ): NotificationContent {
            val code = resolveLanguageCode(langCode)
            val formattedDate = formatNotificationDate(expiryDate)
            return when (code) {
                "te" -> if (isOverdue) {
                    NotificationContent(
                        title = "$vehicleName ఇన్సూరెన్స్ (గడువు ముగిసింది!)",
                        message = "మీ వాహన ఇన్సూరెన్స్ $formattedDate తేదీతో ముగిసింది. దయచేసి వెంటనే రిన్యూ చేయండి!"
                    )
                } else {
                    NotificationContent(
                        title = "$vehicleName ఇన్సూరెన్స్ (త్వరలో ముగియనుంది)",
                        message = "మీ ఇన్సూరెన్స్ $formattedDate తేదీతో ముగియనుంది. ఇప్పుడే రిన్యూ చేసుకోండి!"
                    )
                }
                "hi" -> if (isOverdue) {
                    NotificationContent(
                        title = "$vehicleName बीमा (समय सीमा समाप्त!)",
                        message = "आपका वाहन बीमा $formattedDate को समाप्त हो गया। कृपया तुरंत रिन्यू करें!"
                    )
                } else {
                    NotificationContent(
                        title = "$vehicleName बीमा (जल्द समाप्त होगा)",
                        message = "आपका वाहन बीमा $formattedDate को समाप्त होने वाला है। अभी रिन्यू करें!"
                    )
                }
                else -> if (isOverdue) {
                    NotificationContent(
                        title = "$vehicleName Insurance (Expired)",
                        message = "Your vehicle insurance expired on $formattedDate. Please renew immediately!"
                    )
                } else {
                    NotificationContent(
                        title = "$vehicleName Insurance (Due Soon)",
                        message = "Your vehicle insurance expires on $formattedDate. Renew now!"
                    )
                }
            }
        }

        fun buildVehiclePollutionNotificationContent(
            vehicleName: String,
            expiryDate: Long,
            isOverdue: Boolean,
            langCode: String?
        ): NotificationContent {
            val code = resolveLanguageCode(langCode)
            val formattedDate = formatNotificationDate(expiryDate)
            return when (code) {
                "te" -> if (isOverdue) {
                    NotificationContent(
                        title = "$vehicleName పొల్యూషన్ సర్టిఫికేట్ (గడువు ముగిసింది!)",
                        message = "మీ పొల్యూషన్ సర్టిఫికేట్ $formattedDate నాటికి ముగిసింది. వెంటనే కొత్తది పొందండి!"
                    )
                } else {
                    NotificationContent(
                        title = "$vehicleName పొల్యూషన్ సర్టిఫికేట్ (త్వరలో ముగియనుంది)",
                        message = "మీ పొల్యూషన్ సర్టిఫికేట్ $formattedDate తో ముగియనుంది. తనిఖీ చేయించుకోండి!"
                    )
                }
                "hi" -> if (isOverdue) {
                    NotificationContent(
                        title = "$vehicleName प्रदूषण प्रमाणपत्र (समय सीमा समाप्त!)",
                        message = "आपका प्रदूषण प्रमाणपत्र $formattedDate को समाप्त हो गया। कृपया नया प्रमाणपत्र प्राप्त करें!"
                    )
                } else {
                    NotificationContent(
                        title = "$vehicleName प्रदूषण प्रमाणपत्र (जल्द समाप्त होगा)",
                        message = "आपका प्रदूषण प्रमाणपत्र $formattedDate को समाप्त होने वाला है। कृपया जांच करवाएं!"
                    )
                }
                else -> if (isOverdue) {
                    NotificationContent(
                        title = "$vehicleName Pollution Certificate (Expired)",
                        message = "Your pollution certificate expired on $formattedDate. Please obtain a new certificate!"
                    )
                } else {
                    NotificationContent(
                        title = "$vehicleName Pollution Certificate (Due Soon)",
                        message = "Your pollution certificate expires on $formattedDate. Please get a PUC check done!"
                    )
                }
            }
        }

        fun buildVaultDocumentNotificationContent(
            docType: String,
            docTitle: String,
            expiryDate: Long,
            isOverdue: Boolean,
            langCode: String?
        ): NotificationContent {
            val code = resolveLanguageCode(langCode)
            val formattedDate = formatNotificationDate(expiryDate)
            val localizedType = com.manavahana.ui.Localizer.getLocalizedText(docType, code)
            return when (code) {
                "te" -> if (isOverdue) {
                    NotificationContent(
                        title = "$localizedType: $docTitle (గడువు ముగిసింది!)",
                        message = "మీ సేవ్ చేసిన డాక్యుమెంట్ $formattedDate తేదీతో ముగిసింది. దయచేసి అప్‌డేట్ చేయండి!"
                    )
                } else {
                    NotificationContent(
                        title = "$localizedType: $docTitle (త్వరలో ముగియనుంది)",
                        message = "మీ డాక్యుమెంట్ గడువు $formattedDate తేదీతో ముగియనుంది. దయచేసి అప్‌డేట్ చేయండి!"
                    )
                }
                "hi" -> if (isOverdue) {
                    NotificationContent(
                        title = "$localizedType: $docTitle (समय सीमा समाप्त!)",
                        message = "आपका सहेजा हुआ दस्तावेज़ $formattedDate को समाप्त हो गया। कृपया अपडेट करें!"
                    )
                } else {
                    NotificationContent(
                        title = "$localizedType: $docTitle (जल्द समाप्त होगा)",
                        message = "आपके दस्तावेज़ की समय सीमा $formattedDate को समाप्त हो रही है। कृपया समय पर अपडेट करें!"
                    )
                }
                else -> if (isOverdue) {
                    NotificationContent(
                        title = "$localizedType: $docTitle (Expired)",
                        message = "Your saved document expired on $formattedDate. Please update it!"
                    )
                } else {
                    NotificationContent(
                        title = "$localizedType: $docTitle (Due Soon)",
                        message = "Your document expires on $formattedDate. Please renew in time."
                    )
                }
            }
        }
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as? ManaVahanaApplication ?: return Result.failure()
        val repository = app.repository
        val langCode = resolveLanguageCode(app.userPreferencesRepository.selectedLanguage.firstOrNull())

        // Check for notifications permission first on newer devices
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val status = androidx.core.content.ContextCompat.checkSelfPermission(
                applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS
            )
            if (status != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                // If not granted, fail gracefully rather than crashing or throwing errors
                return Result.success()
            }
        }

        val currentTime = System.currentTimeMillis()
        val vehicles = repository.allVehicles.firstOrNull() ?: emptyList()
        val documents = repository.allDocuments.firstOrNull() ?: emptyList()
        val resolution = resolveExpiries(vehicles, documents)

        // Check if this was a directed, scheduled document expiry alarm
        val docId = inputData.getInt(DocumentNotificationScheduler.EXTRA_DOCUMENT_ID, -1)
        if (docId != -1) {
            val alertType = inputData.getString(DocumentNotificationScheduler.EXTRA_ALERT_TYPE) ?: "exact_day"
            val expectedExpiry = inputData.getLong(DocumentNotificationScheduler.EXTRA_EXPECTED_EXPIRY, -1L)
            val document = documents.find { it.id == docId }
            val isValidAlert = document != null &&
                shouldTriggerDirectedDocAlert(document.expiryDate, alertType, expectedExpiry, currentTime) &&
                !isDocumentSuperseded(document, resolution.latestDocExpiryByVehicleAndCat, currentTime)

            if (isValidAlert && document != null && document.expiryDate != null) {
                val content = buildDirectedDocumentAlertContent(
                    docType = document.docType,
                    docTitle = document.title,
                    expiryDate = document.expiryDate,
                    alertType = alertType,
                    langCode = langCode
                )
                sendNotification(DocumentNotificationScheduler.documentNotificationId(document.id), content.title, content.message)
            } else {
                DocumentNotificationScheduler.cancelDocumentNotification(applicationContext, docId)
            }
            return Result.success()
        }

        val notifyThreshold = NOTIFY_THRESHOLD_MS // 7 days ahead for proactive warning

        // 1. Check Explicit Reminders
        val reminders = repository.pendingReminders.firstOrNull() ?: emptyList()
        for (reminder in reminders) {
            if (isStalePreRenewalReminder(reminder, resolution.effectiveExpiryByVehicleAndCat, currentTime, notifyThreshold)) {
                repository.updateReminder(reminder.copy(isCompleted = true))
                DocumentNotificationScheduler.cancelReminderNotification(applicationContext, reminder.id)
                continue
            }

            val diff = reminder.reminderDate - currentTime
            val notifId = DocumentNotificationScheduler.reminderNotificationId(reminder.id)
            if (diff in 0..notifyThreshold) {
                val content = buildReminderNotificationContent(
                    title = reminder.title,
                    description = reminder.description,
                    reminderDate = reminder.reminderDate,
                    isOverdue = false,
                    langCode = langCode
                )
                sendNotification(id = notifId, title = content.title, message = content.message)
            } else if (diff < 0) {
                val content = buildReminderNotificationContent(
                    title = reminder.title,
                    description = reminder.description,
                    reminderDate = reminder.reminderDate,
                    isOverdue = true,
                    langCode = langCode
                )
                sendNotification(id = notifId, title = content.title, message = content.message)
            } else {
                DocumentNotificationScheduler.cancelNotification(applicationContext, notifId)
            }
        }

        // 2. Check Vehicle Expiries (Insurance & Pollution), harmonized with renewed Vault Documents
        for (vehicle in vehicles) {
            val effectiveIns = resolution.effectiveVehicleInsuranceExpiry[vehicle.id] ?: vehicle.insuranceExpiry
            val effectivePol = resolution.effectiveVehiclePollutionExpiry[vehicle.id] ?: vehicle.pollutionExpiry

            if (effectiveIns > vehicle.insuranceExpiry || effectivePol > vehicle.pollutionExpiry) {
                repository.updateVehicle(
                    vehicle.copy(
                        insuranceExpiry = effectiveIns,
                        pollutionExpiry = effectivePol
                    )
                )
            }

            // Insurance Expiry check
            val insNotifId = DocumentNotificationScheduler.vehicleInsuranceNotificationId(vehicle.id)
            if (effectiveIns > 0) {
                val insDiff = effectiveIns - currentTime
                if (insDiff in 0..notifyThreshold || insDiff < 0) {
                    val content = buildVehicleInsuranceNotificationContent(
                        vehicleName = vehicle.vehicleName,
                        expiryDate = effectiveIns,
                        isOverdue = insDiff < 0,
                        langCode = langCode
                    )
                    sendNotification(id = insNotifId, title = content.title, message = content.message)
                } else {
                    DocumentNotificationScheduler.cancelNotification(applicationContext, insNotifId)
                }
            } else {
                DocumentNotificationScheduler.cancelNotification(applicationContext, insNotifId)
            }

            // Pollution Expiry check
            val polNotifId = DocumentNotificationScheduler.vehiclePollutionNotificationId(vehicle.id)
            if (effectivePol > 0) {
                val polDiff = effectivePol - currentTime
                if (polDiff in 0..notifyThreshold || polDiff < 0) {
                    val content = buildVehiclePollutionNotificationContent(
                        vehicleName = vehicle.vehicleName,
                        expiryDate = effectivePol,
                        isOverdue = polDiff < 0,
                        langCode = langCode
                    )
                    sendNotification(id = polNotifId, title = content.title, message = content.message)
                } else {
                    DocumentNotificationScheduler.cancelNotification(applicationContext, polNotifId)
                }
            } else {
                DocumentNotificationScheduler.cancelNotification(applicationContext, polNotifId)
            }
        }

        // 3. Check Document Expiries from vault repository
        for (document in documents) {
            val docNotifId = DocumentNotificationScheduler.documentNotificationId(document.id)
            val expiry = document.expiryDate
            if (expiry != null && expiry > 0) {
                if (isDocumentSuperseded(document, resolution.latestDocExpiryByVehicleAndCat, currentTime, notifyThreshold)) {
                    DocumentNotificationScheduler.cancelNotification(applicationContext, docNotifId)
                    continue
                }
                val docDiff = expiry - currentTime
                if (docDiff in 0..notifyThreshold || docDiff < 0) {
                    val content = buildVaultDocumentNotificationContent(
                        docType = document.docType,
                        docTitle = document.title,
                        expiryDate = expiry,
                        isOverdue = docDiff < 0,
                        langCode = langCode
                    )
                    sendNotification(id = docNotifId, title = content.title, message = content.message)
                } else {
                    DocumentNotificationScheduler.cancelNotification(applicationContext, docNotifId)
                }
            } else {
                DocumentNotificationScheduler.cancelNotification(applicationContext, docNotifId)
            }
        }

        // 4. Check for App Updates in Background (Play Store / In-App Updates)
        try {
            val packageName = applicationContext.packageName
            val packageInfo = try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    applicationContext.packageManager.getPackageInfo(packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    applicationContext.packageManager.getPackageInfo(packageName, 0)
                }
            } catch (e: Exception) {
                null
            }
            val realInstalledVersionName = packageInfo?.versionName ?: "1.0"
            val installedVersionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                packageInfo?.longVersionCode?.toInt() ?: 1
            } else {
                @Suppress("DEPRECATION")
                packageInfo?.versionCode ?: 1
            }

            var isUpdateFound = false
            var targetVersionName = ""
            var targetVersionCode = -1

            // Strategy A: Play Core In-App Update API
            try {
                val appUpdateManager = com.google.android.play.core.appupdate.AppUpdateManagerFactory.create(applicationContext)
                val appUpdateInfo = com.google.android.gms.tasks.Tasks.await(appUpdateManager.appUpdateInfo)
                if (appUpdateInfo.updateAvailability() == com.google.android.play.core.install.model.UpdateAvailability.UPDATE_AVAILABLE) {
                    isUpdateFound = true
                    targetVersionCode = appUpdateInfo.availableVersionCode()
                    val scraped = com.manavahana.ui.PlayStoreVersionFetcher.fetchVersion(packageName)
                    targetVersionName = if (!scraped.isNullOrBlank() && com.manavahana.ui.PlayStoreVersionFetcher.isNewerVersion(realInstalledVersionName, scraped)) {
                        scraped
                    } else {
                        "v$targetVersionCode"
                    }
                }
            } catch (e: Exception) {
                // Play Core unavailable or unreleased in testing
            }

            // Strategy B: Play Store Web Metadata
            if (!isUpdateFound) {
                val scrapedVersion = com.manavahana.ui.PlayStoreVersionFetcher.fetchVersion(packageName)
                if (!scrapedVersion.isNullOrBlank() && com.manavahana.ui.PlayStoreVersionFetcher.isNewerVersion(realInstalledVersionName, scrapedVersion)) {
                    isUpdateFound = true
                    targetVersionName = scrapedVersion
                    targetVersionCode = installedVersionCode + 1
                }
            }

            if (isUpdateFound && targetVersionName.isNotBlank()) {
                val prefs = applicationContext.getSharedPreferences("app_update_prefs", Context.MODE_PRIVATE)
                val lastNotifiedName = prefs.getString("last_notified_version_name", "")
                val lastNotifiedCode = prefs.getInt("last_notified_version_code", -1)

                val alreadyNotified = (lastNotifiedCode == targetVersionCode && targetVersionCode > 0) || (lastNotifiedName == targetVersionName)
                if (!alreadyNotified) {
                    val posted = sendUpdateNotification(targetVersionName)
                    if (posted) {
                        prefs.edit()
                            .putString("last_notified_version_name", targetVersionName)
                            .putInt("last_notified_version_code", targetVersionCode)
                            .apply()
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Keep home screen widgets updated in the background
        try {
            com.manavahana.widget.FuelWidgetUpdater.updateAllWidgetsSuspend(applicationContext)
        } catch (e: Exception) {
            e.printStackTrace()
        }

        return Result.success()
    }

    private suspend fun sendUpdateNotification(version: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    applicationContext,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                return false
            }
        }

        val app = applicationContext as? ManaVahanaApplication
        val rawLang = app?.userPreferencesRepository?.selectedLanguage?.firstOrNull()
        val langCode = resolveLanguageCode(rawLang)

        val title = com.manavahana.ui.Localizer.get("update_available_title", langCode)
        val template = com.manavahana.ui.Localizer.get("update_available_desc", langCode)
        val desc = template.replace("%1\$s", version)
        val actionTitle = com.manavahana.ui.Localizer.get("update_now", langCode)

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            7895,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val storeIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=${applicationContext.packageName}")).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        val storePendingIntent = PendingIntent.getActivity(
            applicationContext,
            7896,
            storeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "app_update_channel"
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId,
                "ManaVahana App Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for available software and system updates"
                enableLights(true)
                enableVibration(true)
                setShowBadge(true)
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
            notificationManager.createNotificationChannel(channel)
        }

        val largeIconBitmap = try {
            android.graphics.BitmapFactory.decodeResource(applicationContext.resources, com.manavahana.R.mipmap.ic_launcher)
        } catch (e: Exception) {
            null
        }

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .apply {
                largeIconBitmap?.let { setLargeIcon(it) }
            }
            .setContentTitle(title)
            .setContentText(desc)
            .setStyle(NotificationCompat.BigTextStyle().bigText(desc))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.stat_sys_download, actionTitle, storePendingIntent)
            .setAutoCancel(true)
            .build()

        return try {
            notificationManager.notify(7895, notification)
            true
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    private fun sendNotification(id: Int, title: String, message: String) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (androidx.core.content.ContextCompat.checkSelfPermission(
                    applicationContext,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
        }

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, "manavahana_reminders")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        val notificationManager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        try {
            notificationManager.notify(id, notification)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }
}
