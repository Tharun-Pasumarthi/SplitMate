package com.splitmate.app.data.integration

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.io.File
import java.io.FileOutputStream

object UpiQrCodeHelper {

    fun generateQrBitmap(
        upiLink: String,
        sizePx: Int = 640
    ): Bitmap {
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 2,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(upiLink, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        val dark = Color.rgb(17, 24, 39)
        val light = Color.WHITE
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (matrix[x, y]) dark else light
            }
        }
        return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
    }

    fun generateShareableQrCardBitmap(
        upiLink: String,
        payeeName: String,
        payeeUpiId: String,
        amountFormatted: String,
        expenseLabel: String
    ): Bitmap {
        val qrSize = 620
        val qrBitmap = generateQrBitmap(upiLink = upiLink, sizePx = qrSize)
        val width = 760
        val height = 940
        val card = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(card)
        canvas.drawColor(Color.WHITE)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(17, 24, 39)
            textSize = 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val amountPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(15, 118, 110)
            textSize = 44f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(75, 85, 99)
            textSize = 28f
            textAlign = Paint.Align.CENTER
        }

        val cx = width / 2f
        canvas.drawText("Pay ${payeeName.trim().ifEmpty { "SplitMate" }}", cx, 64f, titlePaint)
        canvas.drawText(amountFormatted, cx, 120f, amountPaint)
        canvas.drawText(expenseLabel.take(40), cx, 164f, subtitlePaint)

        val qrLeft = (width - qrSize) / 2f
        canvas.drawBitmap(qrBitmap, qrLeft, 190f, null)

        canvas.drawText("UPI ID: $payeeUpiId", cx, 855f, titlePaint.apply { textSize = 28f })
        canvas.drawText("Scan with PhonePe · GPay · Paytm · BHIM", cx, 900f, subtitlePaint.apply { textSize = 24f })

        return card
    }

    private fun writeQrPngToCache(context: Context, qrBitmap: Bitmap): android.net.Uri {
        val dir = File(context.cacheDir, "qr_codes").apply { mkdirs() }
        dir.listFiles()?.forEach { oldFile ->
            if (oldFile.name.startsWith("splitmate_upi_qr")) {
                oldFile.delete()
            }
        }
        val file = File(dir, "splitmate_upi_qr_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { out ->
            qrBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun shareQrToWhatsApp(
        context: Context,
        qrBitmap: Bitmap,
        captionText: String,
        phoneNumber: String = ""
    ): WhatsAppLaunchResult {
        val uri = writeQrPngToCache(context, qrBitmap)

        val pm = context.packageManager
        val whatsappPackage = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            try {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                true
            } catch (_: Exception) {
                try {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                    true
                } catch (_: Exception) {
                    false
                }
            }
        } ?: return WhatsAppLaunchResult.WhatsAppNotAvailable

        val normalizedDigits = WhatsAppHelper.normalizePhoneForWhatsApp(phoneNumber)

        val shareIntent = buildWhatsAppShareIntent(
            uri = uri,
            captionText = captionText,
            normalizedPhoneDigits = normalizedDigits,
            whatsappPackage = whatsappPackage
        )

        runCatching {
            context.grantUriPermission(
                whatsappPackage,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }

        return try {
            context.startActivity(shareIntent)
            WhatsAppLaunchResult.Launched
        } catch (_: ActivityNotFoundException) {
            WhatsAppLaunchResult.WhatsAppNotAvailable
        } catch (_: Exception) {
            try {
                val fallbackIntent = buildWhatsAppShareIntent(
                    uri = uri,
                    captionText = captionText,
                    normalizedPhoneDigits = null,
                    whatsappPackage = null
                )
                context.startActivity(
                    Intent.createChooser(fallbackIntent, "Share UPI QR via").apply {
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                )
                WhatsAppLaunchResult.Launched
            } catch (_: Exception) {
                WhatsAppLaunchResult.WhatsAppNotAvailable
            }
        }
    }

    fun shareQrViaChooser(
        context: Context,
        qrBitmap: Bitmap,
        captionText: String
    ): Boolean {
        val uri = writeQrPngToCache(context, qrBitmap)
        val shareIntent = buildWhatsAppShareIntent(
            uri = uri,
            captionText = captionText,
            normalizedPhoneDigits = null,
            whatsappPackage = null
        )
        return try {
            context.startActivity(
                Intent.createChooser(shareIntent, "Share UPI QR via").apply {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareQrOnWhatsApp(
        context: Context,
        qrBitmap: Bitmap,
        captionText: String,
        phoneNumber: String = ""
    ): Boolean {
        return shareQrToWhatsApp(
            context = context,
            qrBitmap = qrBitmap,
            captionText = captionText,
            phoneNumber = phoneNumber
        ) == WhatsAppLaunchResult.Launched
    }

    fun buildWhatsAppShareIntent(
        uri: android.net.Uri,
        captionText: String,
        normalizedPhoneDigits: String?,
        whatsappPackage: String?
    ): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, captionText)
            clipData = ClipData.newRawUri("UPI QR Code", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (whatsappPackage != null) {
                setPackage(whatsappPackage)
                if (!normalizedPhoneDigits.isNullOrBlank()) {
                    putExtra("jid", "$normalizedPhoneDigits@s.whatsapp.net")
                }
            }
        }
    }
}
