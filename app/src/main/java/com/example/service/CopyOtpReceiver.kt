package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.OtpManager
import com.example.data.copyToClipboard

class CopyOtpReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val code = intent?.getStringExtra(EXTRA_OTP_CODE)?.trim() ?: return
        if (code.isNotEmpty()) {
            copyToClipboard(context, "OTP_CODE", code, showToast = true)
            OtpManager.consumePendingAutoCopyOtp(context)
        }
    }

    companion object {
        const val EXTRA_OTP_CODE = "extra_otp_code"
    }
}
