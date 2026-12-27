package com.example.s1installer

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.s1installer.auth.AdminGate
import com.example.s1installer.model.InstallState
import com.example.s1installer.ui.AdbTerminalViewModel
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.rememberReducedMotion
import com.example.s1installer.ui.registerTap
import com.example.s1installer.ui.screens.AppsScreen
import com.example.s1installer.ui.screens.ConsoleScreen
import com.example.s1installer.ui.screens.HealthScreen
import com.example.s1installer.ui.screens.OverviewScreen
import com.example.s1installer.ui.theme.AccentEmeraldBright
import com.example.s1installer.ui.theme.BgCanvas
import com.example.s1installer.ui.theme.BgElevated
import com.example.s1installer.ui.theme.BgSurface
import com.example.s1installer.ui.theme.BorderHairline
import com.example.s1installer.ui.theme.DividerSubtle
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionNormalMs
import com.example.s1installer.ui.theme.OlaKeyManagerTheme
import com.example.s1installer.ui.theme.StatusCrimson
import com.example.s1installer.ui.theme.TextMuted
import com.example.s1installer.ui.theme.TextPrimary
import com.example.s1installer.ui.theme.TextSecondary
import com.example.s1installer.ui.theme.monoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AppTab(val label: String, val icon: ImageVector) {
  OVERVIEW("Overview", AppIcons.Home),
  HEALTH("Health", AppIcons.Activity),
  APPS("Apps", AppIcons.Grid),
  CONSOLE("Console", AppIcons.Terminal),
}

private const val VERSION_LABEL = "v2.0 · Ola Key Manager"

class MainActivity : ComponentActivity() {
  private val viewModel: InstallerViewModel by viewModels()
  private val terminalViewModel: AdbTerminalViewModel by viewModels {
    object : ViewModelProvider.Factory {
      @Suppress("UNCHECKED_CAST")
      override fun <T : ViewModel> create(modelClass: Class<T>): T = AdbTerminalViewModel(viewModel.client) as T
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      OlaKeyManagerTheme {
        AppRoot(viewModel, terminalViewModel)
      }
    }
  }
}

