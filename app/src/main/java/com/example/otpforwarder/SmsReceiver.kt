package com.example.otpforwarder

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log
import android.telephony.SubscriptionManager

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (parts.isNullOrEmpty()) return
        val sender = parts[0].originatingAddress ?: ""
        val body = parts.joinToString("") { it.messageBody ?: "" }

        Log.i("OtpForwarder", "Received SMS from $sender. Body: $body")
        if (!shouldForward(sender, body)) {
            Log.d("OtpForwarder", "Message does not match forwarding criteria.")
            return
        }

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, true)) {
            Log.d("OtpForwarder", "Forwarding is disabled in settings.")
            return
        }
        val to = prefs.getString(KEY_NUMBER, "").orEmpty().trim()
        if (to.isEmpty()) {
            Log.d("OtpForwarder", "Target forwarding number is empty.")
            return
        }
        if (context.checkSelfPermission(Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED) {
            Log.w("OtpForwarder", "SEND_SMS permission not granted.")
            return
        }

        try {
            Log.i("OtpForwarder", "Attempting to forward SMS to $to via SIM slot $SEND_SIM_SLOT")
            val sms = smsManagerForSlot(context, SEND_SIM_SLOT)
            val smsParts = sms.divideMessage(body)
            sms.sendMultipartTextMessage(to, null, smsParts, null, null)
            Log.i("OtpForwarder", "Multipart SMS send requested successfully.")
        } catch (e: Exception) {
            Log.e("OtpForwarder", "Forward failed with exception", e)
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
        Log.d("OtpForwarder", "SIM slot $slot resolved subscription ID: $subId")
        return when {
            subId == invalid -> {
                Log.d("OtpForwarder", "Subscription ID invalid for slot $slot, using default SmsManager")
                if (Build.VERSION.SDK_INT >= 31)
                    context.getSystemService(SmsManager::class.java)
                else @Suppress("DEPRECATION") SmsManager.getDefault()
            }
            Build.VERSION.SDK_INT >= 31 -> {
                Log.d("OtpForwarder", "Using SmsManager for subscription ID $subId")
                context.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
            }
            else -> {
                Log.d("OtpForwarder", "Using deprecated SmsManager for subscription ID $subId")
                @Suppress("DEPRECATION") SmsManager.getSmsManagerForSubscriptionId(subId)
            }
        }
    }

    companion object {
        const val PREFS = "otp_forwarder"
        const val KEY_NUMBER = "wife_number"
        const val KEY_ENABLED = "enabled"
        const val SEND_SIM_SLOT = 0

        private val OTP = Regex("(?i)\\b(otp|one[- ]time password|verification code)\\b")

        fun shouldForward(sender: String, body: String): Boolean {
            if (!OTP.containsMatchIn(body)) return false
            val s = sender.uppercase()
            val b = body.lowercase()
            val hdfcCard = s.contains("HDFC") && b.contains("card")
            val zaggle = s.contains("ZOKUDO") || b.contains("zokudo")
            return hdfcCard || zaggle
        }
    }
}
