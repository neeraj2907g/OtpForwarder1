package com.example.otpforwarder

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (parts.isNullOrEmpty()) return
        val sender = parts[0].originatingAddress ?: ""
        val body = parts.joinToString("") { it.messageBody ?: "" }

        if (!shouldForward(sender, body)) return

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, true)) return
        val to = prefs.getString(KEY_NUMBER, "").orEmpty().trim()
        if (to.isEmpty()) return
        if (context.checkSelfPermission(Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED) return

        val otp = extractOtp(body) ?: return
        val message = "---$otp---"

        try {
            val sms = smsManagerForSlot(context, SEND_SIM_SLOT)
            sms.sendMultipartTextMessage(to, null, sms.divideMessage(message), null, null)
        } catch (e: Exception) {
            Log.e("OtpForwarder", "Forward failed", e)
        }
    }

    private fun smsManagerForSlot(context: Context, slot: Int): SmsManager {
        val invalid = SubscriptionManager.INVALID_SUBSCRIPTION_ID
        var subId = invalid
        if (context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE)
            == PackageManager.PERMISSION_GRANTED) {
            val sm = context.getSystemService(SubscriptionManager::class.java)
            @Suppress("MissingPermission")
            subId = sm.getActiveSubscriptionInfoForSimSlotIndex(slot)?.subscriptionId ?: invalid
        }
        return when {
            subId == invalid -> if (Build.VERSION.SDK_INT >= 31)
                context.getSystemService(SmsManager::class.java)
            else @Suppress("DEPRECATION") SmsManager.getDefault()   // fallback: default SIM
            Build.VERSION.SDK_INT >= 31 ->
                context.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
            else -> @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(subId)
        }
    }

    companion object {
        const val PREFS = "otp_forwarder"
        const val KEY_NUMBER = "wife_number"
        const val KEY_ENABLED = "enabled"
        const val SEND_SIM_SLOT = 1   // 0 = SIM 1, 1 = SIM 2

        private val OTP = Regex("(?i)\\b(otp|one[- ]time password|verification code)\\b")

        fun shouldForward(sender: String, body: String): Boolean {
            if (!OTP.containsMatchIn(body)) return false
            val s = sender.uppercase()
            val b = body.lowercase()
            val hdfcCard = s.contains("HDFC") && b.contains("card")
            val zaggle = s.contains("Zokudo") || b.contains("zokudo")
            return hdfcCard || zaggle
        }

        fun extractOtp(body: String): String? {
            val patterns = listOf(
                // "123456 is the OTP for ..."
                Regex("(?i)\\b(\\d{4,8})\\b\\s+(?:is|as)\\s+(?:the\\s+|your\\s+)?(?:otp|one[- ]time password|verification code)"),
                // "OTP is 123456", "OTP for ... : 123456"
                Regex("(?i)(?:otp|one[- ]time password|verification code)\\D{0,40}?\\b(\\d{4,8})\\b"),
                // fallback: first standalone 4-8 digit number
                Regex("\\b(\\d{4,8})\\b")
            )
            for (p in patterns) {
                p.find(body)?.let { return it.groupValues[1] }
            }
            return null
        }
    }
}