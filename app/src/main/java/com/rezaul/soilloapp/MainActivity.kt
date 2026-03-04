package com.rezaul.soilloapp

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rezaul.soilloapp.ui.theme.SoilloAppTheme
import com.rezaul.usbserial.UsbManager

class MainActivity : ComponentActivity() {

    // Create an instance of your manager
    private lateinit var soilloManager: UsbManager

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        // Initialize the manager with this Activity context
        soilloManager = UsbManager(this)

        enableEdgeToEdge()
        setContent {
            SoilloAppTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    SensorControlScreen(
                        modifier = Modifier.padding(innerPadding),
                        onConnect = {
                            // Connect to the sensor
                            val  deviseList = soilloManager.getDeviceList()
                            if(deviseList.isNotEmpty()) {
                                val devise = deviseList[0]

                                if(!soilloManager.hasPermission(devise)) {
                                    soilloManager.requestUsbPermission(devise)
                                }

                                if (soilloManager.hasPermission(devise)) {
                                   val connection = soilloManager.connect(devise)
                                    if(connection) {
                                        Toast.makeText(this, "Connected", Toast.LENGTH_SHORT).show()
                                    }else {
                                        Toast.makeText(this, "Not Connected", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        },
                        onRead = {
                            val data = soilloManager.utils.readSoilData().toString()
                            Toast.makeText(this, data, Toast.LENGTH_SHORT).show()

                            data
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun SensorControlScreen(
    modifier: Modifier = Modifier,
    onConnect: () -> Unit,
    onRead: () -> String
) {
    var sensorData by remember { mutableStateOf("No Data") }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "Sensor Value: $sensorData", style = MaterialTheme.typography.headlineMedium)
        
        Spacer(modifier = Modifier.height(16.dp))

        Button(onClick = onConnect) {
            Text("Connect to Sensor")
        }

        Spacer(modifier = Modifier.height(8.dp))

        Button(onClick = {
            sensorData = onRead()
        }) {
            Text("Read Data")
        }
    }
}
