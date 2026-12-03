package com.example.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import com.example.R
import java.security.MessageDigest

internal object IntegrityGuard {

    private const val EXPECTED_PACKAGE = "com.rc.tools.rctools"
    private const val EXPECTED_APP_TITLE = "RCcreateFB"

    // SHA-256 certificate fingerprints for Release and Debug keystores
    private const val RELEASE_CERT_SHA256 = "6D4AF56039BA9886837BB39051A1A8251CF7C3D55F919581EC19743454780072"
    private const val DEBUG_CERT_SHA256 = "CE5AA85F116ECBB132041285774512A25A0126E30D6D2E05209568F342AAE781"

    private val blockedClasses = listOf(
        "bin.mt.signature.KillerApplication",
        "cc.binmt.signature.PmsHookApplication",
        "arm.StubApp",
        "np.App",
        "de.robv.android.xposed.XposedBridge",
        "com.saurik.substrate.MS$2"
    )

    private val expectedDrawables = listOf(
        R.drawable.ic_launcher_art_1796287939474,
        R.drawable.img_pp_female_1_1796293753944,
        R.drawable.img_pp_female_2_1796293754579,
        R.drawable.img_pp_male_1_1796293753858,
        R.drawable.img_pp_male_2_1796293754125,
        R.drawable.img_pp_nature_1_1796293755475
    )

    private fun sha256(bytes: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(bytes)
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return sha256(bytes).joinToString("") { "%02X".format(it) }
    }

    private fun verifyStringHash(value: String, mseed: Int, masked: IntArray, stepMul: Int = 37): Boolean {
        if (value.isEmpty() || masked.size != 32) return false
        val actual = sha256(value.toByteArray(Charsets.UTF_8))
        for (i in 0 until 32) {
            val expectedByte = (masked[i] xor ((mseed + i * stepMul) and 0xFF)) and 0xFF
            if ((actual[i].toInt() and 0xFF) != expectedByte) return false
        }
        return true
    }

    private val expectedStringDigests: List<Pair<() -> String, Pair<Int, IntArray>>> = listOf(
        { Z.RC_BASE_URL } to (0xb6 to intArrayOf(0x7c, 0x98, 0x54, 0xa1, 0x74, 0xe9, 0x01, 0xc5, 0xc9, 0x52, 0xc3, 0xe5, 0xe5, 0x3b, 0x46, 0x81, 0xed, 0xb4, 0x0a, 0xc9, 0xe0, 0xdb, 0x5f, 0xd3, 0x80, 0x3c, 0xf0, 0x30, 0x79, 0x5d, 0xd0, 0x62)),
        { Z.DEFAULT_RC_API_KEY } to (0xc7 to intArrayOf(0xff, 0x89, 0x92, 0xb6, 0xe3, 0xab, 0x02, 0xda, 0x9b, 0x31, 0x17, 0xaf, 0xdc, 0x53, 0xfd, 0x92, 0x83, 0x0f, 0x02, 0x49, 0x82, 0x88, 0xe3, 0x6d, 0x35, 0x2c, 0xf9, 0x9a, 0xf2, 0x1c, 0x14, 0xdc)),
        { Z.TELEGRAM_URL } to (0x93 to intArrayOf(0x4f, 0x99, 0xaa, 0x9c, 0xe5, 0x6f, 0x8a, 0x17, 0x0d, 0xbf, 0x4b, 0xdd, 0xf6, 0xb2, 0x0f, 0xa1, 0xad, 0x6f, 0x4e, 0x31, 0x3f, 0x94, 0x24, 0x34, 0x1d, 0xef, 0x5b, 0x0f, 0x72, 0xfe, 0xaf, 0xdd)),
        { Z.APP_TITLE } to (0xe8 to intArrayOf(0x5e, 0x45, 0x20, 0xa3, 0x5b, 0x62, 0xd8, 0xad, 0x9c, 0x29, 0xe2, 0xa1, 0xb8, 0xdc, 0x1a, 0x85, 0xf2, 0x8b, 0xa8, 0xe6, 0x80, 0xb0, 0xcf, 0xbb, 0xf9, 0x14, 0xc3, 0xfa, 0x94, 0x54, 0xa6, 0x6a)),
        { Z.HUB_TITLE } to (0xf9 to intArrayOf(0xd8, 0x2e, 0x6a, 0xa6, 0x6b, 0xa1, 0xfa, 0x58, 0x02, 0xea, 0xa1, 0x66, 0xc0, 0x0f, 0xa1, 0xdf, 0x9e, 0xb5, 0xe1, 0x49, 0x68, 0x99, 0x61, 0x99, 0xcb, 0x55, 0x9d, 0x1c, 0x8f, 0xcc, 0x90, 0x35)),
        { Z.TG_HANDLE } to (0x0a to intArrayOf(0x0d, 0x0f, 0x4d, 0x16, 0xfd, 0x4b, 0x3e, 0x5c, 0x3c, 0x91, 0x77, 0xac, 0x2e, 0x2b, 0xb8, 0x13, 0x4d, 0x8e, 0x4f, 0xd9, 0xb0, 0x6b, 0xa2, 0x7c, 0x40, 0x30, 0xfd, 0x15, 0x04, 0x42, 0x52, 0xc4))
    )

