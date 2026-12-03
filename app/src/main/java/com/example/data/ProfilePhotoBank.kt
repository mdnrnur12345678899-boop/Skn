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
import com.example.R
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.sin

enum class PpCategory(val label: String, val totalCount: Int, val prefKey: String) {
    MALE("Male", 667, "pp_idx_male_v1"),
    FEMALE("Female", 667, "pp_idx_female_v1"),
    NATURE("Nature", 666, "pp_idx_nature_v1");

    companion object {
        const val TOTAL_BUILTIN_PHOTOS: Int = 2000
    }
}

object ProfilePhotoBank {

    private const val PREF_PP = "RcAutoPpBankPrefs"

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

    fun currentIndex(context: Context, category: PpCategory): Int {
        val sp = context.getSharedPreferences(PREF_PP, Context.MODE_PRIVATE)
        return sp.getInt(category.prefKey, 0).mod(category.totalCount)
    }

    fun advanceAndGetIndex(context: Context, category: PpCategory): Int {
        val sp = context.getSharedPreferences(PREF_PP, Context.MODE_PRIVATE)
        val idx = sp.getInt(category.prefKey, 0).mod(category.totalCount)
        val next = (idx + 1) % category.totalCount
        sp.edit().putInt(category.prefKey, next).apply()
        return idx
    }

    fun randomizeAllIndices(context: Context): Map<PpCategory, Int> {
        val sp = context.getSharedPreferences(PREF_PP, Context.MODE_PRIVATE)
        val editor = sp.edit()
        val result = mutableMapOf<PpCategory, Int>()
        PpCategory.entries.forEach { cat ->
            val idx = (0 until cat.totalCount).random()
            editor.putInt(cat.prefKey, idx)
            result[cat] = idx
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
        val quality = 84 + (normalized % 8)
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

        val seed = (category.ordinal + 1) * 1337 + index * 31
        val fracA = ((seed * 73) % 1000) / 1000f
        val fracB = ((seed * 197) % 1000) / 1000f
        val fracC = ((seed * 313) % 1000) / 1000f

        val srcW = src.width.toFloat()
        val srcH = src.height.toFloat()
        val srcRect = if (category == PpCategory.NATURE) {
            val cropRatio = 0.56f + fracA * 0.34f
            val cropH = (srcH * cropRatio).toInt().coerceAtLeast(16)
            val cropW = cropH.coerceAtMost(src.width)
            val maxLeft = (src.width - cropW).coerceAtLeast(0)
            val panProgress = index.toFloat() / (category.totalCount - 1).coerceAtLeast(1)
            val jitter = (fracB - 0.5f) * 0.12f
            val left = ((panProgress + jitter).coerceIn(0f, 1f) * maxLeft).toInt()
            val maxTop = (src.height - cropH).coerceAtLeast(0)
            val top = (fracC * maxTop * 0.6f).toInt()
            Rect(left, top, (left + cropW).coerceAtMost(src.width), (top + cropH).coerceAtMost(src.height))
        } else {
            val minDim = minOf(srcW, srcH)
            val zoom = 0.78f + fracA * 0.22f
            val cropSize = (minDim * zoom).toInt().coerceAtLeast(16)
            val maxX = (src.width - cropSize).coerceAtLeast(0)
            val maxY = (src.height - cropSize).coerceAtLeast(0)
            val left = (maxX * (0.25f + fracB * 0.5f)).toInt()
            val top = (maxY * (0.15f + fracC * 0.45f)).toInt()
            Rect(left, top, (left + cropSize).coerceAtMost(src.width), (top + cropSize).coerceAtMost(src.height))
        }

        val cm = ColorMatrix()
        val sat = 0.90f + ((index % 9) * 0.03f)
        cm.setSaturation(sat)

        val brightnessShift = ((index % 7) - 3) * 4.5f
        val warmShift = ((index % 5) - 2) * 3.5f
        val contrast = 0.96f + ((index % 6) * 0.02f)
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
        if ((index % 2) == 1) {
            canvas.scale(-1f, 1f, targetSize / 2f, targetSize / 2f)
        }
        val destRect = RectF(0f, 0f, targetSize.toFloat(), targetSize.toFloat())
        canvas.drawBitmap(src, srcRect, destRect, paint)
        canvas.restore()

        val angle = (index % 360) * Math.PI / 180.0
        val centerX = targetSize * (0.5f + 0.18f * cos(angle).toFloat())
        val centerY = targetSize * (0.5f + 0.18f * sin(angle).toFloat())
        val overlayAlpha = 14 + (index % 18)
        val lightColor = if (index % 3 == 0) {
            android.graphics.Color.argb(overlayAlpha, 255, 224, 178)
        } else if (index % 3 == 1) {
            android.graphics.Color.argb(overlayAlpha, 186, 230, 253)
        } else {
            android.graphics.Color.argb(overlayAlpha, 254, 215, 226)
        }
        val shader = RadialGradient(
            centerX,
            centerY,
            targetSize * 0.75f,
            intArrayOf(lightColor, android.graphics.Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawRect(destRect, lightPaint)

        val sigPaint = Paint().apply {
            color = android.graphics.Color.rgb(
                (seed * 17) and 0xFF,
                (seed * 43) and 0xFF,
                (seed * 89) and 0xFF
            )
        }
        canvas.drawPoint((index % targetSize).toFloat(), ((index * 7) % targetSize).toFloat(), sigPaint)

        if (src !== out) {
            src.recycle()
        }
        return out
    }
}
