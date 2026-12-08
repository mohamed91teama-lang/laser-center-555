package com.teama.laserguide

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.SeekBar
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.herohan.uvcapp.CameraHelper
import com.herohan.uvcapp.ICameraHelper
import com.serenegiant.usb.IFrameCallback
import com.serenegiant.usb.Size
import com.serenegiant.usb.UVCCamera
import com.teama.laserguide.databinding.ActivityMainBinding
import org.opencv.android.OpenCVLoader
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var processor: LaserProcessor

    private var cameraHelper: ICameraHelper? = null
    private val usbDevices = mutableListOf<UsbDevice>()
    private var currentDevice: UsbDevice? = null
    private var currentWidth = 960
    private var currentHeight = 720

    private val processingExecutor = Executors.newSingleThreadExecutor()
    private val isProcessing = AtomicBoolean(false)

    private var lang: String = Translations.DEFAULT_LANG
    private var settingsVisible = false

    @Volatile
    private var params = LaserParams()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            initUsbCamera()
        } else {
            Toast.makeText(this, "Camera permission required for OTG UVC", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (!OpenCVLoader.initLocal()) {
            Toast.makeText(this, "OpenCV initialization failed", Toast.LENGTH_LONG).show()
        }
        processor = LaserProcessor()

        val prefs = getSharedPreferences("laser_guide_ui", MODE_PRIVATE)
        lang = prefs.getString("lang", Translations.DEFAULT_LANG) ?: Translations.DEFAULT_LANG

        setupUi(prefs)
        applyLanguage()

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            initUsbCamera()
        } else {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun setupUi(prefs: android.content.SharedPreferences) {
        binding.btnSettings.setOnClickListener {
            settingsVisible = !settingsVisible
            binding.settingsPanel.visibility = if (settingsVisible) View.VISIBLE else View.GONE
            applyLanguage()
        }

        if (lang == "ar") {
            binding.rbArabic.isChecked = true
        } else {
            binding.rbEnglish.isChecked = true
        }

        binding.rgLanguage.setOnCheckedChangeListener { _, checkedId ->
            lang = if (checkedId == binding.rbArabic.id) "ar" else "en"
            prefs.edit().putString("lang", lang).apply()
            applyLanguage()
        }

        // Saturation (0..255, default 170)
        binding.seekSat.max = 255
        binding.seekSat.progress = params.sMin
        binding.tvSatVal.text = params.sMin.toString()
        binding.seekSat.setOnSeekBarChangeListener(simpleSeek { p ->
            params = params.copy(sMin = p)
            binding.tvSatVal.text = p.toString()
        })

        // Min Area (1..200, default 20)
        binding.seekMinArea.max = 199
        binding.seekMinArea.progress = params.minArea - 1
        binding.tvMinAreaVal.text = params.minArea.toString()
        binding.seekMinArea.setOnSeekBarChangeListener(simpleSeek { p ->
            val v = p + 1
            params = params.copy(minArea = v)
            binding.tvMinAreaVal.text = v.toString()
        })

        // Roundness (0.00..1.00, default 0.45)
        binding.seekRoundness.max = 20
        binding.seekRoundness.progress = (params.aspectMin * 20).toInt()
        binding.tvRoundnessVal.text = "%.2f".format(params.aspectMin)
        binding.seekRoundness.setOnSeekBarChangeListener(simpleSeek { p ->
            val v = p * 0.05
            params = params.copy(aspectMin = v)
            binding.tvRoundnessVal.text = "%.2f".format(v)
        })

        // Filter checkbox
        binding.chkRoundness.isChecked = params.filterShape
        binding.chkRoundness.setOnCheckedChangeListener { _, isChecked ->
            params = params.copy(filterShape = isChecked)
        }

        // ROI Radius (30..400, default 330)
        binding.seekRoi.max = 370
        binding.seekRoi.progress = params.roiRadius - 30
        binding.tvRoiVal.text = params.roiRadius.toString()
        binding.seekRoi.setOnSeekBarChangeListener(simpleSeek { p ->
            val v = p + 30
            params = params.copy(roiRadius = v)
            binding.tvRoiVal.text = v.toString()
        })

        // Deadband (0..100, default 5)
        binding.seekDeadband.max = 100
        binding.seekDeadband.progress = params.centerTol
        binding.tvDeadbandVal.text = params.centerTol.toString()
        binding.seekDeadband.setOnSeekBarChangeListener(simpleSeek { p ->
            params = params.copy(centerTol = p)
            binding.tvDeadbandVal.text = p.toString()
        })

        binding.spinnerCamera.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val selected = usbDevices.getOrNull(pos) ?: return
                if (selected.deviceId != currentDevice?.deviceId) {
                    currentDevice = selected
                    cameraHelper?.selectDevice(selected)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        showNoCameraState("no_cam")
    }

    private fun simpleSeek(onChange: (Int) -> Unit) = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
            if (fromUser) onChange(progress)
        }
        override fun onStartTrackingTouch(seekBar: SeekBar?) {}
        override fun onStopTrackingTouch(seekBar: SeekBar?) {}
    }

    private fun initUsbCamera() {
        val helper = CameraHelper()
        cameraHelper = helper
        helper.setStateCallback(object : ICameraHelper.StateCallback {
            override fun onAttach(device: UsbDevice) {
                runOnUiThread {
                    if (usbDevices.none { it.deviceId == device.deviceId }) {
                        usbDevices.add(device)
                        refreshCameraSpinner()
                    }
                    if (currentDevice == null) {
                        currentDevice = device
                        helper.selectDevice(device)
                    }
                }
            }

            override fun onDeviceOpen(device: UsbDevice, isFirstOpen: Boolean) {
                helper.openCamera()
            }

            override fun onCameraOpen(device: UsbDevice) {
                val chosenSize = pickBestPreviewSize(helper.supportedSizeList)
                if (chosenSize != null) {
                    currentWidth = chosenSize.width
                    currentHeight = chosenSize.height
                    helper.previewSize = chosenSize
                } else {
                    currentWidth = 640
                    currentHeight = 480
                }

                helper.startPreview()
                helper.setFrameCallback(IFrameCallback { frame: ByteBuffer ->
                    if (!isProcessing.compareAndSet(false, true)) return@IFrameCallback
                    val bytes = ByteArray(frame.remaining())
                    frame.get(bytes)
                    val w = currentWidth
                    val h = currentHeight
                    processingExecutor.execute {
                        try {
                            val result = processor.processNv21(bytes, w, h, params)
                            runOnUiThread {
                                binding.tvCameraOverlay.visibility = View.GONE
                                binding.ivCamera.setImageBitmap(result.mainBitmap)
                                binding.ivMask.setImageBitmap(result.maskBitmap)
                                updateLiveInfo(result)
                            }
                        } catch (_: Exception) {
                        } finally {
                            isProcessing.set(false)
                        }
                    }
                }, UVCCamera.PIXEL_FORMAT_NV21)
            }

            override fun onCameraClose(device: UsbDevice) {
                runOnUiThread { showNoCameraState("cam_disconnected") }
            }

            override fun onDeviceClose(device: UsbDevice) {}

            override fun onDetach(device: UsbDevice) {
                runOnUiThread {
                    usbDevices.removeAll { it.deviceId == device.deviceId }
                    if (currentDevice?.deviceId == device.deviceId) {
                        currentDevice = usbDevices.firstOrNull()
                        if (currentDevice != null) {
                            helper.selectDevice(currentDevice)
                        } else {
                            showNoCameraState("no_cam")
                        }
                    }
                    refreshCameraSpinner()
                }
            }

            override fun onCancel(device: UsbDevice) {
                runOnUiThread { showNoCameraState("no_cam") }
            }
        })
    }

    private fun pickBestPreviewSize(sizes: List<Size>?): Size? {
        if (sizes.isNullOrEmpty()) return null
        return sizes.minByOrNull {
            kotlin.math.abs(it.width - LaserProcessor.W) + kotlin.math.abs(it.height - LaserProcessor.H)
        }
    }

    private fun refreshCameraSpinner() {
        val labels = if (usbDevices.isEmpty()) {
            listOf(Translations.t(lang, "no_cam"))
        } else {
            usbDevices.mapIndexed { idx, dev ->
                dev.productName?.takeIf { it.isNotBlank() } ?: "OTG Camera ${idx + 1}"
            }
        }
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, labels)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerCamera.adapter = adapter
    }

    private fun showNoCameraState(key: String) {
        binding.tvCameraOverlay.visibility = View.VISIBLE
        binding.tvCameraOverlay.text = "${Translations.t(lang, key)}\n${Translations.t(lang, "connect_hint")}"
        binding.tvLiveInfo.text = Translations.t(lang, "waiting_cam")
    }

    private fun updateLiveInfo(res: ProcessResult) {
        val blobsLabel = Translations.t(lang, "blobs")
        binding.tvLiveInfo.text = if (res.detected) {
            " dx  : %+.1f px\n dy  : %+.1f px\n Dist: %.1f px\n Area: %d px²\n %s: %d  (✓ %d | ✗ %d)".format(
                res.dx, res.dy, res.dist, res.area.toInt(),
                blobsLabel, res.nTotal, res.nArea, res.nShape
            )
        } else {
            " ${Translations.t(lang, "no_laser")}\n $blobsLabel: ${res.nTotal}  (✓ ${res.nArea} | ✗ ${res.nShape})"
        }
    }

    private fun applyLanguage() {
        val isAr = lang == "ar"
        binding.sidePanel.layoutDirection = if (isAr) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        binding.tvHeader.text = Translations.t(lang, "header")
        binding.btnSettings.text = Translations.t(lang, if (settingsVisible) "settings_close" else "settings_btn")
        binding.secLanguage.text = Translations.t(lang, "language")
        binding.secCamera.text = Translations.t(lang, "camera")
        binding.secMask.text = Translations.t(lang, "mask_preview")
        binding.secPower.text = Translations.t(lang, "laser_power")
        binding.secFilter.text = Translations.t(lang, "filter_section")
        binding.secCentering.text = Translations.t(lang, "centering")
        binding.lblSat.text = Translations.t(lang, "saturation")
        binding.lblMinArea.text = Translations.t(lang, "min_area")
        binding.lblRoundness.text = Translations.t(lang, "roundness")
        binding.chkRoundness.text = Translations.t(lang, "filter_check")
        binding.lblRoi.text = Translations.t(lang, "roi_radius")
        binding.lblDeadband.text = Translations.t(lang, "deadband")
        binding.lblLiveTitle.text = Translations.t(lang, "live_data")
        binding.tvCredit.text = Translations.t(lang, "credit")
        binding.tvPhone.text = Translations.t(lang, "phone")
        refreshCameraSpinner()
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraHelper?.release()
        processingExecutor.shutdownNow()
    }
}
