package com.example.s1installer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.s1installer.auth.AdminGate
import com.example.s1installer.model.InstallState
import com.example.s1installer.ui.AdbTerminalViewModel
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.MoveOsSegmentedNav
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.components.TintedIconCircle
import com.example.s1installer.ui.components.rememberReducedMotion
import com.example.s1installer.ui.registerTap
import com.example.s1installer.ui.screens.AppsScreen
import com.example.s1installer.ui.screens.ConsoleScreen
import com.example.s1installer.ui.screens.HealthScreen
import com.example.s1installer.ui.screens.OverviewScreen
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionNormalMs
import com.example.s1installer.ui.theme.MoveOsThemePalette
import com.example.s1installer.ui.theme.OlaKeyManagerTheme
import com.example.s1installer.ui.theme.ThemePreferences
import com.example.s1installer.ui.theme.monoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class AppTab(val label: String, val icon: ImageVector) {
  OVERVIEW("Home", AppIcons.ScooterDisplay),
  HEALTH("Health", AppIcons.DiagnosticPulse),
  APPS("Apps", AppIcons.Grid),
}

private const val VERSION_LABEL = "Version 1.1.0"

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
    val initialDark = ThemePreferences.isDarkMode(this)
    enableEdgeToEdge(
      statusBarStyle = if (initialDark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
      navigationBarStyle = if (initialDark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
    )
    setContent {
      var isDarkMode by remember { mutableStateOf(initialDark) }
      val reduced = rememberReducedMotion()

      LaunchedEffect(isDarkMode) {
        enableEdgeToEdge(
          statusBarStyle = if (isDarkMode) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
          navigationBarStyle = if (isDarkMode) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
      }

      OlaKeyManagerTheme(darkTheme = isDarkMode, reducedMotion = reduced) {
        AppRoot(
          viewModel = viewModel,
          terminalViewModel = terminalViewModel,
          isDarkMode = isDarkMode,
          onToggleTheme = {
            val next = !isDarkMode
            isDarkMode = next
            ThemePreferences.setDarkMode(this@MainActivity, next)
          },
        )
      }
    }
  }
}

@Composable
private fun AppRoot(
  viewModel: InstallerViewModel,
  terminalViewModel: AdbTerminalViewModel,
  isDarkMode: Boolean,
  onToggleTheme: () -> Unit,
) {
  val palette = MoveOsThemePalette
  val state by viewModel.state.collectAsStateWithLifecycle()
  val bundle by viewModel.bundle.collectAsStateWithLifecycle()
  val snapshot by viewModel.diagnostics.collectAsStateWithLifecycle()
  val isRefreshing by viewModel.isRefreshingDiagnostics.collectAsStateWithLifecycle()
  val lastUpdatedMs by viewModel.lastUpdatedMs.collectAsStateWithLifecycle()
  val safetyChecks by viewModel.safetyChecks.collectAsStateWithLifecycle()
  val isRunningSelfCheck by viewModel.isRunningSelfCheck.collectAsStateWithLifecycle()
  val screenshotBytes by viewModel.screenshotBytes.collectAsStateWithLifecycle()
  val isTakingScreenshot by viewModel.isTakingScreenshot.collectAsStateWithLifecycle()

  var activeTab by remember { mutableStateOf(AppTab.OVERVIEW) }
  var showConsole by remember { mutableStateOf(false) }
  var taps by remember { mutableStateOf(emptyList<Long>()) }
  var showPasswordDialog by remember { mutableStateOf(false) }

  val context = LocalContext.current
  val reduced = rememberReducedMotion()
  val busy = viewModel.isBusy()
  val isConnected = state is InstallState.Connected

  val navItems = remember { AppTab.entries.map { it.label to it.icon } }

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

  val triggerCopyReport = {
    val text = viewModel.buildHealthReportText()
    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cb.setPrimaryClip(ClipData.newPlainText("Ola Scooter Health Report", text))
    Toast.makeText(context, "Health report copied", Toast.LENGTH_SHORT).show()
  }

  val triggerShareReport = {
    val text = viewModel.buildHealthReportText()
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, "Ola Scooter Health Report")
      putExtra(Intent.EXTRA_TEXT, text)
    }
    try {
      context.startActivity(Intent.createChooser(shareIntent, "Share health report"))
    } catch (_: Exception) {
      Toast.makeText(context, "Couldn't open share sheet", Toast.LENGTH_SHORT).show()
    }
  }

  if (showConsole) {
    BackHandler { showConsole = false }
  } else if (activeTab != AppTab.OVERVIEW) {
    BackHandler { activeTab = AppTab.OVERVIEW }
  }

  Scaffold(
    containerColor = palette.bgCanvas,
    contentColor = palette.textPrimary,
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      if (!showConsole) {
        Column(modifier = Modifier.fillMaxWidth().background(palette.bgCanvas)) {
          // Clean MoveOS top header with brand icon, title, status pill & sun/moon theme toggle
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.weight(1f),
            ) {
              TintedIconCircle(
                icon = AppIcons.KeyFob,
                tint = palette.accent,
                containerColor = palette.accentSoft,
                borderColor = palette.accentBorder,
                size = 34.dp,
                iconSize = 17.dp,
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  "Ola Key Manager",
                  style = MaterialTheme.typography.titleMedium,
                  color = palette.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (isConnected) {
                  Text(
                    "Scooter linked",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.connectedFg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              StatusBadge(
                label = if (isConnected) "Connected" else "Offline",
                tone = if (isConnected) BadgeTone.HEALTHY else BadgeTone.WARM,
              )
              IconButton(
                onClick = onToggleTheme,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("theme_toggle_button"),
              ) {
                Box(
                  modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(palette.bgSurface)
                    .border(1.dp, palette.borderHairline, CircleShape),
                  contentAlignment = Alignment.Center,
                ) {
                  AnimatedContent(
                    targetState = isDarkMode,
                    transitionSpec = {
                      (fadeIn(tween(if (reduced) 0 else 180)) + scaleIn(initialScale = 0.8f)) togetherWith
                        fadeOut(tween(if (reduced) 0 else 140))
                    },
                    label = "themeToggleIcon",
                  ) { dark ->
                    Icon(
                      imageVector = if (dark) AppIcons.Sun else AppIcons.Moon,
                      contentDescription = if (dark) "Switch to light mode" else "Switch to dark mode",
                      tint = palette.textPrimary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }

          // Spacious 3-tab MoveOS segmented pill navigation
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp)
              .padding(bottom = 10.dp),
            contentAlignment = Alignment.Center,
          ) {
            MoveOsSegmentedNav(
              items = navItems,
              selectedIndex = activeTab.ordinal,
              onSelect = { idx -> activeTab = AppTab.entries[idx] },
              modifier = Modifier.widthIn(max = 600.dp),
            )
          }
        }
      }
    },
    bottomBar = {
      if (!showConsole) {
        Column(modifier = Modifier.fillMaxWidth().background(palette.bgCanvas)) {
          HorizontalDivider(color = palette.dividerSubtle)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 48.dp)
              .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
          ) {
            Text(
              VERSION_LABEL,
              style = MaterialTheme.typography.labelSmall,
              color = palette.textMuted,
              modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .heightIn(min = 48.dp)
                .clickable {
                  val res = registerTap(taps, System.currentTimeMillis())
                  if (res.triggered) {
                    taps = emptyList()
                    showPasswordDialog = true
                  } else {
                    taps = res.taps
                  }
                }
                .padding(vertical = 14.dp, horizontal = 16.dp)
                .testTag("version_footer_trigger"),
            )
          }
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
      if (showConsole) {
        ConsoleScreen(
          viewModel = viewModel,
          terminal = terminalViewModel,
          state = state,
          onBack = { showConsole = false },
          modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
        )
      } else {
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
              onExportReport = triggerExportReport,
            )
            AppTab.HEALTH -> HealthScreen(
              snapshot = snapshot,
              isConnected = isConnected,
              isRefreshing = isRefreshing,
              safetyChecks = safetyChecks,
              isRunningSelfCheck = isRunningSelfCheck,
              isTakingScreenshot = isTakingScreenshot,
              screenshotBytes = screenshotBytes,
              onRefresh = viewModel::refreshDiagnostics,
              onRunSelfCheck = viewModel::runSelfCheck,
              onCopyReport = triggerCopyReport,
              onShareReport = triggerShareReport,
              onExportReport = triggerExportReport,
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
          }
        }
      }
    }
  }

  if (showPasswordDialog) {
    PasswordDialog(
      onDismiss = { showPasswordDialog = false },
      onSuccess = {
        showPasswordDialog = false
        showConsole = true
      },
    )
  }
}

