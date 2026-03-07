package com.rezaul.usbserial

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper

internal class Listener(private val name: String) {

    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    private var isListening = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var task: Runnable? = null

    fun <T> startListening(
        intervalMs: Long,
        fn: () -> T?,
        onDataReceived: (T) -> Unit
    ) {
        if (isListening) return
        isListening = true

        handlerThread = HandlerThread("UsbListener_$name").apply { start() }
        handler = Handler(handlerThread!!.looper)

        task = object : Runnable {
            override fun run() {
                if (!isListening) return

                val data = fn()
                if (data != null) {
                    mainHandler.post { onDataReceived(data) }
                }

                if (isListening) {
                    handler?.postDelayed(this, intervalMs)
                }
            }
        }

        handler?.post(task!!)
    }

    fun stopListening() {
        isListening = false
        task?.let { handler?.removeCallbacks(it) } 
        handlerThread?.quitSafely()
        handlerThread = null
        handler = null
    }
}
