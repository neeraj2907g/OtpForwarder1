package com.example.otpforwarder

import android.Manifest
import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.widget.*

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(SmsReceiver.PREFS, Context.MODE_PRIVATE)

        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val info = TextView(this).apply {
            text = "Forwards the OTP from HDFC credit card and Zaggle SMS to the number below."
        }
        val number = EditText(this).apply {
            hint = "Wife's number, e.g. +919876543210"
            inputType = InputType.TYPE_CLASS_PHONE
            setText(prefs.getString(SmsReceiver.KEY_NUMBER, ""))
        }
        val enabled = Switch(this).apply {
            text = "Forwarding enabled"
            isChecked = prefs.getBoolean(SmsReceiver.KEY_ENABLED, true)
        }
        val save = Button(this).apply {
            text = "Save & grant permissions"
            setOnClickListener {
                prefs.edit()
                    .putString(SmsReceiver.KEY_NUMBER, number.text.toString().trim())
                    .putBoolean(SmsReceiver.KEY_ENABLED, enabled.isChecked)
                    .apply()
                requestPermissions(
                    arrayOf(
                        Manifest.permission.RECEIVE_SMS,
                        Manifest.permission.SEND_SMS,
                        Manifest.permission.READ_PHONE_STATE
                    ), 1
                )
                Toast.makeText(this@MainActivity, "Saved", Toast.LENGTH_SHORT).show()
            }
        }
        listOf(info, number, enabled, save).forEach { root.addView(it) }
        setContentView(root)
    }
}