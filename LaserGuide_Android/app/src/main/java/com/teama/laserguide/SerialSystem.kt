package com.teama.laserguide

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Offline Serial / License System — compatible with the desktop keygen.
 */
object SerialSystem {

    // Must match SECRET_KEY in serial_system.py
    private const val SECRET_KEY = "xK9mP2vL7nQ4wR8tY3uJ6aB1cD5eF0gH_laser_2025_secret"
    private const val PREFS_NAME = "laser_guide_license"
    private const val KEY_SERIAL = "serial"
    private const val KEY_HWID = "hwid"

    @SuppressLint("HardwareIds")
    fun getHwid(context: Context): String {
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "unknown_android_device"
        val raw = "android:$androidId"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.substring(0, 32)
    }

    fun generateSerial(hwid: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val keySpec = SecretKeySpec(
            SECRET_KEY.toByteArray(StandardCharsets.UTF_8),
            "HmacSHA256"
        )
        mac.init(keySpec)
        val rawHmac = mac.doFinal(hwid.toByteArray(StandardCharsets.UTF_8))
        val hex = rawHmac.joinToString("") { "%02X".format(it) }.substring(0, 20)
        return (0 until 20 step 4).joinToString("-") { hex.substring(it, it + 4) }
    }

    fun verifySerial(context: Context, serial: String?): Boolean {
        val clean = (serial ?: "")
            .replace("-", "")
            .replace(" ", "")
            .uppercase()
        if (clean.length != 20) return false
        val expected = generateSerial(getHwid(context)).replace("-", "")
        return MessageDigest.isEqual(
            clean.toByteArray(StandardCharsets.UTF_8),
            expected.toByteArray(StandardCharsets.UTF_8)
        )
    }

    fun saveSerial(context: Context, serial: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_SERIAL, serial.trim())
            .putString(KEY_HWID, getHwid(context))
            .apply()
    }

    fun checkStartup(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SERIAL, null) ?: return false
        return verifySerial(context, saved)
    }
}
