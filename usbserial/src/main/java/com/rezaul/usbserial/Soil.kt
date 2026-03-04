package com.rezaul.usbserial

import android.util.Log

internal class Soil (private val usbManager: UsbManager) {
    /**
     * Reads and parses data from a standard 8-in-1 Modbus soil sensor.
     * Note: This involves a Thread.sleep, so it should be called from a background thread.
     */
    fun readData(
        slaveId: Int = 1,
        startAddress: Int = 0x0000,
        registerCount: Int = 8,
        responseDelayMs: Int = 300
    ): Map<String, Double?>? {

        if (!usbManager.isConnected()) return null

        try {

            /* -------------------------------------------------
             *  Build Modbus Read Holding Registers Frame
             * ------------------------------------------------- */

            val frame = ByteArray(8)

            frame[0] = (slaveId and 0xFF).toByte()
            frame[1] = 0x03
            frame[2] = ((startAddress ushr 8) and 0xFF).toByte()
            frame[3] = (startAddress and 0xFF).toByte()
            frame[4] = ((registerCount ushr 8) and 0xFF).toByte()
            frame[5] = (registerCount and 0xFF).toByte()

            // CRC16 Modbus
            var crc = 0xFFFF
            for (i in 0 until 6) {
                crc = crc xor (frame[i].toInt() and 0xFF)
                for (b in 0 until 8) {
                    crc = if ((crc and 0x0001) != 0) {
                        (crc ushr 1) xor 0xA001
                    } else {
                        crc ushr 1
                    }
                }
            }

            frame[6] = (crc and 0xFF).toByte()
            frame[7] = ((crc ushr 8) and 0xFF).toByte()

            /* -------------------------------------------------
             * Send Request
             * ------------------------------------------------- */

            usbManager.write(frame)

            Thread.sleep(responseDelayMs.toLong())

            /* -------------------------------------------------
             * Read Response
             * Expected:
             * 1(slave) + 1(fc) + 1(byteCount)
             * + 16(data) + 2(crc) = 21 bytes
             * ------------------------------------------------- */

            val expectedLength = 5 + (registerCount * 2)
            val response = usbManager.read(expectedLength)

            if (response.size < expectedLength) {
                Log.e("SoilManager", "Invalid response length: ${response.size}")
                return null
            }

            /* -------------------------------------------------
             * Validate CRC
             * ------------------------------------------------- */

            var responseCrc = 0xFFFF
            for (i in 0 until response.size - 2) {
                responseCrc = responseCrc xor (response[i].toInt() and 0xFF)
                for (b in 0 until 8) {
                    responseCrc = if ((responseCrc and 0x0001) != 0) {
                        (responseCrc ushr 1) xor 0xA001
                    } else {
                        responseCrc ushr 1
                    }
                }
            }

            val crcLo = response[response.size - 2].toInt() and 0xFF
            val crcHi = response[response.size - 1].toInt() and 0xFF
            val receivedCrc = (crcHi shl 8) or crcLo

            if ((responseCrc and 0xFFFF) != receivedCrc) {
                Log.e("SoilManager", "CRC mismatch")
                return null
            }

            /* -------------------------------------------------
             * Validate Header
             * ------------------------------------------------- */

            val respSlave = response[0].toInt() and 0xFF
            val respFc = response[1].toInt() and 0xFF
            val byteCount = response[2].toInt() and 0xFF

            if (respSlave != slaveId || respFc != 0x03 || byteCount != registerCount * 2) {
                Log.e("SoilManager", "Invalid header")
                return null
            }

            /* -------------------------------------------------
             * Parse Registers
             * ------------------------------------------------- */

            val registers = IntArray(registerCount)
            var index = 3

            for (i in 0 until registerCount) {
                val hi = response[index].toInt() and 0xFF
                val lo = response[index + 1].toInt() and 0xFF
                registers[i] = (hi shl 8) or lo
                index += 2
            }

            /* -------------------------------------------------
             * Convert To Soil Data
             * ------------------------------------------------- */

            fun signed16(value: Int): Int {
                return value.toShort().toInt()
            }

            val temp = signed16(registers[0]) / 10.0
            val hum = registers[1] / 10.0
            val ec = registers[2].toDouble()
            val salin = registers[3].toDouble()
            val nitro = registers[4].toDouble()
            val phos = registers[5].toDouble()
            val potas = registers[6].toDouble()
            val ph = registers[7] / 100.0

            return mapOf(
                "temperatureC" to temp,
                "humidityPercent" to hum,
                "ecUsCm" to ec,
                "salinityMgL" to salin,
                "nitrogenMgKg" to nitro,
                "phosphorusMgKg" to phos,
                "potassiumMgKg" to potas,
                "ph" to ph
            )

        } catch (e: Exception) {
            Log.e("SoilManager", "Modbus read error", e)
            return null
        }
    }

}