@Composable
private fun PasswordDialog(onDismiss: () -> Unit, onSuccess: () -> Unit) {
  val palette = MoveOsThemePalette
  var input by remember { mutableStateOf("") }
  var wrong by remember { mutableStateOf(false) }
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 24.dp),
      shape = RoundedCornerShape(20.dp),
      color = palette.bgSurface,
      border = BorderStroke(1.dp, palette.borderHairline),
      shadowElevation = 0.dp,
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          "Mechanic Mode",
          style = MaterialTheme.typography.titleLarge,
          color = palette.textPrimary,
        )
        OutlinedTextField(
          value = input,
          onValueChange = {
            input = it
            wrong = false
          },
          label = { Text("Password", color = palette.textSecondary) },
          singleLine = true,
          isError = wrong,
          supportingText = { if (wrong) Text("Wrong password", color = palette.destructiveFg) },
          visualTransformation = PasswordVisualTransformation(),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.borderHairline,
            focusedContainerColor = palette.bgElevated,
            unfocusedContainerColor = palette.bgElevated,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            cursorColor = palette.accent,
          ),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(onClick = onDismiss) {
            Text("Cancel", color = palette.textSecondary)
          }
          TextButton(onClick = { if (AdminGate.check(input)) onSuccess() else wrong = true }) {
            Text("Unlock", color = palette.accent)
          }
        }
      }
    }
  }
}