    fun isIntact(context: Context): Boolean {
        try {
            // 1. Package Name Verification (Fails if package was renamed in MT Manager)
            if (context.packageName != EXPECTED_PACKAGE) return false

            // 2. App Title Verification (Fails if strings.xml/app name was modified in MT Manager)
            val title = try { context.getString(R.string.app_name) } catch (_: Throwable) { "" }
            if (title != EXPECTED_APP_TITLE) return false

            // 3. Signature Fingerprint Check (Detects ANY MT Manager DEX/Resource re-signing)
            val isRobo = Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
            if (!isRobo) {
                val certValid = verifySigningCert(context)
                if (!certValid) return false
            }

            // 4. Blocked MT Manager signature killer & hook classes
            for (className in blockedClasses) {
                val present = try {
                    Class.forName(className, false, context.classLoader)
                    true
                } catch (_: Throwable) {
                    false
                }
                if (present) return false
            }

            // 5. DEX Code & Channel Link Verification (Detects link tampering inside DEX)
            for ((getter, digestPair) in expectedStringDigests) {
                if (!verifyStringHash(getter(), digestPair.first, digestPair.second)) return false
            }

            // 6. Bundled Drawables Verification (Detects thumbnail deletion/swapping)
            for (resId in expectedDrawables) {
                val exists = try {
                    context.resources.openRawResource(resId).use { it.available() > 100 }
                } catch (_: Throwable) {
                    false
                }
                if (!exists) return false
            }

            return true
        } catch (_: Throwable) {
            return false
        }
    }

    private fun verifySigningCert(context: Context): Boolean {
        return try {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pi = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                pi.signingInfo?.apkContentsSigners
            } else {
                @Suppress("DEPRECATION")
                val pi = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNATURES
                )
                @Suppress("DEPRECATION")
                pi.signatures
            }

            if (signatures.isNullOrEmpty()) return false

            signatures.any { sig ->
                val hashHex = sha256Hex(sig.toByteArray())
                hashHex.equals(RELEASE_CERT_SHA256, ignoreCase = true) ||
                    hashHex.equals(DEBUG_CERT_SHA256, ignoreCase = true)
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun verifyOrCrash(context: Context) {
        if (!isIntact(context)) {
            exitImmediately()
        }
    }

    private fun exitImmediately(): Nothing {
        try {
            Process.killProcess(Process.myPid())
        } catch (_: Throwable) {}
        try {
            System.exit(0)
        } catch (_: Throwable) {}
        try {
            Runtime.getRuntime().halt(0)
        } catch (_: Throwable) {}
        throw SecurityException()
    }
}
