package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.example.CopyOtpReceiver
import com.example.MainActivity
import com.example.data.OtpManager
import com.example.data.OtpPollStep
import com.example.data.RcApiClient
import com.example.data.copyToClipboard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.HttpURLConnection
import java.util.concurrent.atomic.AtomicLong

object BackgroundPollingEngine {

    private const val OTP_CHANNEL_ID = "otp_channel"
    const val EXTRA_OPEN_NOTICES = "extra_open_notices"

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val otpPollingToken = AtomicLong(0L)
    private var otpPollingJob: Job? = null

    @Volatile
    private var activeOtpConn: HttpURLConnection? = null
    private val processedOtpIds = HashSet<String>()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val otpChannel = NotificationChannel(
                OTP_CHANNEL_ID,
                "OTP Notifications",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Auto-received Facebook OTP alerts"
                enableVibration(true)
            }
            manager.createNotificationChannel(otpChannel)
        }
    }

    fun ensureNoticesPolling(context: Context) {
        // Background notice polling helper
    }

    fun fetchAndProcessNotices(context: Context) {
        // Notice fetching helper
    }

    fun startOtpPolling(context: Context, basePath: String, apiKey: String, targetNumber: String) {
        val appCtx = context.applicationContext
        stopOtpPolling()
        val cleanTarget = targetNumber.replace(Regex("[^0-9]"), "")
        if (cleanTarget.isEmpty()) return
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            OtpManager.publishLiveStatus(cleanTarget, "OTP: Set API Key", isFinished = true)
            return
        }

        ensureChannels(appCtx)
        val myToken = otpPollingToken.incrementAndGet()
        OtpManager.publishLiveStatus(cleanTarget, "OTP: Waiting...")

        otpPollingJob = engineScope.launch {
            while (isActive && otpPollingToken.get() == myToken) {
                val step = RcApiClient.pollOtpOnce(basePath, cleanKey, cleanTarget) { conn ->
                    activeOtpConn = conn
                }
                activeOtpConn = null

                if (otpPollingToken.get() != myToken) break

                when (step) {
                    is OtpPollStep.Received -> {
                        val otpId = "${cleanTarget}_${step.timeMs}"
                        val alreadyProcessed = synchronized(processedOtpIds) {
                            if (processedOtpIds.contains(otpId)) true
                            else {
                                processedOtpIds.add(otpId)
                                false
                            }
                        }
                        if (!alreadyProcessed) {
                            OtpManager.updateOtp(appCtx, cleanTarget, step.otp, step.message)
                            OtpManager.setPendingAutoCopyOtp(appCtx, step.otp)
                            OtpManager.publishLiveStatus(
                                number = cleanTarget,
                                statusText = "OTP: ${step.otp}",
                                otpCode = step.otp,
                                message = step.message,
                                isReceived = true,
                                isFinished = true
                            )
                            mainHandler.post {
                                copyToClipboard(appCtx, "OTP_CODE", step.otp, showToast = false)
                                showOtpNotification(appCtx, step.otp, step.message)
                            }
                            stopOtpPolling()
                            break
                        }
                    }
                    is OtpPollStep.FatalError -> {
                        OtpManager.publishLiveStatus(cleanTarget, "OTP: ${step.message}", isFinished = true)
                        break
                    }
                    is OtpPollStep.Expired -> {
                        OtpManager.publishLiveStatus(cleanTarget, "OTP: ${step.message}", isFinished = true)
                        break
                    }
                    is OtpPollStep.Waiting -> delay(250L)
                    is OtpPollStep.RetryDelay -> delay(1800L)
                }
            }
        }
    }

    fun stopOtpPolling() {
        otpPollingToken.incrementAndGet()
        otpPollingJob?.cancel()
        otpPollingJob = null
        val connToClose = activeOtpConn
        activeOtpConn = null
        if (connToClose != null) {
            engineScope.launch {
                try { connToClose.disconnect() } catch (_: Exception) {}
            }
        }
    }

    fun showOtpNotification(context: Context, otpCode: String, message: String) {
        try {
            ensureChannels(context)
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                otpCode.hashCode(),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val copyIntent = Intent(context, CopyOtpReceiver::class.java).apply {
                putExtra(CopyOtpReceiver.EXTRA_OTP_CODE, otpCode)
            }
            val copyPending = PendingIntent.getBroadcast(
                context,
                otpCode.hashCode() + 7,
                copyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, OTP_CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("OTP Received: $otpCode")
                .setContentText(message.ifEmpty { "Auto-copied OTP: $otpCode" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.ifEmpty { "Code: $otpCode" }))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .setContentIntent(openPending)
                .addAction(android.R.drawable.ic_menu_edit, "Copy OTP", copyPending)
                .build()

            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.notify(2000 + (otpCode.hashCode() and 0xFFFF), notification)
        } catch (_: Exception) {}
    }
}
