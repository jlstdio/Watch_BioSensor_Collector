package jl.personal.watch_biosensor_collector

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import jl.personal.watch_biosensor_collector.ui.MainViewModel
import jl.personal.watch_biosensor_collector.ui.RecordingScreen
import jl.personal.watch_biosensor_collector.ui.SensorSelectionScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BioSensorTheme {
                MainApp()
            }
        }
    }
}

@Composable
fun BioSensorTheme(content: @Composable () -> Unit) {
    val darkTheme = isSystemInDarkTheme()
    val colorScheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && darkTheme -> {
            dynamicDarkColorScheme(LocalContext.current)
        }
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !darkTheme -> {
            dynamicLightColorScheme(LocalContext.current)
        }
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

@Composable
fun MainApp(viewModel: MainViewModel = viewModel()) {
    val currentScreen by viewModel.currentScreen.collectAsState()
    val sensors by viewModel.availableSensors.collectAsState()
    val isConnected by viewModel.isWatchConnected.collectAsState()
    val watchName by viewModel.watchNodeName.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val chartUpdateTrigger by viewModel.chartUpdateTrigger.collectAsState()
    val savedFilePath by viewModel.savedFilePath.collectAsState()

    when (currentScreen) {
        MainViewModel.Screen.SELECTION -> {
            SensorSelectionScreen(
                sensors = sensors,
                isConnected = isConnected,
                watchName = watchName,
                statusMessage = statusMessage,
                savedFilePath = savedFilePath,
                onToggleSensor = viewModel::toggleSensorSelection,
                onSelectAll = viewModel::selectAllSensors,
                onDeselectAll = viewModel::deselectAllSensors,
                onStartRecording = viewModel::startRecording,
                onRefresh = viewModel::refreshConnection
            )
        }
        MainViewModel.Screen.RECORDING -> {
            val selectedSensors = sensors.filter { it.isSelected }
            RecordingScreen(
                selectedSensors = selectedSensors,
                chartUpdateTrigger = chartUpdateTrigger,
                onStopRecording = viewModel::stopRecording
            )
        }
    }
}