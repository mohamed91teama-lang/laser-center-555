package com.teama.laserguide

object Translations {
    const val DEFAULT_LANG = "en"

    private val en = mapOf(
        "title" to "Laser Centering — Screw Guide",
        "header" to "LASER GUIDE",
        "settings_btn" to "Settings",
        "settings_close" to "Close",
        "language" to "Language",
        "camera" to "OTG Camera",
        "mask_preview" to "Laser Preview",
        "laser_power" to "Laser Power",
        "filter_section" to "De-noising",
        "centering" to "Centering",
        "saturation" to "Saturation",
        "min_area" to "Min Area",
        "roundness" to "Roundness",
        "filter_check" to "Enable roundness filter",
        "roi_radius" to "ROI Radius",
        "deadband" to "Deadband",
        "live_data" to "LIVE DATA",
        "credit" to "Designed by Eng. Mohamed Teama",
        "phone" to "01093087546",
        "no_laser" to "No laser in ROI",
        "waiting_cam" to "Waiting for OTG camera...",
        "no_cam" to "No OTG Camera",
        "cam_disconnected" to "OTG Camera Disconnected",
        "connect_hint" to "Plug in USB OTG camera & grant permission",
        "blobs" to "Blobs",
        "act_title" to "License Activation",
        "act_subtitle" to "Offline Device Activation",
        "act_hwid_label" to "1) Your Device ID (HWID) — send to seller:",
        "act_serial_label" to "2) Serial Key (paste here):",
        "act_btn" to "Activate App",
        "act_empty" to "Please enter the serial key first",
        "act_checking" to "Verifying...",
        "act_ok" to "Activated successfully",
        "act_bad" to "Invalid serial key — check that it matches your device ID",
        "copied" to "HWID copied"
    )

    private val ar = mapOf(
        "title" to "الليزر — دليل السنترة",
        "header" to "دليل الليزر",
        "settings_btn" to "الإعدادات",
        "settings_close" to "إغلاق",
        "language" to "اللغة",
        "camera" to "كاميرا OTG",
        "mask_preview" to "معاينة الليزر",
        "laser_power" to "قوة الليزر",
        "filter_section" to "إزالة التشوهات",
        "centering" to "السنترة",
        "saturation" to "التشبع",
        "min_area" to "أقل مساحة",
        "roundness" to "الاستدارة",
        "filter_check" to "تفعيل فلتر الاستدارة",
        "roi_radius" to "نصف قطر ROI",
        "deadband" to "التسامح",
        "live_data" to "البيانات المباشرة",
        "credit" to "تصميم المهندس محمد طعيمه",
        "phone" to "01093087546",
        "no_laser" to "لا يوجد ليزر داخل ROI",
        "waiting_cam" to "في انتظار كاميرا OTG...",
        "no_cam" to "لا توجد كاميرا OTG",
        "cam_disconnected" to "تم فصل كاميرا OTG",
        "connect_hint" to "وصّل كاميرا OTG ووافق على الصلاحية",
        "blobs" to "النقاط",
        "act_title" to "تفعيل البرنامج",
        "act_subtitle" to "تفعيل الجهاز بدون إنترنت",
        "act_hwid_label" to "1) معرّف جهازك (HWID) — ابعته للبائع:",
        "act_serial_label" to "2) السيريال (الصقه هنا):",
        "act_btn" to "تفعيل البرنامج",
        "act_empty" to "أدخل السيريال أولاً",
        "act_checking" to "جارٍ التحقق...",
        "act_ok" to "تم التفعيل بنجاح",
        "act_bad" to "السيريال غير صحيح — تأكد إنه مطابق لجهازك",
        "copied" to "تم نسخ المعرّف"
    )

    fun t(lang: String, key: String): String {
        val map = if (lang == "ar") ar else en
        return map[key] ?: en[key] ?: key
    }
}
