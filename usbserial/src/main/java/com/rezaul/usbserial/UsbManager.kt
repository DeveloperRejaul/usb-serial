package com.rezaul.usbserial

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber

private const val ACTION_USB_PERMISSION = "com.rezaul.usbserial.USB_PERMISSION"

class UsbManager(private val context: Context) {

    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private var usbSerialPort: UsbSerialPort? = null
    private var connectedDevice: UsbDevice? = null

    /**
     * Utility class to group specialized sensor operations.
     */
    val utils = Utils()

    /**
     * Returns a list of all currently connected USB devices.
     */
    fun getDeviceList(): List<UsbDevice> {
        return usbManager.deviceList.values.toList()
    }

    /**
     * Checks if the app has permission to access the given device.
     */
    fun hasPermission(device: UsbDevice): Boolean {
        return usbManager.hasPermission(device)
    }

    /**
     * Requests USB permission for a device.
     * @param onPermissionResult Optional callback that receives the result (true if granted).
     */
    fun requestUsbPermission(device: UsbDevice, onPermissionResult: ((Boolean) -> Unit)? = null) {
        val appContext = context.applicationContext
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (ACTION_USB_PERMISSION == intent.action) {
                    try {
                        appContext.unregisterReceiver(this)
                    } catch (e: Exception) {
                        Log.e("SoilloManager", "Error unregistering receiver", e)
                    }

                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    onPermissionResult?.invoke(granted)
                }
            }
        }

        val filter = IntentFilter(ACTION_USB_PERMISSION)

        // Android 14+ requires specifying if the receiver is exported or not.
        // Since the system triggers this via PendingIntent, EXPORTED is safer.
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.RECEIVER_EXPORTED
        } else {
            0
        }

        try {
            ContextCompat.registerReceiver(appContext, receiver, filter, flags)

            val intent = Intent(ACTION_USB_PERMISSION).apply {
                // IMPORTANT: Make the intent explicit for newer Android versions
                setPackage(appContext.packageName)
                putExtra(UsbManager.EXTRA_DEVICE, device)
            }

            val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            } else {
                PendingIntent.FLAG_UPDATE_CURRENT
            }

            val pendingIntent = PendingIntent.getBroadcast(appContext, 0, intent, piFlags)
            usbManager.requestPermission(device, pendingIntent)
        } catch (e: Exception) {
            Log.e("SoilloManager", "Failed to register receiver or request permission", e)
            onPermissionResult?.invoke(false)
        }
    }

    /**
     * Connects to the specified USB device.
     */
    fun connect(device: UsbDevice, baudRate: Int = 9600): Boolean {
        try {
            if (!hasPermission(device)) {
                Log.e("SoilloManager", "No permission for device: ${device.deviceName}")
                return false
            }

            val driver: UsbSerialDriver = UsbSerialProber.getDefaultProber().probeDevice(device)
                ?: return false

            val connection = usbManager.openDevice(device) ?: return false

            val port = driver.ports[0]
            port.open(connection)
            port.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)

            try {
                port.dtr = true
                port.rts = true
            } catch (e: Exception) {
                Log.w("SoilloManager", "Failed to set DTR/RTS (not supported by all devices)")
            }

            this.usbSerialPort = port
            this.connectedDevice = device
            return true
        } catch (e: Exception) {
            Log.e("SoilloManager", "Connection failed", e)
            return false
        }
    }

    /**
     * Reads data from the serial port.
     */
    fun read(bufferSize: Int = 1024, timeout: Int = 1000): ByteArray {
        val buffer = ByteArray(bufferSize)
        return try {
            val len = usbSerialPort?.read(buffer, timeout) ?: 0
            if (len > 0) buffer.copyOfRange(0, len) else ByteArray(0)
        } catch (e: Exception) {
            Log.e("SoilloManager", "Read failed", e)
            ByteArray(0)
        }
    }

    /**
     * Writes data to the serial port.
     */
    fun write(data: ByteArray, timeout: Int = 1000) {
        try {
            usbSerialPort?.write(data, timeout)
        } catch (e: Exception) {
            Log.e("SoilloManager", "Write failed", e)
        }
    }

    /**
     * Checks if a device is currently connected and open.
     */
    fun isConnected(): Boolean = usbSerialPort?.isOpen == true

    /**
     * Closes the serial port connection.
     */
    fun disconnect() {
        try {
            usbSerialPort?.close()
        } catch (e: Exception) {
            Log.e("SoilloManager", "Error closing port", e)
        } finally {
            usbSerialPort = null
            connectedDevice = null
        }
    }

    /**
     * Returns the currently connected device.
     */
    fun getConnectedDevice(): UsbDevice? {
        return connectedDevice
    }


    /**
     * Utility class to group specialized sensor operations.
     */
    inner class Utils {
        private val soilHandler = Soil(this@UsbManager)

        /**
         * Reads and parses data from a standard 8-in-1 Modbus soil sensor.
         */
        fun readSoilData(
            slaveId: Int = 1,
            startAddress: Int = 0x0000,
            registerCount: Int = 8,
            responseDelayMs: Int = 300
        ): Map<String, Double?>? {
            return soilHandler.readData(slaveId, startAddress, registerCount, responseDelayMs)
        }
    }

}
