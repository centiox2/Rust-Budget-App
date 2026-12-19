package com.centiox.verdant

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Receipt photos, downscaled and encrypted with a key that never leaves Android Keystore. */
class ReceiptStore(private val app: Application) {
    private val dir = File(app.filesDir, "receipts").apply { mkdirs() }
    private val magic = byteArrayOf(0x56, 0x52, 0x43, 0x31) // VRC1

    @Volatile private var cachedKey: SecretKey? = null

    private fun key(): SecretKey = cachedKey ?: loadKey().also { cachedKey = it }

    private fun loadKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("verdant.receipts.v1", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
            .apply {
                init(
                    KeyGenParameterSpec.Builder("verdant.receipts.v1", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build()
                )
            }
            .generateKey()
    }

    /** Copies the picked image, shrinks it to at most 1600 px and stores it encrypted. */
    suspend fun save(uri: Uri): String =
        withContext(Dispatchers.IO) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
            val bitmap =
                app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
                    ?: error("Could not read that photo.")
            val scale = 1600f / maxOf(bitmap.width, bitmap.height)
            val sized = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
            val jpeg = ByteArrayOutputStream().also { sized.compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()
            val id = newId()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()); updateAAD(magic) }
            val file = AtomicFile(File(dir, "$id.vrc"))
            val out = file.startWrite()
            try {
                out.write(magic + cipher.iv + cipher.doFinal(jpeg))
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
            id
        }

    suspend fun load(id: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val file = File(dir, "$id.vrc")
            if (!Regex("[a-z0-9]{8,64}").matches(id) || !file.exists()) return@withContext null
            val bytes = file.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(4, 16)))
                updateAAD(magic)
            }
            cipher.doFinal(bytes.copyOfRange(16, bytes.size))
        }

    fun delete(id: String) {
        if (Regex("[a-z0-9]{8,64}").matches(id)) File(dir, "$id.vrc").delete()
    }
}

/** Draws a clean, printable A4 statement. */
object PdfStatement {
    fun render(doc: StatementDoc): ByteArray {
        val pdf = PdfDocument()
        val width = 595
        val height = 842
        val margin = 40f
        val title = Paint().apply { textSize = 20f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); color = 0xFF101512.toInt(); isAntiAlias = true }
        val body = Paint().apply { textSize = 9.5f; color = 0xFF101512.toInt(); isAntiAlias = true }
        val muted = Paint(body).apply { color = 0xFF5B655F.toInt() }
        val bold = Paint(body).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
        val accent = Paint().apply { color = 0xFF1F8F5A.toInt() }
        val rule = Paint().apply { color = 0xFFE3E6E1.toInt(); strokeWidth = 0.8f }
        val right = Paint(body).apply { textAlign = Paint.Align.RIGHT }
        val rightBold = Paint(bold).apply { textAlign = Paint.Align.RIGHT }
        val columns = floatArrayOf(margin, margin + 62f, 355f, 425f, 490f, width - margin)
        var pageNumber = 0
        lateinit var page: PdfDocument.Page
        lateinit var canvas: Canvas
        var y = 0f
        fun money(v: Long) = if (v == 0L) "" else money(v, doc.currency)
        fun header() {
            canvas.drawText("Date", columns[0], y, bold)
            canvas.drawText("Description", columns[1], y, bold)
            canvas.drawText("In", columns[3], y, rightBold)
            canvas.drawText("Out", columns[4], y, rightBold)
            canvas.drawText(if (doc.opening != null) "Balance" else "Fee", columns[5], y, rightBold)
            y += 6f
            canvas.drawLine(margin, y, width - margin, y, rule)
            y += 14f
        }
        fun newPage() {
            if (pageNumber > 0) pdf.finishPage(page)
            pageNumber++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, pageNumber).create())
            canvas = page.canvas
            canvas.drawRect(0f, 0f, width.toFloat(), 6f, accent)
            y = margin + 10f
            if (pageNumber == 1) {
                canvas.drawText(doc.title, margin, y + 8f, title)
                y += 28f
                canvas.drawText("${doc.owner} · ${doc.period} · ${doc.currency}", margin, y, muted)
                y += 26f
                val boxes = listOfNotNull(
                    doc.opening?.let { "Opening" to money(it, doc.currency) },
                    "Money in" to money(doc.totalIn, doc.currency),
                    "Money out" to money(doc.totalOut, doc.currency),
                    "Fees" to money(doc.totalFees, doc.currency),
                    doc.closing?.let { "Closing" to money(it, doc.currency) },
                )
                val boxWidth = (width - 2 * margin - (boxes.size - 1) * 8f) / boxes.size
                boxes.forEachIndexed { i, (label, value) ->
                    val x = margin + i * (boxWidth + 8f)
                    canvas.drawRoundRect(x, y, x + boxWidth, y + 42f, 8f, 8f, Paint().apply { color = 0xFFF1F3EF.toInt() })
                    canvas.drawText(label, x + 8f, y + 16f, muted)
                    canvas.drawText(value, x + 8f, y + 32f, bold)
                }
                y += 66f
            } else {
                canvas.drawText("${doc.title} · ${doc.period} (continued)", margin, y, muted)
                y += 22f
            }
            header()
        }
        newPage()
        doc.rows.forEach { row ->
            if (y > height - margin - 30f) newPage()
            canvas.drawText(friendlyDate(row.date).substringBeforeLast(' '), columns[0], y, body)
            canvas.drawText(row.description.take(48), columns[1], y, body)
            canvas.drawText(money(row.moneyIn), columns[3], y, right)
            canvas.drawText(money(row.moneyOut), columns[4], y, right)
            canvas.drawText(if (doc.opening != null) row.balance?.let { money(it, doc.currency) }.orEmpty() else money(row.fee), columns[5], y, right)
            y += 11f
            val detail = row.detail + if (row.fee > 0 && doc.opening != null) " · fee ${money(row.fee, doc.currency)}" else ""
            canvas.drawText(detail.take(70), columns[1], y, muted)
            y += 6f
            canvas.drawLine(margin, y, width - margin, y, rule)
            y += 13f
        }
        if (doc.rows.isEmpty()) canvas.drawText("No transactions in this period.", margin, y, muted)
        canvas.drawText("Generated by Verdant Budget on ${friendlyDate(doc.generated)}. Not an official bank or Safaricom statement.", margin, height - 24f, muted)
        pdf.finishPage(page)
        return ByteArrayOutputStream().also { pdf.writeTo(it); pdf.close() }.toByteArray()
    }
}

/** Extracts text from an M-Pesa statement PDF (optionally password-protected) or reads CSV/text. */
object StatementReader {
    class PasswordNeeded : Exception("This statement is password-protected.")

    suspend fun read(app: Application, uri: Uri, password: String?): String =
        withContext(Dispatchers.IO) {
            val type = app.contentResolver.getType(uri).orEmpty()
            val bytes =
                app.contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= 25_000_000) { "That file is too large." }
                        out.write(buffer, 0, n)
                    }
                    out.toByteArray()
                } ?: error("Could not open that file.")
            val isPdf = type == "application/pdf" || (bytes.size > 4 && String(bytes, 0, 4, Charsets.US_ASCII) == "%PDF")
            if (!isPdf) return@withContext String(bytes, Charsets.UTF_8)
            PDFBoxResourceLoader.init(app)
            val document =
                try {
                    if (password.isNullOrEmpty()) PDDocument.load(bytes) else PDDocument.load(bytes, password)
                } catch (e: InvalidPasswordException) {
                    throw PasswordNeeded()
                }
            document.use { PDFTextStripper().apply { sortByPosition = true }.getText(it) }
        }
}
