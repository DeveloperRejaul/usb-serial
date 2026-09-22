package com.rezaul.usbserial

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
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
     * Listener for raw serial data.
     */
    private val rawListener = Listener("RawSerial")

    private var attachReceiver: BroadcastReceiver? = null

    /**
     * Returns a list of all currently connected USB devices.
     */
    fun getDeviceList(): List<UsbDevice> {
        return usbManager.deviceList.values.toList()
    }

    /**
     * Whether this device's hardware supports USB host mode (OTG) at all - a
     * permanent capability, not a runtime toggle. False means no wired USB
     * sensor can ever be used on this device, regardless of cable or settings.
     */
    fun isOtgSupported(): Boolean {
        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    }

    /**
     * Starts listening for ANY USB device being physically attached or detached -
     * not filtered to this app's sensor. Android has no public API to read whether
     * an OEM's OTG on/off setting (Samsung, MIUI, etc.) is enabled, so an attach
     * event actually firing is the closest available signal that OTG power is
     * being supplied to the port right now. Safe to call again after [offUsbAttachChange];
     * calling it while already listening is a no-op.
     */
    fun onUsbAttachChange(onAttached: (UsbDevice) -> Unit, onDetached: (UsbDevice) -> Unit) {
        if (attachReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(receivedContext: Context, intent: Intent) {
                val device = getUsbDeviceExtra(intent) ?: return
                when (intent.action) {
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> onAttached(device)
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> onDetached(device)
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        // Both actions are protected system broadcasts (only the OS can send them),
        // so RECEIVER_NOT_EXPORTED is correct and safer than EXPORTED here - Android
        // still delivers protected broadcasts regardless of the exported flag.
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.RECEIVER_NOT_EXPORTED
        } else {
            0
        }
        ContextCompat.registerReceiver(context.applicationContext, receiver, filter, flags)
        attachReceiver = receiver
    }

    /** Stops the listener started by [onUsbAttachChange]. Safe to call when not listening. */
    fun offUsbAttachChange() {
        attachReceiver?.let {
            try {
                context.applicationContext.unregisterReceiver(it)
            } catch (e: Exception) {
                Log.e("SoilloManager", "Error unregistering USB attach receiver", e)
            }
        }
        attachReceiver = null
    }

    /** Type-safe [UsbManager.EXTRA_DEVICE] extraction across API levels. */
    private fun getUsbDeviceExtra(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    /**
     * Checks if the app has permission to access the given device.
     */
    fun hasPermission(device: UsbDevice): Boolean {
        return usbManager.hasPermission(device)
    }

    /**
     * Requests USB permission for a device.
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
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ContextCompat.RECEIVER_EXPORTED
        } else {
            0
        }

        try {
            ContextCompat.registerReceiver(appContext, receiver, filter, flags)
            val intent = Intent(ACTION_USB_PERMISSION).apply {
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
            Log.e("SoilloManager", "Failed to register receiver", e)
            onPermissionResult?.invoke(false)
        }
    }

    /**
     * Connects to the specified USB device.
     */
    fun connect(device: UsbDevice, baudRate: Int = 9600): Boolean {
        try {
            if (!hasPermission(device)) return false
            val driver = UsbSerialProber.getDefaultProber().probeDevice(device) ?: return false
            val connection = usbManager.openDevice(device) ?: return false
            val port = driver.ports[0]
            port.open(connection)
            port.setParameters(baudRate, 8, UsbSerialPort.STOPBITS_1, UsbSerialPort.PARITY_NONE)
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
            ByteArray(0)
        }
    }

    /**
     * Starts listening for raw data at a specified interval.
     * @param config Optional configuration for buffer size and timeout.
     */
    fun onReadInterval(intervalMs: Long, onDataReceived: (ByteArray) -> Unit, config: RawReadConfig = RawReadConfig()) {
        rawListener.startListening(
            intervalMs, 
            { read(config.bufferSize, config.timeout) }, 
            onDataReceived
        )
    }

    /**
     * Stops listening for raw data.
     */
    fun offReadInterval() = rawListener.stopListening()

    /**
     * Writes data to the serial port.
     */
    fun write(data: ByteArray, timeout: Int = 1000) {
        try {
            usbSerialPort?.write(data, timeout)
        } catch (e: Exception) {}
    }

    /**
     * Checks if the USB connection is open.
     */
    fun isConnected(): Boolean = usbSerialPort?.isOpen == true

    /**
     * Closes the USB connection.
     */
    fun disconnect() {
        try {
            usbSerialPort?.close()
        } finally {
            usbSerialPort = null
            connectedDevice = null
        }
    }

    /**
     * Returns the currently connected USB device.
     */
    fun getConnectedDevice(): UsbDevice? = connectedDevice

    /**
     * Utility class to group specialized sensor operations.
     */
    inner class Utils {
        private val soilHandler = Soil(this@UsbManager)
        
        // Dedicated listener for soil sensor data
        private val soilListener = Listener("SoilSensor")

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

        /**
         * Starts listening for soil data at a specified interval.
         * @param config Optional configuration object for Modbus parameters.
         */
        fun onReadSoilDataInterval(
            intervalMs: Long,
            onDataReceived: (Map<String, Double?>) -> Unit,
            config: SoilSensorConfig = SoilSensorConfig()
        ) {
            soilListener.startListening(
                intervalMs,
                { readSoilData(config.slaveId, config.startAddress, config.registerCount, config.responseDelayMs) },
                { data -> onDataReceived(data) }
            )
        }

        /**
         * Stops listening for soil data.
         */
        fun offReadSoilDataInterval() = soilListener.stopListening()
    }
}
