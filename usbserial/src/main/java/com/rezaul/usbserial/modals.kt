package com.rezaul.usbserial

/**
 * Configuration parameters for a standard Modbus Soil Sensor.
 */
data class SoilSensorConfig(
    val slaveId: Int = 1,
    val startAddress: Int = 0x0000,
    val registerCount: Int = 8,
    val responseDelayMs: Int = 300
)


/**
 * Configuration parameters for raw serial reading.
 */
data class RawReadConfig(
    val bufferSize: Int = 1024,
    val timeout: Int = 1000
)
