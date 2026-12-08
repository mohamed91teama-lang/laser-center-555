package com.teama.laserguide

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.teama.laserguide.databinding.ActivityActivationBinding

class ActivationActivity : AppCompatActivity() {

    private lateinit var binding: ActivityActivationBinding
    private var lang: String = Translations.DEFAULT_LANG

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (SerialSystem.checkStartup(this)) {
            openMain()
            return
        }

        binding = ActivityActivationBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = getSharedPreferences("laser_guide_ui", MODE_PRIVATE)
        lang = prefs.getString("lang", Translations.DEFAULT_LANG) ?: Translations.DEFAULT_LANG

        val hwid = SerialSystem.getHwid(this)
        binding.tvHwid.text = hwid

        binding.btnCopyHwid.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("HWID", hwid))
            Toast.makeText(this, Translations.t(lang, "copied"), Toast.LENGTH_SHORT).show()
        }

        binding.btnLangToggle.setOnClickListener {
            lang = if (lang == "en") "ar" else "en"
            prefs.edit().putString("lang", lang).apply()
            applyLanguage()
        }

        binding.btnActivate.setOnClickListener {
            val serial = binding.etSerial.text?.toString()?.trim().orEmpty()
            if (serial.isEmpty()) {
                binding.tvStatus.text = Translations.t(lang, "act_empty")
                binding.tvStatus.setTextColor(Color.parseColor("#FF6060"))
                return@setOnClickListener
            }
            binding.tvStatus.text = Translations.t(lang, "act_checking")
            binding.tvStatus.setTextColor(Color.parseColor("#8A8A8A"))

            if (SerialSystem.verifySerial(this, serial)) {
                SerialSystem.saveSerial(this, serial)
                binding.tvStatus.text = Translations.t(lang, "act_ok")
                binding.tvStatus.setTextColor(Color.parseColor("#00CC66"))
                binding.btnActivate.isEnabled = false
                binding.root.postDelayed({ openMain() }, 700)
            } else {
                binding.tvStatus.text = Translations.t(lang, "act_bad")
                binding.tvStatus.setTextColor(Color.parseColor("#FF6060"))
            }
        }

        applyLanguage()
    }

    private fun applyLanguage() {
        val isAr = lang == "ar"
        binding.root.layoutDirection = if (isAr) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        binding.btnLangToggle.text = if (isAr) "English" else "العربية"
        binding.tvTitle.text = Translations.t(lang, "act_title")
        binding.tvSubtitle.text = Translations.t(lang, "act_subtitle")
        binding.tvHwidLabel.text = Translations.t(lang, "act_hwid_label")
        binding.tvSerialLabel.text = Translations.t(lang, "act_serial_label")
        binding.btnActivate.text = Translations.t(lang, "act_btn")
        binding.tvFooter.text = "${Translations.t(lang, "credit")}  |  ${Translations.t(lang, "phone")}"
    }

    private fun openMain() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}
