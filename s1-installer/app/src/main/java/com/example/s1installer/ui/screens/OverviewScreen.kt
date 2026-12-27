package com.example.s1installer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.s1installer.BundleState
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.InstallState
import com.example.s1installer.model.InstalledApp
import com.example.s1installer.model.KeyPresence
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.MetricCell
import com.example.s1installer.ui.components.PrimaryActionButton
import com.example.s1installer.ui.components.SecondaryActionButton
import com.example.s1installer.ui.components.SectionHeader
import com.example.s1installer.ui.components.SkeletonBlock
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.theme.AccentEmeraldBright
import com.example.s1installer.ui.theme.BgElevated
import com.example.s1installer.ui.theme.BorderHairline
import com.example.s1installer.ui.theme.DividerSubtle
import com.example.s1installer.ui.theme.StatusAmber
import com.example.s1installer.ui.theme.StatusCrimson
import com.example.s1installer.ui.theme.TextMuted
import com.example.s1installer.ui.theme.TextPrimary
import com.example.s1installer.ui.theme.TextSecondary
import com.example.s1installer.ui.theme.monoStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun OverviewScreen(
  state: InstallState,
  bundle: BundleState,
  snapshot: DiagnosticSnapshot?,
  lastUpdatedMs: Long?,
  isBusy: Boolean,
  onConnect: () -> Unit,
  onRetry: () -> Unit,
  onUpdateKey: () -> Unit,
  onRetryBundle: () -> Unit,
  onOpenOlaKey: () -> Unit,
  onExitToOla: () -> Unit,
  onOpenApp: (String) -> Unit,
  onNavigateHealth: () -> Unit,
  onNavigateApps: () -> Unit,
) {
  val connected = state as? InstallState.Connected
  val isConnecting = state is InstallState.Connecting || state is InstallState.UpdatingKey || state is InstallState.Rescanning
  val bundleReady = bundle is BundleState.Ready
  val olaKeyPresent = connected?.installedApps?.any { it.isOlaKey } == true

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1. Connection Hero Card (single primary green button on screen when disconnected)
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
          Box(
            modifier = Modifier
              .size(36.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(BgElevated)
              .border(1.dp, BorderHairline, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              AppIcons.Wifi,
              contentDescription = null,
              tint = if (connected != null) AccentEmeraldBright else TextSecondary,
              modifier = Modifier.size(18.dp),
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = when (state) {
                is InstallState.Connected -> "Scooter Linked"
                InstallState.Connecting -> "Scanning hotspot"
                InstallState.UpdatingKey -> "Installing Ola Key"
                InstallState.Rescanning -> "Scanning packages"
                is InstallState.Failed -> "Connection issue"
                InstallState.Idle -> "Ready to link"
              },
              style = MaterialTheme.typography.titleMedium,
              color = TextPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = when (state) {
                is InstallState.Connected -> state.ip
                is InstallState.Failed -> state.message
                else -> "gRPC :50005 · ADB :5555"
              },
              style = if (state is InstallState.Connected) monoStyle(12.5f) else MaterialTheme.typography.bodySmall,
              color = if (state is InstallState.Failed) StatusCrimson else TextSecondary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Spacer(Modifier.width(8.dp))
        StatusBadge(
          label = when (state) {
            is InstallState.Connected -> "Live"
            InstallState.Connecting, InstallState.UpdatingKey, InstallState.Rescanning -> "Busy"
            is InstallState.Failed -> "Error"
            InstallState.Idle -> "Offline"
          },
          tone = when (state) {
            is InstallState.Connected -> BadgeTone.HEALTHY
            InstallState.Connecting, InstallState.UpdatingKey, InstallState.Rescanning -> BadgeTone.WARM
            is InstallState.Failed -> BadgeTone.HOT
            InstallState.Idle -> BadgeTone.NEUTRAL
          },
        )
      }

      Spacer(Modifier.height(12.dp))
      if (isConnecting) {
        SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 10.dp)
        Spacer(Modifier.height(6.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(0.6f), height = 10.dp)
        Spacer(Modifier.height(12.dp))
      } else if (lastUpdatedMs != null) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(lastUpdatedMs))
        Text(
          "Last updated $ts · Hotspot RAM bind-mount active",
          style = MaterialTheme.typography.bodySmall,
          color = TextMuted,
        )
        Spacer(Modifier.height(12.dp))
      } else if (state is InstallState.Idle) {
        Text(
          "Enable this phone's Wi-Fi hotspot and connect the scooter head unit before linking.",
          style = MaterialTheme.typography.bodySmall,
          color = TextSecondary,
        )
        Spacer(Modifier.height(12.dp))
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (connected == null) {
          PrimaryActionButton(
            label = if (state is InstallState.Failed) "Retry Connect" else "Connect to Scooter",
            onClick = if (state is InstallState.Failed) onRetry else onConnect,
            enabled = !isBusy,
            icon = AppIcons.Wifi,
            modifier = Modifier.weight(1f),
          )
        } else {
          SecondaryActionButton(
            label = "Reconnect",
            onClick = onConnect,
            enabled = !isBusy,
            icon = AppIcons.Refresh,
            modifier = Modifier.weight(1f),
          )
          SecondaryActionButton(
            label = "Ola Screen",
            onClick = onExitToOla,
            enabled = !isBusy,
            icon = AppIcons.Home,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    // 2. Bundled s1-key-lite.apk Card
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
          Box(
            modifier = Modifier
              .size(34.dp)
              .clip(RoundedCornerShape(8.dp))
              .background(BgElevated)
              .border(1.dp, BorderHairline, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(AppIcons.Key, contentDescription = null, tint = TextPrimary, modifier = Modifier.size(16.dp))
          }
          Column(modifier = Modifier.weight(1f)) {
            Text("Ola Key Companion", style = MaterialTheme.typography.titleMedium, color = TextPrimary, maxLines = 1)
            val bundleDesc = when (bundle) {
              is BundleState.Preparing -> "Preparing s1-key-lite.apk"
              is BundleState.Ready -> "Bundled v${bundle.apk.versionName} (${bundle.apk.versionCode})"
              is BundleState.Error -> bundle.message
            }
            Text(
              bundleDesc,
              style = if (bundle is BundleState.Ready) monoStyle(12f) else MaterialTheme.typography.bodySmall,
              color = if (bundle is BundleState.Error) StatusCrimson else TextSecondary,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        val presence = connected?.keyPresence
        if (presence != null) {
          StatusBadge(
            label = when (presence) {
              KeyPresence.Absent -> "Missing"
              is KeyPresence.Outdated -> "Update"
              KeyPresence.UpToDate -> "Current"
              is KeyPresence.NewerOnScooter -> "Newer"
              KeyPresence.VersionUnknown -> "Installed"
              is KeyPresence.ScanFailed -> "Scan err"
            },
            tone = when (presence) {
              KeyPresence.UpToDate, is KeyPresence.NewerOnScooter -> BadgeTone.HEALTHY
              is KeyPresence.Outdated -> BadgeTone.WARM
              is KeyPresence.ScanFailed -> BadgeTone.HOT
              else -> BadgeTone.NEUTRAL
            },
          )
        }
      }

      if (bundle is BundleState.Preparing) {
        Spacer(Modifier.height(10.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 8.dp)
      }
      if (bundle is BundleState.Error) {
        Spacer(Modifier.height(10.dp))
        SecondaryActionButton(
          label = "Retry preparing package",
          onClick = onRetryBundle,
          icon = AppIcons.Refresh,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      Spacer(Modifier.height(12.dp))
      val installLabel = when (val kp = connected?.keyPresence) {
        null -> "Install Ola Key"
        KeyPresence.Absent -> "Install Ola Key"
        is KeyPresence.Outdated -> "Update (v${kp.installedVersionCode} -> v${kp.bundledVersionCode})"
        KeyPresence.UpToDate -> "Reinstall Ola Key"
        is KeyPresence.NewerOnScooter -> "Up to date (newer)"
        KeyPresence.VersionUnknown -> "Update Ola Key"
        is KeyPresence.ScanFailed -> "Retry Scan"
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (connected != null) {
          PrimaryActionButton(
            label = installLabel,
            onClick = onUpdateKey,
            enabled = bundleReady && !isBusy,
            icon = AppIcons.Download,
            modifier = Modifier.weight(1f),
          )
        } else {
          SecondaryActionButton(
            label = installLabel,
            onClick = onUpdateKey,
            enabled = false,
            icon = AppIcons.Download,
            modifier = Modifier.weight(1f),
          )
        }
        SecondaryActionButton(
          label = "Open",
          onClick = onOpenOlaKey,
          enabled = olaKeyPresent && !isBusy,
          icon = AppIcons.ExternalLink,
        )
      }
    }

    // 3. 4-Cell Customer Snapshot Strip
    SectionHeader(
      title = "Vehicle Snapshot",
      trailing = {
        Text(
          "Health details",
          style = MaterialTheme.typography.labelMedium,
          color = AccentEmeraldBright,
          modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onNavigateHealth)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        )
      },
    )
    val batPct = snapshot?.battery?.levelPct
    val batHealth = snapshot?.battery?.health?.ifBlank { null }
    val motorTemp = snapshot?.health?.motorTempC
    val mcuTemp = snapshot?.health?.mcuTempC
    val cpuTemp = snapshot?.health?.cpuTempC
    val frontPsi = snapshot?.health?.frontPsi
    val rearPsi = snapshot?.health?.rearPsi

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell(
          label = "Battery Charge",
          value = batPct?.let { "$it%" } ?: "--",
          subLabel = snapshot?.battery?.status?.ifBlank { null } ?: if (connected != null) "Awaiting HAL" else "Offline",
          valueColor = if (batPct != null && batPct <= 20) StatusAmber else TextPrimary,
          modifier = Modifier.weight(1f),
          onClick = onNavigateHealth,
        )
        MetricCell(
          label = "Battery Health",
          value = snapshot?.health?.sohPercent?.let { "${it.toInt()}%" } ?: batHealth ?: "--",
          subLabel = snapshot?.health?.cycleCount?.let { "$it cycles" } ?: "Awaiting BMS",
          modifier = Modifier.weight(1f),
          onClick = onNavigateHealth,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell(
          label = "Motor & MCU",
          value = motorTemp?.let { "${"%.0f".format(Locale.US, it)}°C" }
            ?: cpuTemp?.let { "SoC ${"%.0f".format(Locale.US, it)}°C" }
            ?: "--",
          subLabel = mcuTemp?.let { "MCU ${"%.0f".format(Locale.US, it)}°C" } ?: "Awaiting BMS/CAN",
          modifier = Modifier.weight(1f),
          onClick = onNavigateHealth,
        )
        MetricCell(
          label = "Tire Pressure",
          value = if (frontPsi != null && rearPsi != null) "${"%.0f".format(Locale.US, frontPsi)}/${"%.0f".format(Locale.US, rearPsi)}" else "--",
          subLabel = if (frontPsi != null) "F/R PSI" else "Awaiting TPMS",
          modifier = Modifier.weight(1f),
          onClick = onNavigateHealth,
        )
      }
    }

    // 4. Quick Installed Apps Preview
    HairlineCard {
      SectionHeader(
        title = "Installed Packages",
        trailing = {
          Text(
            "Manage all",
            style = MaterialTheme.typography.labelMedium,
            color = AccentEmeraldBright,
            modifier = Modifier
              .clip(RoundedCornerShape(6.dp))
              .clickable(onClick = onNavigateApps)
              .padding(horizontal = 8.dp, vertical = 6.dp),
          )
        },
      )
      Spacer(Modifier.height(6.dp))
      val apps = connected?.installedApps.orEmpty()
      if (connected == null) {
        Text(
          "Connect to list and manage sideloaded apps on the scooter.",
          style = MaterialTheme.typography.bodySmall,
          color = TextMuted,
        )
      } else if (apps.isEmpty()) {
        val kp = connected.keyPresence
        Text(
          if (kp is KeyPresence.ScanFailed) "Scan failed: ${kp.reason}" else "No third-party apps installed.",
          style = MaterialTheme.typography.bodySmall,
          color = if (kp is KeyPresence.ScanFailed) StatusCrimson else TextMuted,
        )
      } else {
        apps.take(4).forEachIndexed { idx, app ->
          QuickAppRow(app = app, enabled = !isBusy, onOpen = { onOpenApp(app.packageName) })
          if (idx < apps.take(4).lastIndex) {
            HorizontalDivider(color = DividerSubtle, thickness = 1.dp)
          }
        }
        if (apps.size > 4) {
          Spacer(Modifier.height(6.dp))
          Text(
            "+${apps.size - 4} more packages in Apps",
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
          )
        }
      }
    }
  }
}

@Composable
private fun QuickAppRow(app: InstalledApp, enabled: Boolean, onOpen: () -> Unit) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          app.label,
          style = MaterialTheme.typography.bodyLarge,
          color = TextPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (app.isOlaKey) {
          StatusBadge("Key", BadgeTone.HEALTHY, showDot = false)
        }
      }
      Text(
        app.packageName,
        style = monoStyle(11f),
        color = TextMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    SecondaryActionButton(
      label = "Open",
      onClick = onOpen,
      enabled = enabled,
    )
  }
}
