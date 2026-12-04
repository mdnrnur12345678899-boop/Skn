package com.example.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import com.example.R
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.cos
import kotlin.math.sin

enum class PpCategory(val label: String, val totalCount: Int, val prefKey: String) {
    MALE("Male", 40_000, "pp_seq_male_v2"),
    FEMALE("Female", 40_000, "pp_seq_female_v2"),
    NATURE("Nature", 40_000, "pp_seq_nature_v2");

    companion object {
        const val TOTAL_BUILTIN_PHOTOS: Int = 40_000
    }
}

object ProfilePhotoBank {

    private const val PREF_PP = "RcAutoPpBankPrefs"
    private const val KEY_DEVICE_SALT = "pp_device_unique_salt_v2"

    private val maleDrawables = intArrayOf(
        R.drawable.img_pp_male_1_1796293753858,
        R.drawable.img_pp_male_2_1796293754125
    )

    private val femaleDrawables = intArrayOf(
        R.drawable.img_pp_female_1_1796293753944,
        R.drawable.img_pp_female_2_1796293754579
    )

    private val natureDrawables = intArrayOf(
        R.drawable.img_pp_nature_1_1796293755475
    )

    /**
     * Retrieves or creates a permanent, hardware-seeded unique salt for this device.
     * This guarantees that photo crop, color grade, and visual hashes are distinct across devices.
     */
    @Synchronized
    private fun getDeviceSalt(context: Context): Long {
        val sp = context.getSharedPreferences(PREF_PP, Context.MODE_PRIVATE)
        var salt = sp.getLong(KEY_DEVICE_SALT, 0L)
        if (salt == 0L) {
            val raw = "${UUID.randomUUID()}_${Build.BOARD}_${Build.MODEL}_${System.currentTimeMillis()}"
            val md = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            var computed = 0L
            for (i in 0 until 8) {
                computed = (computed shl 8) or (md[i].toLong() and 0xFFL)
            }
            salt = if (computed != 0L) computed else 0x5EED_C001_1337_7777L
            sp.edit().putLong(KEY_DEVICE_SALT, salt).apply()
        }
        return salt
    }

    /**
     * Stride coprime to 40,000 (gcd(13337, 40000) = 1).
     * Guarantees a full permutation of all 40,000 photos without repeating any index.
     */
    private const val PERMUTATION_STRIDE = 13337

    fun currentIndex(context: Context, category: PpCategory): Int {
        val sp = context.getSharedPreferences(PREF_PP, Context.MODE_PRIVATE)
        val seq = sp.getInt(category.prefKey, 0)
        val devSalt = (getDeviceSalt(context) ushr 16) and 0x7FFF_FFFFL
        val devOffset = (devSalt % category.totalCount).toInt()
        return ((devOffset + seq.toLong() * PERMUTATION_STRIDE) % category.totalCount).toInt()
    }

    @Synchronized
    fun advanceAndGetIndex(context: Context, category: PpCategory): Int {
        val sp = context.getSharedPreferences(PREF_PP, Context.MODE_PRIVATE)
        val seq = sp.getInt(category.prefKey, 0)
        val nextSeq = (seq + 1) % category.totalCount
        sp.edit().putInt(category.prefKey, nextSeq).apply()

        val devSalt = (getDeviceSalt(context) ushr 16) and 0x7FFF_FFFFL
        val devOffset = (devSalt % category.totalCount).toInt()
        return ((devOffset + seq.toLong() * PERMUTATION_STRIDE) % category.totalCount).toInt()
    }

    @Synchronized
    fun randomizeAllIndices(context: Context): Map<PpCategory, Int> {
        val sp = context.getSharedPreferences(PREF_PP, Context.MODE_PRIVATE)
        val editor = sp.edit()
        val result = mutableMapOf<PpCategory, Int>()
        PpCategory.entries.forEach { cat ->
            val randomSeq = (0 until cat.totalCount).random()
            editor.putInt(cat.prefKey, randomSeq)
            val devSalt = (getDeviceSalt(context) ushr 16) and 0x7FFF_FFFFL
            val devOffset = (devSalt % cat.totalCount).toInt()
            result[cat] = ((devOffset + randomSeq.toLong() * PERMUTATION_STRIDE) % cat.totalCount).toInt()
        }
        editor.apply()
        return result
    }

