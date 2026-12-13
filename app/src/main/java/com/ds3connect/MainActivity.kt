package com.ds3connect

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var usbInfo: TextView
    private lateinit var bluetoothInfo: TextView
    private lateinit var diagnosticInfo: TextView
    private lateinit var inputInfo: TextView
    private lateinit var pairingInfo: TextView

    private val usbPermissionAction = "com.ds3connect.USB_PERMISSION"
    private val bluetoothPermissionRequest = 2101

    private val usbPermissionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != usbPermissionAction) return
            val device = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
            }
            if (device == null) {
                pairingInfo.text = "Périphérique USB non transmis par Android."
                return
            }
            val manager = getSystemService(Context.USB_SERVICE) as UsbManager
            if (intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) {
                readDs3Addresses(manager, device)
            } else {
                pairingInfo.text = "Autorisation USB refusée. Aucune donnée n'a été lue."
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val filter = IntentFilter(usbPermissionAction)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(usbPermissionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(usbPermissionReceiver, filter)
        }
        createScreen()
        refreshUsb()
        refreshBluetooth()
        runBluetoothDiagnostic()
    }

    private fun createScreen() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 28, 24, 24)
            setBackgroundColor(0xFF080D18.toInt())
        }
        fun text(value: String, size: Float, color: Int = 0xFF20D9FF.toInt()) =
            TextView(this).apply {
                this.text = value
                textSize = size
                setTextColor(color)
                setPadding(0, 10, 0, 8)
            }

        content.addView(text("DS3 CONNECT", 28f))
        content.addView(text("DUALSHOCK 3 • SIXAXIS", 13f, 0xFF9BAFC8.toInt()))
        status = text("ÉTAT : initialisation…", 16f, 0xFFFFFFFF.toInt())
        content.addView(status)

        content.addView(text("CONNEXION USB OTG", 18f))
        usbInfo = text("Recherche des périphériques USB…", 14f, 0xFFD3E1F5.toInt())
        content.addView(usbInfo)
        content.addView(Button(this).apply {
            this.text = "Actualiser USB OTG"
            setOnClickListener { refreshUsb() }
        })
        content.addView(Button(this).apply {
            this.text = "Lire les adresses Bluetooth de la DS3"
            setOnClickListener { requestDs3UsbRead() }
        })
        pairingInfo = text(
            "Diagnostic DS3 : branche la manette en USB OTG, puis lance la lecture. Cette opération est en lecture seule.",
            14f, 0xFFD3E1F5.toInt()
        )
        content.addView(pairingInfo)

        content.addView(text("BLUETOOTH", 18f))
        bluetoothInfo = text("État Bluetooth inconnu", 14f, 0xFFD3E1F5.toInt())
        content.addView(bluetoothInfo)
        content.addView(Button(this).apply {
            this.text = "Actualiser Bluetooth"
            setOnClickListener {
                refreshBluetooth()
                runBluetoothDiagnostic()
            }
        })
        content.addView(Button(this).apply {
            this.text = "Paramètres Bluetooth Android"
            setOnClickListener { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        })

        content.addView(text("DIAGNOSTIC SANS ROOT", 18f))
        diagnosticInfo = text(
            "Appuie sur « Lancer le diagnostic » pour examiner les informations Bluetooth accessibles à une application normale.",
            14f, 0xFFD3E1F5.toInt()
        )
        content.addView(diagnosticInfo)
        content.addView(Button(this).apply {
            this.text = "Lancer le diagnostic Bluetooth"
            setOnClickListener { runBluetoothDiagnostic() }
        })

        content.addView(text("TEST DES COMMANDES", 18f))
        inputInfo = text(
            "Les manettes reconnues par Android apparaîtront ici lorsqu'elles enverront des commandes.",
            14f, 0xFFD3E1F5.toInt()
        )
        content.addView(inputInfo)

        content.addView(text("GUIDE DE DÉMARRAGE", 18f))
        content.addView(text(
            "1. Branche la DualShock 3 avec un adaptateur USB OTG et un câble USB de données.\n" +
            "2. Accepte l'autorisation USB si Android l'affiche.\n" +
            "3. Lis les adresses Bluetooth de la DS3.\n" +
            "4. Lance le diagnostic Bluetooth pour examiner le Redmi.\n\n" +
            "Cette version ne change aucune adresse et ne tente pas encore de connexion Bluetooth.",
            14f, 0xFF9BAFC8.toInt()
        ))
        setContentView(ScrollView(this).apply { addView(content) })
    }

    private fun requestDs3UsbRead() {
        val manager = getSystemService(Context.USB_SERVICE) as UsbManager
        val device = manager.deviceList.values.firstOrNull {
            (0 until it.interfaceCount).any { index ->
                it.getInterface(index).interfaceClass == 3
            }
        }
        if (device == null) {
            pairingInfo.text = "Aucun périphérique USB HID détecté. Vérifie l'OTG et le câble USB de données."
            return
        }
        if (manager.hasPermission(device)) {
            readDs3Addresses(manager, device)
            return
        }
        pairingInfo.text = "Demande d'autorisation USB à Android…"
        val permissionIntent = PendingIntent.getBroadcast(
            this,
            0,
            Intent(usbPermissionAction).setPackage(packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
        manager.requestPermission(device, permissionIntent)
    }

    private fun readDs3Addresses(manager: UsbManager, device: UsbDevice) {
        pairingInfo.text = "Lecture des rapports USB HID…"
        try {
            val addresses = Ds3UsbFeatureReports.readAddresses(manager, device)
            pairingInfo.text =
                "Adresse Bluetooth de la manette : ${addresses.controllerBluetoothAddress ?: "illisible"}\n" +
                "Adresse hôte mémorisée : ${addresses.pairedHostBluetoothAddress ?: "illisible"}\n\n" +
                "La première adresse identifie la manette. La deuxième est l'adresse de l'hôte enregistrée lors d'une association précédente.\n\n" +
                "Lecture uniquement informative : aucune adresse n'a été modifiée."
        } catch (error: Exception) {
            pairingInfo.text = "Lecture USB impossible : ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun refreshUsb() {
        val manager = getSystemService(Context.USB_SERVICE) as UsbManager
        val devices = manager.deviceList
        if (devices.isEmpty()) {
            usbInfo.text = "Aucun périphérique USB détecté. Vérifie l'OTG et le câble de données."
            status.text = "ÉTAT : aucun périphérique USB détecté"
        } else {
            usbInfo.text = devices.values.joinToString("\n\n") {
                "Périphérique : ${it.deviceName}\nVID : ${it.vendorId} • PID : ${it.productId}"
            }
            status.text = "ÉTAT : périphérique USB détecté (manette à confirmer)"
        }
    }

    private fun refreshBluetooth() {
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = manager.adapter
        if (adapter == null) {
            bluetoothInfo.text = "Bluetooth indisponible sur cet appareil."
            return
        }
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            bluetoothInfo.text = "Autorisation « Appareils à proximité » nécessaire pour lire l'état Bluetooth."
            return
        }
        bluetoothInfo.text = try {
            if (adapter.isEnabled) {
                "Bluetooth activé."
            } else {
                "Bluetooth désactivé. Active-le dans les paramètres Android."
            }
        } catch (security: SecurityException) {
            "Android a refusé l'accès à l'état Bluetooth : permission nécessaire."
        }
    }

    private fun runBluetoothDiagnostic() {
        if (Build.VERSION.SDK_INT >= 31 &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            diagnosticInfo.text = "Android demande l'autorisation Bluetooth « Appareils à proximité » pour lire les appareils associés."
            requestPermissions(
                arrayOf(Manifest.permission.BLUETOOTH_CONNECT),
                bluetoothPermissionRequest
            )
            return
        }

        try {
            val manager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            val adapter = manager.adapter
            if (adapter == null) {
                diagnosticInfo.text = "Résultat : aucun adaptateur Bluetooth accessible sur ce téléphone."
                return
            }

            val lines = mutableListOf<String>()
            lines += "Adaptateur Bluetooth : présent"
            lines += "Bluetooth activé : ${if (adapter.isEnabled) "oui" else "non"}"

            if (adapter.isEnabled) {
                val bonded = adapter.bondedDevices
                lines += "Appareils déjà associés : ${bonded.size}"
                if (bonded.isEmpty()) {
                    lines += "Aucun appareil associé enregistré par Android."
                } else {
                    bonded.forEach { device ->
                        val kind = when (device.type) {
                            BluetoothDevice.DEVICE_TYPE_CLASSIC -> "Bluetooth classique"
                            BluetoothDevice.DEVICE_TYPE_LE -> "Bluetooth Low Energy"
                            BluetoothDevice.DEVICE_TYPE_DUAL -> "Bluetooth classique + LE"
                            else -> "Type inconnu"
                        }
                        lines += "• ${device.name ?: "Nom indisponible"} — ${device.address} — $kind"
                    }
                }
            } else {
                lines += "Active le Bluetooth puis relance le diagnostic pour lire les appareils associés."
            }

            val controllers = mutableListOf<InputDevice>()
            for (deviceId in InputDevice.getDeviceIds()) {
                val inputDevice: InputDevice? = InputDevice.getDevice(deviceId)
                if (inputDevice != null) {
                    val sources: Int = inputDevice.getSources()
                    val isGameController =
                        (sources and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
                        (sources and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
                    if (isGameController) {
                        controllers.add(inputDevice)
                    }
                }
            }
            lines += "Manettes reconnues comme périphériques d'entrée : ${controllers.size}"
            for (device in controllers) {
                lines += "• ${device.name} (VID ${device.vendorId}, PID ${device.productId})"
            }

            lines += ""
            lines += "Limite Android : l'API publique ne donne pas à une application ordinaire le contrôle du profil HID Host interne. Ce diagnostic ne peut donc pas certifier à lui seul que la connexion DualShock 3 sera possible."
            lines += "Adresse Bluetooth du téléphone : non lue par l'application, car Android protège cette donnée."

            diagnosticInfo.text = lines.joinToString("\n")
        } catch (security: SecurityException) {
            diagnosticInfo.text = "Permission Bluetooth manquante : ${security.message ?: "accès refusé par Android"}"
        } catch (error: Exception) {
            diagnosticInfo.text = "Diagnostic impossible : ${error.message ?: error.javaClass.simpleName}"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == bluetoothPermissionRequest) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                runBluetoothDiagnostic()
            } else {
                diagnosticInfo.text = "Autorisation refusée. Le diagnostic Bluetooth est limité tant que cette permission n'est pas accordée."
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::bluetoothInfo.isInitialized) refreshBluetooth()
        if (::usbInfo.isInitialized) refreshUsb()
    }

    override fun onDestroy() {
        unregisterReceiver(usbPermissionReceiver)
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val gamepad = event.isFromSource(InputDevice.SOURCE_GAMEPAD) ||
            event.isFromSource(InputDevice.SOURCE_JOYSTICK)
        if (gamepad) {
            val state = if (event.action == KeyEvent.ACTION_DOWN) "APPUYÉ" else "RELÂCHÉ"
            inputInfo.text = "Bouton : ${KeyEvent.keyCodeToString(event.keyCode)} • $state"
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        if (event.isFromSource(InputDevice.SOURCE_JOYSTICK)) {
            val x = event.getAxisValue(MotionEvent.AXIS_X)
            val y = event.getAxisValue(MotionEvent.AXIS_Y)
            val rx = event.getAxisValue(MotionEvent.AXIS_Z)
            val ry = event.getAxisValue(MotionEvent.AXIS_RZ)
            inputInfo.text = "Joysticks\nGauche X : %.2f  Y : %.2f\nDroit X : %.2f  Y : %.2f".format(x, y, rx, ry)
            return true
        }
        return super.onGenericMotionEvent(event)
    }
}
