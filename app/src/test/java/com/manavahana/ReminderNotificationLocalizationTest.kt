package com.manavahana

import com.manavahana.worker.ReminderWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderNotificationLocalizationTest {

    private val teluguRange = '\u0C00'..'\u0C7F'
    private val devanagariRange = '\u0900'..'\u097F'

    private fun containsTelugu(text: String): Boolean = text.any { it in teluguRange }
    private fun containsDevanagari(text: String): Boolean = text.any { it in devanagariRange }

    @Test
    fun englishAndUnsetLanguage_neverContainsTeluguCharacters() {
        val sampleDate = 1_795_500_000_000L

        listOf(null, "", "en", "fr").forEach { lang ->
            val directed = listOf("7_days_before", "1_day_before", "exact_day").map { alertType ->
                ReminderWorker.buildDirectedDocumentAlertContent(
                    docType = "Insurance",
                    docTitle = "Policy 2026",
                    expiryDate = sampleDate,
                    alertType = alertType,
                    langCode = lang
                )
            }
            val reminderDue = ReminderWorker.buildReminderNotificationContent(
                title = "Creta - Insurance Renewal",
                description = "Insurance is expiring. Renew with insurance provider.",
                reminderDate = sampleDate,
                isOverdue = false,
                langCode = lang
            )
            val reminderOverdue = ReminderWorker.buildReminderNotificationContent(
                title = "Next Service Due",
                description = "",
                reminderDate = sampleDate,
                isOverdue = true,
                langCode = lang
            )
            val vehInsDue = ReminderWorker.buildVehicleInsuranceNotificationContent("Swift", sampleDate, isOverdue = false, langCode = lang)
            val vehInsExp = ReminderWorker.buildVehicleInsuranceNotificationContent("Swift", sampleDate, isOverdue = true, langCode = lang)
            val vehPucDue = ReminderWorker.buildVehiclePollutionNotificationContent("Activa", sampleDate, isOverdue = false, langCode = lang)
            val vehPucExp = ReminderWorker.buildVehiclePollutionNotificationContent("Activa", sampleDate, isOverdue = true, langCode = lang)
            val vaultDue = ReminderWorker.buildVaultDocumentNotificationContent("Pollution Certificate", "PUC 2026", sampleDate, isOverdue = false, langCode = lang)
            val vaultExp = ReminderWorker.buildVaultDocumentNotificationContent("RC", "Smart Card", sampleDate, isOverdue = true, langCode = lang)

            val allContents = directed + listOf(
                reminderDue, reminderOverdue, vehInsDue, vehInsExp, vehPucDue, vehPucExp, vaultDue, vaultExp
            )
            for (content in allContents) {
                assertFalse("Unexpected Telugu in English title for lang=$lang: ${content.title}", containsTelugu(content.title))
                assertFalse("Unexpected Telugu in English message for lang=$lang: ${content.message}", containsTelugu(content.message))
                assertFalse("Unexpected Hindi in English title for lang=$lang: ${content.title}", containsDevanagari(content.title))
                assertFalse("Unexpected Hindi in English message for lang=$lang: ${content.message}", containsDevanagari(content.message))
            }

            assertTrue(vehInsDue.title.contains("Insurance (Due Soon)"))
            assertTrue(vehPucExp.title.contains("Pollution Certificate (Expired)"))
            assertTrue(reminderDue.title.contains("(Due Soon)"))
            assertTrue(reminderOverdue.title.contains("(Overdue)"))
        }
    }

    @Test
    fun teluguLanguage_producesLocalizedTeluguNotifications() {
        val sampleDate = 1_795_500_000_000L

        val directed = ReminderWorker.buildDirectedDocumentAlertContent(
            docType = "Insurance",
            docTitle = "Policy 2026",
            expiryDate = sampleDate,
            alertType = "7_days_before",
            langCode = "te"
        )
        assertTrue(containsTelugu(directed.title))
        assertTrue(containsTelugu(directed.message))

        val reminder = ReminderWorker.buildReminderNotificationContent(
            title = "Creta - Insurance Renewal",
            description = "Insurance is expiring. Renew with insurance provider.",
            reminderDate = sampleDate,
            isOverdue = false,
            langCode = "te"
        )
        assertTrue(reminder.title.contains("ఇన్సూరెన్స్ రెన్యువల్"))
        assertTrue(containsTelugu(reminder.message))

        val vehIns = ReminderWorker.buildVehicleInsuranceNotificationContent("Swift", sampleDate, isOverdue = true, langCode = "te")
        assertTrue(vehIns.title.contains("ఇన్సూరెన్స్"))
        assertTrue(vehIns.message.contains("రిన్యూ"))

        val vehPuc = ReminderWorker.buildVehiclePollutionNotificationContent("Activa", sampleDate, isOverdue = false, langCode = "te")
        assertTrue(vehPuc.title.contains("పొల్యూషన్ సర్టిఫికేట్"))
        assertTrue(containsTelugu(vehPuc.message))
    }

    @Test
    fun hindiLanguage_producesLocalizedHindiWithoutTeluguLeakage() {
        val sampleDate = 1_795_500_000_000L

        val directed = ReminderWorker.buildDirectedDocumentAlertContent(
            docType = "Pollution Certificate",
            docTitle = "PUC 2026",
            expiryDate = sampleDate,
            alertType = "1_day_before",
            langCode = "hi"
        )
        assertTrue(containsDevanagari(directed.title))
        assertTrue(containsDevanagari(directed.message))
        assertFalse(containsTelugu(directed.title))
        assertFalse(containsTelugu(directed.message))

        val reminder = ReminderWorker.buildReminderNotificationContent(
            title = "Next Service Due",
            description = "Upcoming scheduled service. Logged from previous service notes.",
            reminderDate = sampleDate,
            isOverdue = false,
            langCode = "hi"
        )
        assertEquals("ManaVahana: अगली सर्विस देय (आगामी)", reminder.title)
        assertTrue(containsDevanagari(reminder.message))
        assertFalse(containsTelugu(reminder.title))

        val vehIns = ReminderWorker.buildVehicleInsuranceNotificationContent("Creta", sampleDate, isOverdue = false, langCode = "hi")
        assertTrue(vehIns.title.contains("बीमा"))
        assertTrue(containsDevanagari(vehIns.message))
        assertFalse(containsTelugu(vehIns.message))

        val vehPuc = ReminderWorker.buildVehiclePollutionNotificationContent("Creta", sampleDate, isOverdue = true, langCode = "hi")
        assertTrue(vehPuc.title.contains("प्रदूषण प्रमाणपत्र"))
        assertTrue(containsDevanagari(vehPuc.message))
        assertFalse(containsTelugu(vehPuc.message))

        val vault = ReminderWorker.buildVaultDocumentNotificationContent("Insurance", "HDFC Policy", sampleDate, isOverdue = false, langCode = "hi")
        assertTrue(vault.title.contains("बीमा"))
        assertTrue(containsDevanagari(vault.message))
        assertFalse(containsTelugu(vault.message))
    }
}