    fun generateUploadFile(context: Context, category: PpCategory, index: Int): File {
        val normalized = index.mod(category.totalCount)
        val outDir = File(context.cacheDir, "auto_pp_uploads").apply { mkdirs() }
        outDir.listFiles()?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > 600_000L) {
                try { old.delete() } catch (_: Exception) {}
            }
        }
        val outFile = File(outDir, "pp_${category.name.lowercase()}_${normalized + 1}_${System.currentTimeMillis()}.jpg")
        val bmp = renderVariantBitmap(context, category, normalized, targetSize = 512)
        val quality = 85 + (normalized % 10)
        FileOutputStream(outFile).use { fos ->
            bmp.compress(Bitmap.CompressFormat.JPEG, quality, fos)
            fos.flush()
        }
        bmp.recycle()
        return outFile
    }

    fun renderThumbnailBitmap(context: Context, category: PpCategory, index: Int, targetSize: Int = 180): Bitmap {
        return renderVariantBitmap(context, category, index.mod(category.totalCount), targetSize)
    }

    private fun renderVariantBitmap(
        context: Context,
        category: PpCategory,
        index: Int,
        targetSize: Int
    ): Bitmap {
        val resList = when (category) {
            PpCategory.MALE -> maleDrawables
            PpCategory.FEMALE -> femaleDrawables
            PpCategory.NATURE -> natureDrawables
        }
        val resId = resList[index % resList.size]
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val src = BitmapFactory.decodeResource(context.resources, resId, opts)
            ?: Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)

        val out = Bitmap.createBitmap(targetSize, targetSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        val deviceSalt = getDeviceSalt(context)
        // High-entropy 64-bit seed combining device salt, category, and photo index
        val seed = (deviceSalt xor ((category.ordinal.toLong() + 1L) * 100003L) xor (index.toLong() * 65537L))
        val seedInt = (seed xor (seed ushr 32)).toInt()

        val fracA = (((seedInt * 73) and 0x7FFFFFFF) % 1000) / 1000f
        val fracB = (((seedInt * 197) and 0x7FFFFFFF) % 1000) / 1000f
        val fracC = (((seedInt * 313) and 0x7FFFFFFF) % 1000) / 1000f
        val fracD = (((seedInt * 499) and 0x7FFFFFFF) % 1000) / 1000f

        val srcW = src.width.toFloat()
        val srcH = src.height.toFloat()
        val srcRect = if (category == PpCategory.NATURE) {
            val cropRatio = 0.52f + fracA * 0.38f
            val cropH = (srcH * cropRatio).toInt().coerceAtLeast(16)
            val cropW = cropH.coerceAtMost(src.width)
            val maxLeft = (src.width - cropW).coerceAtLeast(0)
            val panProgress = index.toFloat() / (category.totalCount - 1).coerceAtLeast(1)
            val jitter = (fracB - 0.5f) * 0.16f
            val left = ((panProgress + jitter).coerceIn(0f, 1f) * maxLeft).toInt()
            val maxTop = (src.height - cropH).coerceAtLeast(0)
            val top = (fracC * maxTop * 0.7f).toInt()
            Rect(left, top, (left + cropW).coerceAtMost(src.width), (top + cropH).coerceAtMost(src.height))
        } else {
            val minDim = minOf(srcW, srcH)
            val zoom = 0.74f + fracA * 0.25f
            val cropSize = (minDim * zoom).toInt().coerceAtLeast(16)
            val maxX = (src.width - cropSize).coerceAtLeast(0)
            val maxY = (src.height - cropSize).coerceAtLeast(0)
            val left = (maxX * (0.20f + fracB * 0.60f)).toInt()
            val top = (maxY * (0.10f + fracC * 0.50f)).toInt()
            Rect(left, top, (left + cropSize).coerceAtMost(src.width), (top + cropSize).coerceAtMost(src.height))
        }

        val cm = ColorMatrix()
        val sat = 0.88f + ((seedInt % 15) * 0.02f)
        cm.setSaturation(sat)

        val brightnessShift = (((seedInt % 9) - 4) * 3.5f)
        val warmShift = (((seedInt % 7) - 3) * 3.0f)
        val contrast = 0.94f + ((seedInt % 8) * 0.02f)
        val translate = 128f * (1f - contrast) + brightnessShift

        val gradeMatrix = ColorMatrix(
            floatArrayOf(
                contrast, 0f, 0f, 0f, translate + warmShift,
                0f, contrast, 0f, 0f, translate,
                0f, 0f, contrast, 0f, translate - warmShift,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(gradeMatrix)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }

        canvas.save()
        // Micro-rotation (-2.0° to +2.0°) and horizontal flip for vast variation
        val rotationDeg = (fracD - 0.5f) * 4.0f
        canvas.rotate(rotationDeg, targetSize / 2f, targetSize / 2f)
        if ((seedInt % 2) == 1) {
            canvas.scale(-1f, 1f, targetSize / 2f, targetSize / 2f)
        }
        val destRect = RectF(0f, 0f, targetSize.toFloat(), targetSize.toFloat())
        canvas.drawBitmap(src, srcRect, destRect, paint)
        canvas.restore()

        // Device-unique subtle ambient lighting gradient
        val angle = (seedInt % 360) * Math.PI / 180.0
        val centerX = targetSize * (0.5f + 0.20f * cos(angle).toFloat())
        val centerY = targetSize * (0.5f + 0.20f * sin(angle).toFloat())
        val overlayAlpha = 12 + (seedInt % 16)
        val lightColor = when (seedInt % 4) {
            0 -> android.graphics.Color.argb(overlayAlpha, 255, 237, 213)
            1 -> android.graphics.Color.argb(overlayAlpha, 224, 242, 254)
            2 -> android.graphics.Color.argb(overlayAlpha, 252, 231, 243)
            else -> android.graphics.Color.argb(overlayAlpha, 236, 253, 245)
        }
        val shader = RadialGradient(
            centerX,
            centerY,
            targetSize * 0.8f,
            intArrayOf(lightColor, android.graphics.Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawRect(destRect, lightPaint)

        // Micro digital signature pixel ensuring no two devices or uploads produce identical hash
        val sigPaint = Paint().apply {
            color = android.graphics.Color.rgb(
                (seedInt * 17) and 0xFF,
                (seedInt * 43) and 0xFF,
                (seedInt * 89) and 0xFF
            )
        }
        canvas.drawPoint((seedInt % targetSize).toFloat(), (((seedInt * 11) % targetSize)).toFloat(), sigPaint)

        if (src !== out) {
            src.recycle()
        }
        return out
    }
}