@Composable
private fun AppRoot(viewModel: InstallerViewModel, terminalViewModel: AdbTerminalViewModel) {
  val state by viewModel.state.collectAsStateWithLifecycle()
  val bundle by viewModel.bundle.collectAsStateWithLifecycle()
  val snapshot by viewModel.diagnostics.collectAsStateWithLifecycle()
  val isRefreshing by viewModel.isRefreshingDiagnostics.collectAsStateWithLifecycle()
  val lastUpdatedMs by viewModel.lastUpdatedMs.collectAsStateWithLifecycle()
  val selectedMode by viewModel.selectedRideMode.collectAsStateWithLifecycle()
  val safetyChecks by viewModel.safetyChecks.collectAsStateWithLifecycle()
  val isRunningSelfCheck by viewModel.isRunningSelfCheck.collectAsStateWithLifecycle()
  val screenshotBytes by viewModel.screenshotBytes.collectAsStateWithLifecycle()
  val isTakingScreenshot by viewModel.isTakingScreenshot.collectAsStateWithLifecycle()

  var activeTab by remember { mutableStateOf(AppTab.OVERVIEW) }
  var taps by remember { mutableStateOf(emptyList<Long>()) }
  var showPasswordDialog by remember { mutableStateOf(false) }

  val context = LocalContext.current
  val reduced = rememberReducedMotion()
  val busy = viewModel.isBusy()
  val isConnected = state is InstallState.Connected

  LaunchedEffect(Unit) {
    viewModel.notices.collect { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }
  }

  val reportExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
    if (uri == null) {
      Toast.makeText(context, "Export cancelled", Toast.LENGTH_SHORT).show()
    } else {
      try {
        val text = viewModel.buildHealthReportText()
        context.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        Toast.makeText(context, "Health report exported", Toast.LENGTH_SHORT).show()
      } catch (e: Exception) {
        Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
      }
    }
  }

  val triggerExportReport = {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
    reportExporter.launch("ola-health-report-$stamp.txt")
  }

  if (activeTab != AppTab.OVERVIEW) {
    BackHandler { activeTab = AppTab.OVERVIEW }
  }

  Scaffold(
    containerColor = BgCanvas,
    contentColor = TextPrimary,
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      Column(modifier = Modifier.fillMaxWidth().background(BgCanvas)) {
        // Brand bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
              modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(BgElevated)
                .border(1.dp, BorderHairline, RoundedCornerShape(7.dp)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(AppIcons.Key, contentDescription = null, tint = AccentEmeraldBright, modifier = Modifier.size(15.dp))
            }
            Text(
              "Ola Key Manager",
              style = MaterialTheme.typography.titleLarge,
              color = TextPrimary,
              maxLines = 1,
            )
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .background(BgSurface)
              .border(1.dp, BorderHairline, RoundedCornerShape(6.dp))
              .padding(horizontal = 8.dp, vertical = 4.dp),
          ) {
            Box(
              modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (isConnected) AccentEmeraldBright else TextMuted),
            )
            Text(
              if (isConnected) (state as InstallState.Connected).ip else "Offline",
              style = monoStyle(11f, FontWeight.Medium),
              color = if (isConnected) TextPrimary else TextMuted,
              maxLines = 1,
            )
          }
        }

        // Top 4-view navigation bar
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          AppTab.entries.forEach { tab ->
            val selected = tab == activeTab
            Column(
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { activeTab = tab }
                .padding(top = 6.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.Center,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
              ) {
                Icon(
                  tab.icon,
                  contentDescription = tab.label,
                  tint = if (selected) TextPrimary else TextMuted,
                  modifier = Modifier.size(14.dp),
                )
                Text(
                  tab.label,
                  style = MaterialTheme.typography.labelMedium,
                  color = if (selected) TextPrimary else TextMuted,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Spacer(Modifier.height(7.dp))
              Box(
                modifier = Modifier
                  .width(if (selected) 36.dp else 0.dp)
                  .height(2.dp)
                  .background(AccentEmeraldBright),
              )
            }
          }
        }
        HorizontalDivider(color = DividerSubtle)
      }
    },
    bottomBar = {
      Column(modifier = Modifier.fillMaxWidth().background(BgCanvas)) {
        HorizontalDivider(color = DividerSubtle)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            VERSION_LABEL,
            style = monoStyle(11f),
            color = TextMuted,
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .clickable {
                val res = registerTap(taps, System.currentTimeMillis())
                if (res.triggered) {
                  taps = emptyList()
                  showPasswordDialog = true
                } else {
                  taps = res.taps
                }
              }
              .padding(vertical = 8.dp, horizontal = 4.dp),
          )
          Text(
            "gRPC :50005 · ADB :5555",
            style = monoStyle(10.5f),
            color = TextMuted,
          )
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Crossfade(
        targetState = activeTab,
        animationSpec = tween(if (reduced) 0 else MotionNormalMs, easing = MotionEase),
        modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        label = "mainTabFade",
      ) { tab ->
        when (tab) {
          AppTab.OVERVIEW -> OverviewScreen(
            state = state,
            bundle = bundle,
            snapshot = snapshot,
            lastUpdatedMs = lastUpdatedMs,
            isBusy = busy,
            onConnect = viewModel::connect,
            onRetry = viewModel::retry,
            onUpdateKey = viewModel::updateKey,
            onRetryBundle = viewModel::prepareBundle,
            onOpenOlaKey = viewModel::openOlaKey,
            onExitToOla = viewModel::exit,
            onOpenApp = viewModel::openApp,
            onNavigateHealth = { activeTab = AppTab.HEALTH },
            onNavigateApps = { activeTab = AppTab.APPS },
          )
          AppTab.HEALTH -> HealthScreen(
            snapshot = snapshot,
            isConnected = isConnected,
            isRefreshing = isRefreshing,
            selectedMode = selectedMode,
            safetyChecks = safetyChecks,
            isRunningSelfCheck = isRunningSelfCheck,
            isTakingScreenshot = isTakingScreenshot,
            screenshotBytes = screenshotBytes,
            onSelectMode = viewModel::selectRideMode,
            onRefresh = viewModel::refreshDiagnostics,
            onRunSelfCheck = viewModel::runSelfCheck,
            onExportReport = triggerExportReport,
            onOpenConsole = { activeTab = AppTab.CONSOLE },
            onTakeScreenshot = viewModel::captureScreenshot,
            onClearScreenshot = viewModel::clearScreenshot,
            onApplyServMode = viewModel::applyServMode,
            onRebootDashboard = viewModel::rebootDashboard,
            onOpenSetting = viewModel::openSettings,
          )
          AppTab.APPS -> AppsScreen(
            state = state,
            isBusy = busy,
            onRescan = viewModel::rescan,
            onConnect = viewModel::connect,
            onOpenApp = viewModel::openApp,
            onForceStop = viewModel::forceStopApp,
            onGrantOverlay = viewModel::grantOverlayPermissions,
            onGrantPermissions = viewModel::grantHeadUnitPermissions,
            onClearData = viewModel::clearAppData,
            onUninstall = viewModel::uninstallApp,
          )
          AppTab.CONSOLE -> ConsoleScreen(
            viewModel = viewModel,
            terminal = terminalViewModel,
            state = state,
          )
        }
      }
    }
  }

  if (showPasswordDialog) {
    PasswordDialog(
      onDismiss = { showPasswordDialog = false },
      onSuccess = {
        showPasswordDialog = false
        activeTab = AppTab.CONSOLE
      },
    )
  }
}

@Composable
private fun PasswordDialog(onDismiss: () -> Unit, onSuccess: () -> Unit) {
  var input by remember { mutableStateOf("") }
  var wrong by remember { mutableStateOf(false) }
  AlertDialog(
    containerColor = BgSurface,
    titleContentColor = TextPrimary,
    textContentColor = TextSecondary,
    onDismissRequest = onDismiss,
    title = { Text("Mechanic Mode") },
    text = {
      OutlinedTextField(
        value = input,
        onValueChange = {
          input = it
          wrong = false
        },
        label = { Text("Password", color = TextSecondary) },
        singleLine = true,
        isError = wrong,
        supportingText = { if (wrong) Text("Wrong password", color = StatusCrimson) },
        visualTransformation = PasswordVisualTransformation(),
        colors = OutlinedTextFieldDefaults.colors(
          focusedBorderColor = BorderHairline,
          unfocusedBorderColor = BorderHairline,
          focusedContainerColor = BgElevated,
          unfocusedContainerColor = BgElevated,
          focusedTextColor = TextPrimary,
          unfocusedTextColor = TextPrimary,
        ),
        shape = RoundedCornerShape(8.dp),
      )
    },
    confirmButton = {
      TextButton(onClick = { if (AdminGate.check(input)) onSuccess() else wrong = true }) {
        Text("Unlock", color = AccentEmeraldBright)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
    },
  )
}
