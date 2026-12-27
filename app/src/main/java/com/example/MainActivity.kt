package com.example

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.view.WindowManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.DashboardTab
import com.example.ui.S1KeyViewModel
import com.example.ui.screens.BridgeTab
import com.example.ui.screens.KeyAuthTab
import com.example.ui.screens.ProvisionSheetDialog
import com.example.ui.screens.MonitorTab
import com.example.ui.theme.S1KeyTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      S1KeyTheme {
        S1KeyApp()
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun S1KeyApp(viewModel: S1KeyViewModel = viewModel()) {
  val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
  val runtimeState by viewModel.runtimeState.collectAsStateWithLifecycle()
  val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
  val settings by viewModel.settings.collectAsStateWithLifecycle()
  val settingsErrors by viewModel.settingsErrors.collectAsStateWithLifecycle()
  val logs by viewModel.logs.collectAsStateWithLifecycle()
  val isKeyRevoked by viewModel.isKeyRevoked.collectAsStateWithLifecycle()
  val isProbing by viewModel.isProbing.collectAsStateWithLifecycle()
  val bannerMessage by viewModel.bannerMessage.collectAsStateWithLifecycle()
  val provisionSheet by viewModel.provisionSheet.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }

  // Screenshots and recents stay blank while the one-time key is on screen.
  val activity = LocalContext.current as? Activity
  DisposableEffect(provisionSheet != null) {
    if (provisionSheet != null) {
      activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
  }
  provisionSheet?.let { ProvisionSheetDialog(sheet = it, onDismiss = viewModel::dismissProvisionSheet) }

  LaunchedEffect(bannerMessage) {
    val msg = bannerMessage
    if (msg != null) {
      snackbarHostState.showSnackbar(msg)
      viewModel.dismissBanner()
    }
  }

  if (selectedTab != DashboardTab.MONITOR) {
    BackHandler { viewModel.selectTab(DashboardTab.MONITOR) }
  }

  val enableBtLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
      viewModel.refreshCapabilities()
    }

  // API 29 needs no runtime permission prompts for BLE advertising.
  val requestBlePermissions = { viewModel.refreshCapabilities() }

  val requestEnableBluetooth = {
    enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isWideLayout = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      topBar = {
        TopAppBar(
          title = {
            Text(
              text = "S1 Key · BLE receiver",
              style = MaterialTheme.typography.titleLarge,
            )
          },
          colors =
            TopAppBarDefaults.topAppBarColors(
              containerColor = MaterialTheme.colorScheme.background,
              titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
        )
      },
      bottomBar = {
        if (!isWideLayout) {
          NavigationBar {
            DashboardTab.entries.forEach { tab ->
              val selected = selectedTab == tab
              NavigationBarItem(
                selected = selected,
                onClick = { viewModel.selectTab(tab) },
                modifier = Modifier.testTag("nav_tab_${tab.name}"),
                icon = {
                  Icon(
                    imageVector = tabIcon(tab, selected),
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label) },
              )
            }
          }
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (isWideLayout) {
          NavigationRail {
            DashboardTab.entries.forEach { tab ->
              val selected = selectedTab == tab
              NavigationRailItem(
                selected = selected,
                onClick = { viewModel.selectTab(tab) },
                modifier = Modifier.testTag("rail_tab_${tab.name}"),
                icon = {
                  Icon(
                    imageVector = tabIcon(tab, selected),
                    contentDescription = tab.label,
                  )
                },
                label = { Text(tab.label) },
              )
            }
          }
        }

        when (selectedTab) {
          DashboardTab.MONITOR ->
            MonitorTab(
              isWideLayout = isWideLayout,
              runtimeState = runtimeState,
              capabilities = capabilities,
              settings = settings,
              logs = logs,
              onToggleService = viewModel::toggleBleService,
              onRequestPermissions = requestBlePermissions,
              onEnableBluetooth = requestEnableBluetooth,
              onRefreshCapabilities = viewModel::refreshCapabilities,
              onSimulateUnlock = viewModel::runSelfTestUnlock,
              onSimulateReplay = viewModel::runSelfTestReplay,
              onCancelRun = viewModel::cancelRun,
              onClearLogs = viewModel::clearLogs,
              onCopyDiagnostics = viewModel::copyDiagnosticsReport,
            )
          DashboardTab.AUTH ->
            KeyAuthTab(
              fingerprint = runtimeState.keyFingerprint,
              keyStorageNote = runtimeState.keyStorageNote,
              isKeyRevoked = isKeyRevoked,
              remoteVerified = runtimeState.remoteVerified,
              lastAcceptedCounter = runtimeState.lastAcceptedCounter,
              onProvision = viewModel::provisionNewKey,
              onToggleRevoke = viewModel::toggleRevokeKey,
              onWipe = viewModel::wipeKey,
              onImportKey = viewModel::importKey,
            )
          DashboardTab.BRIDGE ->
            BridgeTab(
              settings = settings,
              errors = settingsErrors,
              probe = runtimeState.lastProbe,
              isProbing = isProbing,
              onSave = viewModel::saveSettings,
              onRunProbe = viewModel::runProbe,
              onSendTestUnlock = viewModel::runSelfTestUnlock,
              onSendTestLock = viewModel::runSelfTestLock,
            )
        }
      }
    }
  }
}

private fun tabIcon(tab: DashboardTab, selected: Boolean) =
  when (tab) {
    DashboardTab.MONITOR -> if (selected) Icons.Filled.Bluetooth else Icons.Outlined.Bluetooth
    DashboardTab.AUTH -> if (selected) Icons.Filled.Key else Icons.Outlined.Key
    DashboardTab.BRIDGE -> if (selected) Icons.Filled.Tune else Icons.Outlined.Tune
  }
