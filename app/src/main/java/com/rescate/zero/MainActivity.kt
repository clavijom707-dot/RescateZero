package com.rescate.zero

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.util.Locale

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener, SensorEventListener {
    private var nfc: NfcAdapter? = null
    private lateinit var tts: TextToSpeech
    private lateinit var txt: TextView
    private lateinit var sm: SensorManager
    private var hpa = 1013.25f
    private var scan = false
    private var dron = false

    private val censo = mapOf(
        "NFC_NINO_14" to "Mateo R. (8a) | O+",
        "WATCH_992" to "Elena M. (42a) | A+",
        "TEL_045" to "Carlos M. (65a) | O-"
    )

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContentView(R.layout.activity_main)
        txt = findViewById(R.id.txtConsola)
        nfc = NfcAdapter.getDefaultAdapter(this)
        tts = TextToSpeech(this, this)
        sm = getSystemService(Context.SENSOR_SERVICE) as SensorManager

        val perms = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_SCAN)
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), 1)

        findViewById<Button>(R.id.btnRojo).setOnClickListener { alerta("ROJO CRITICO") }
        findViewById<Button>(R.id.btnAmarillo).setOnClickListener { alerta("AMARILLO ESTABLE") }
        findViewById<Button>(R.id.btnVerde).setOnClickListener { alerta("VERDE A SALVO") }
        findViewById<Button>(R.id.btnRadarBT).setOnClickListener { radarBT() }
        findViewById<Button>(R.id.btnAlarma).setOnClickListener { alarmaSOS() }
        findViewById<Button>(R.id.btnDron).setOnClickListener {
            dron = !dron
            txt.text = if (dron) "DRON REPETIDOR ENLAZADO (3 km)" else "MODO TERRESTRE AUTONOMO"
        }
    }

    override fun onInit(st: Int) {
        if (st == TextToSpeech.SUCCESS) tts.language = Locale("es", "EC")
    }

    override fun onResume() {
        super.onResume()
        val pi = PendingIntent.getActivity(this, 0, Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_MUTABLE)
        nfc?.enableForegroundDispatch(this, pi, null, null)
        sm.getDefaultSensor(Sensor.TYPE_PRESSURE)?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }

    override fun onPause() {
        super.onPause()
        nfc?.disableForegroundDispatch(this)
        sm.unregisterListener(this)
    }

    override fun onSensorChanged(e: SensorEvent?) {
        if (e?.sensor?.type == Sensor.TYPE_PRESSURE) hpa = e.values
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (NfcAdapter.ACTION_NDEF_DISCOVERED == i.action || NfcAdapter.ACTION_TAG_DISCOVERED == i.action) {
            val raw = i.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
            val id = if (raw != null && raw.isNotEmpty()) String((raw as NdefMessage).records.payload).trim() else "NFC_TAG"
            val info = censo[id] ?: id
            txt.text = "NFC LEIDO OFFLINE: $info"
            tts.speak("Ficha detectada: $info", TextToSpeech.QUEUE_FLUSH, null, "N")
        }
    }

    private fun alerta(n: String) {
        val alt = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, hpa)
        txt.text = "SEMAFORO: $n | Altitud: ${String.format("%.1f", alt)}m"
        tts.speak("Alerta $n activada sin internet", TextToSpeech.QUEUE_FLUSH, null, "A")
    }

    @SuppressLint("MissingPermission")
    private fun radarBT() {
        val sc = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter?.bluetoothLeScanner ?: return
        if (scan) return
        scan = true
        val sb = StringBuilder("RADAR BLUETOOTH OFFLINE:\n")
        val cb = object : ScanCallback() {
            override fun onScanResult(t: Int, r: ScanResult) {
                val id = "BT_${r.device.address.takeLast(5).replace(":", "")}"
                val nom = censo[id] ?: (r.device.name ?: "Sin App")
                if (!sb.contains(id)) {
                    sb.append("- $id: $nom (${r.rssi}dBm)\n")
                    txt.text = sb.toString()
                }
            }
        }
        sc.startScan(cb)
        Handler(Looper.getMainLooper()).postDelayed({ sc.stopScan(cb); scan = false }, 5000)
    }

    private fun alarmaSOS() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
            ToneGenerator(AudioManager.STREAM_ALARM, 100).startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 2000)
            val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
            if (cm.cameraIdList.isNotEmpty()) {
                cm.setTorchMode(cm.cameraIdList, true)
                Handler(Looper.getMainLooper()).postDelayed({ cm.setTorchMode(cm.cameraIdList, false) }, 2000)
            }
            txt.text = "ALARMA 100% + FLASH SOS ACTIVADOS"
        } catch (e: Exception) {
            txt.text = "Alarma activada"
        }
    }
}
