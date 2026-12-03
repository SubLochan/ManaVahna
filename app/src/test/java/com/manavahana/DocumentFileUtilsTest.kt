package com.manavahana

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.manavahana.ui.screens.DocumentFileUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DocumentFileUtilsTest {

    @Test
    fun isRealDocumentPath_rejectsNullBlankAndLegacyMockPlaceholder() {
        assertFalse(DocumentFileUtils.isRealDocumentPath(null))
        assertFalse(DocumentFileUtils.isRealDocumentPath(""))
        assertFalse(DocumentFileUtils.isRealDocumentPath("   "))
        assertFalse(DocumentFileUtils.isRealDocumentPath("content://media/external_mock_path.pdf"))
        assertTrue(DocumentFileUtils.isRealDocumentPath("file:///data/user/0/com.manavahana/files/doc_1.pdf"))
        assertTrue(DocumentFileUtils.isRealDocumentPath("content://media/external/images/media/42"))
    }

    @Test
    fun resolveLocalFileAndShareableUri_handlesInternalFilesAndMagicBytes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val pdfFile = File(context.filesDir, "test_policy_noext").apply {
            writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x2D, 0x31, 0x2E, 0x34)) // %PDF-1.4
        }
        val jpegFile = File(context.filesDir, "test_rc_scan.dat").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()))
        }

        try {
            val resolvedPdf = DocumentFileUtils.resolveLocalFile(context, "file://${pdfFile.absolutePath}")
            assertNotNull(resolvedPdf)
            assertEquals("application/pdf", DocumentFileUtils.detectMimeType(context, "file://${pdfFile.absolutePath}"))

            val resolvedByName = DocumentFileUtils.resolveLocalFile(context, "/old/device/path/test_rc_scan.dat")
            assertNotNull(resolvedByName)
            assertEquals("image/jpeg", DocumentFileUtils.detectMimeType(context, "/old/device/path/test_rc_scan.dat"))

            val shareUri = DocumentFileUtils.getShareableUri(context, "file://${pdfFile.absolutePath}")
            assertNotNull(shareUri)
            assertEquals("content", shareUri?.scheme)

            assertNull(DocumentFileUtils.getShareableUri(context, "content://media/external_mock_path.pdf"))
        } finally {
            pdfFile.delete()
            jpegFile.delete()
        }
    }
}
