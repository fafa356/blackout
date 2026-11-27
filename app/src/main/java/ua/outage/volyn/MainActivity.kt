package ua.outage.volyn

import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import ua.outage.volyn.ui.home.AddressSheet
import ua.outage.volyn.ui.home.HomeScreen
import ua.outage.volyn.ui.home.HomeViewModel
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase
import ua.outage.volyn.ui.theme.OutageTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val deepLink = intent.data
            ?: intent.getStringExtra("deep_link")?.toUri()
        setContent {
            OutageTheme {
                AppContent(deepLink = deepLink)
            }
        }
    }
}

@Composable
private fun AppContent(deepLink: Uri?) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val viewModel: HomeViewModel = koinViewModel()
    val format: FormatScheduleTextUseCase = koinInject()
    val state by viewModel.uiState.collectAsState()

    var exactAlarmsAvailable by remember { mutableStateOf(canScheduleExact(context)) }
    var notificationsPermissionGranted by remember { mutableStateOf(canPostNotifications(context)) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                exactAlarmsAvailable = canScheduleExact(context)
                notificationsPermissionGranted = canPostNotifications(context)
                viewModel.refreshIfStale()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(deepLink) { viewModel.handleDeepLink(deepLink) }

    val requestNotifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsPermissionGranted = granted || canPostNotifications(context)
        if (granted) {
            if (!state.notificationsEnabled) viewModel.toggleNotifications()
            else viewModel.rescheduleAlarms()
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        HomeScreen(
            state = state,
            onRefresh = { viewModel.refresh() },
            onOpenAddresses = { viewModel.openAddresses() },
            onSwitchAddress = { viewModel.switchAddress(it) },
            format = format,
            notificationsEnabled = state.notificationsEnabled,
            notificationsPermissionGranted = notificationsPermissionGranted,
            exactAlarmsAvailable = exactAlarmsAvailable,
            onToggleNotifications = {
                if (notificationsPermissionGranted) {
                    viewModel.toggleNotifications()
                } else {
                    requestNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }
            },
            onRequestExactAlarms = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.startActivity(
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK
                        },
                    )
                }
            },
        )
        AddressSheet(
            state = state,
            format = format,
            onCityChange = { viewModel.setCity(it) },
            onStreetChange = { viewModel.setStreet(it) },
            onFind = { city, street -> viewModel.findAddress(city, street) },
            onHouse = { viewModel.pickHouse(it) },
            onLabel = { viewModel.setLabel(it) },
            onSave = { viewModel.saveAddress() },
            onAdd = { viewModel.startAdd() },
            onEdit = { viewModel.editAddress(it) },
            onSwitch = { viewModel.switchAddress(it) },
            onDelete = { viewModel.deleteAddress(it) },
            onManualQueue = { viewModel.pickManualQueue(it) },
            onDismiss = { viewModel.closeAddresses() },
        )
    }
}

private fun canPostNotifications(context: Context): Boolean =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) true
    else ContextCompat.checkSelfPermission(
        context,
        android.Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED

private fun canScheduleExact(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    val manager = context.getSystemService(AlarmManager::class.java) ?: return false
    return manager.canScheduleExactAlarms()
}
