package com.ds3connect

import android.app.Activity
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
    private lateinit var inputInfo: TextView
    private lateinit var pairingInfo: TextView

    private val usbPermissionAction = "com.ds3connect.USB_PERMISSION"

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
            setOnClickListener { refreshBluetooth() }
        })
        content.addView(Button(this).apply {
            this.text = "Paramètres Bluetooth Android"
            setOnClickListener { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
        })

        content.addView(text("TEST DES COMMANDES", 18f))
        inputInfo = text(
            "Branche une manette reconnue par Android, puis appuie sur ses boutons ou déplace ses sticks.",
            14f, 0xFFD3E1F5.toInt()
        )
        content.addView(inputInfo)

        content.addView(text("GUIDE DE DÉMARRAGE", 18f))
        content.addView(text(
            "1. Branche la DualShock 3 avec un adaptateur USB OTG et un câble USB de données.\n" +
            "2. Accepte l'autorisation USB si Android l'affiche.\n" +
            "3. Appuie sur « Lire les adresses Bluetooth de la DS3 ».\n" +
            "4. Cette version ne modifie pas encore l'adresse d'association et ne prétend pas connecter la manette en Bluetooth.\n\n" +
            "La prise en charge Bluetooth directe sur Android 11 reste à valider.",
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
                "INTERPRÉTATION : la première adresse identifie la manette. La deuxième est l'adresse Bluetooth de l'hôte enregistrée dans la manette lors d'une association précédente. Elle peut correspondre à ton ancien ordinateur, mais il faut comparer avec l'adresse Bluetooth de cet ordinateur pour le confirmer.\n\n" +
                "IMPORTANT : cette lecture est uniquement informative. Elle ne change pas l'adresse d'association et ne connecte pas encore la manette en Bluetooth.\n\n" +
                "Lecture terminée. Aucune donnée de la manette n'a été modifiée."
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
        bluetoothInfo.text = when {
            adapter == null -> "Bluetooth indisponible sur cet appareil."
            adapter.isEnabled -> "Bluetooth activé. Ouvre les paramètres pour voir les appareils associés."
            else -> "Bluetooth désactivé. Active-le dans les paramètres Android."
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
