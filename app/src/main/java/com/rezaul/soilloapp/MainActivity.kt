package com.rezaul.soilloapp

import android.content.Context
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.rezaul.soilloapp.ui.theme.SoilloAppTheme
import com.rezaul.usbserial.UsbManager

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()


        setContent {
            SoilloAppTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Greeting(
                        name = "Android",
                        context = this,
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@Composable
fun Greeting(name: String, context: Context, modifier: Modifier = Modifier) {
    val usbManager = remember { UsbManager(context) }
    val devices = usbManager.getDeviceList()
    val soilData = remember { mutableStateOf<Map<String, Double?>>(emptyMap()) }


    LaunchedEffect(devices) {
        // handle usb manager
        if(devices.isNotEmpty()){
            val device = devices[0]
            usbManager.requestUsbPermission(device, {it->
                if(it) {
                    val connection = usbManager.connect(device)

                    if (connection) {
                        Toast.makeText(context, "Connected", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Not Connected", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        }
    }

    DisposableEffect (Unit) {
        onDispose {
            usbManager.utils.offReadSoilDataInterval()
            usbManager.offReadInterval()
        }
    }

    Column() {
        Text(
            text = soilData.value.toString(),
            modifier = modifier
        )
        Button(
            onClick = {
                usbManager.utils.onReadSoilDataInterval(1000, { it ->
                    Log.i("usb_data", it.toString())
                    soilData.value = it;
                })
                usbManager.onReadInterval(1000, { it ->
                    Log.i("usb_data", it.toString())
                })
            }
        ) {
            Text(text = "Click Me")
        }
        Button(
            onClick = {
                usbManager.utils.offReadSoilDataInterval()
                usbManager.offReadInterval()
            }
        ) {
            Text(text = "Stop Me")
        }

    }
}