package com.example.s1installer.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.s1installer.model.InstallState
import com.example.s1installer.model.InstalledApp
import com.example.s1installer.model.KeyPresence
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.PrimaryActionButton
import com.example.s1installer.ui.components.SecondaryActionButton
import com.example.s1installer.ui.components.SkeletonBlock
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.theme.BgCanvas
import com.example.s1installer.ui.theme.BgElevated
import com.example.s1installer.ui.theme.BgSurface
import com.example.s1installer.ui.theme.BorderHairline
import com.example.s1installer.ui.theme.DividerSubtle
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionFastMs
import com.example.s1installer.ui.theme.StatusAmber
import com.example.s1installer.ui.theme.StatusCrimson
import com.example.s1installer.ui.theme.StatusCrimsonBorder
import com.example.s1installer.ui.theme.StatusCrimsonSubtle
import com.example.s1installer.ui.theme.TextMuted
import com.example.s1installer.ui.theme.TextPrimary
import com.example.s1installer.ui.theme.TextSecondary
import com.example.s1installer.ui.theme.monoStyle

@Composable
fun AppsScreen(
  state: InstallState,
  isBusy: Boolean,
  onRescan: () -> Unit,
  onConnect: () -> Unit,
  onOpenApp: (String) -> Unit,
  onForceStop: (String) -> Unit,
  onGrantOverlay: (String) -> Unit,
  onGrantPermissions: (String) -> Unit,
  onClearData: (String) -> Unit,
  onUninstall: (String) -> Unit,
) {
  val connected = state as? InstallState.Connected
  val isScanning = state is InstallState.Rescanning
  var query by remember { mutableStateOf("") }
  var managingApp by remember { mutableStateOf<InstalledApp?>(null) }
  var confirmUninstall by remember { mutableStateOf<InstalledApp?>(null) }
  var confirmClear by remember { mutableStateOf<InstalledApp?>(null) }

  val filteredApps = remember(connected?.installedApps, query) {
    val all = connected?.installedApps.orEmpty()
    if (query.isBlank()) all
    else all.filter {
      it.label.contains(query, ignoreCase = true) || it.packageName.contains(query, ignoreCase = true)
    }
  }

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 14.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    HairlineCard {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Third-Party Apps", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
          Text(
            if (connected != null) "${connected.installedApps.size} packages via pm list packages -3 -f" else "Connect scooter to browse apps",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
        Spacer(Modifier.width(8.dp))
        if (connected != null) {
          PrimaryActionButton(
            label = "Rescan",
            onClick = onRescan,
            enabled = !isBusy,
            icon = AppIcons.Refresh,
          )
        } else {
          PrimaryActionButton(
            label = "Connect",
            onClick = onConnect,
            enabled = !isBusy,
            icon = AppIcons.Wifi,
          )
        }
      }

      if (connected != null) {
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("Search name or package ID", color = TextMuted) },
          leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp)) },
          singleLine = true,
          shape = RoundedCornerShape(8.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = BorderHairline,
            unfocusedBorderColor = BorderHairline,
            focusedContainerColor = BgElevated,
            unfocusedContainerColor = BgElevated,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary,
            cursorColor = TextPrimary,
          ),
          modifier = Modifier.fillMaxWidth(),
        )
      }
    }

    if (isScanning) {
      HairlineCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          repeat(4) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              SkeletonBlock(modifier = Modifier.fillMaxWidth(0.45f), height = 14.dp)
              SkeletonBlock(modifier = Modifier.fillMaxWidth(0.8f), height = 10.dp)
            }
          }
        }
      }
    } else if (connected == null) {
      HairlineCard {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text("No scooter connected", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
          Text(
            "Once connected over the phone hotspot, you can launch, force stop, grant overlay & head-unit permissions, clear data, or uninstall any sideloaded package.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
          )
        }
      }
    } else if (connected.keyPresence is KeyPresence.ScanFailed) {
      HairlineCard(borderColor = StatusCrimsonBorder, containerColor = StatusCrimsonSubtle) {
        Text(
          "Package scan failed: ${connected.keyPresence.reason}",
          style = MaterialTheme.typography.bodySmall,
          color = StatusCrimson,
        )
      }
    } else if (filteredApps.isEmpty()) {
      HairlineCard {
        Text(
          if (query.isBlank()) "No third-party packages found on the scooter." else "No packages match \"$query\".",
          style = MaterialTheme.typography.bodySmall,
          color = TextMuted,
        )
      }
    } else {
      HairlineCard {
        filteredApps.forEachIndexed { idx, app ->
          Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                  Text(
                    app.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (app.isOlaKey) {
                    StatusBadge("Ola Key", BadgeTone.HEALTHY, showDot = false)
                  }
                }
                Text(
                  app.packageName,
                  style = monoStyle(11.5f),
                  color = TextSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              SecondaryActionButton(
                label = "Open",
                onClick = { onOpenApp(app.packageName) },
                enabled = !isBusy,
                icon = AppIcons.ExternalLink,
                modifier = Modifier.weight(1f),
              )
              SecondaryActionButton(
                label = "Manage",
                onClick = { managingApp = app },
                enabled = !isBusy,
                icon = AppIcons.Sliders,
                modifier = Modifier.weight(1f),
              )
            }
          }
          if (idx < filteredApps.lastIndex) {
            HorizontalDivider(color = DividerSubtle, thickness = 1.dp)
          }
        }
      }
    }
  }

  managingApp?.let { app ->
    Dialog(
      onDismissRequest = { managingApp = null },
      properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
      AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(MotionFastMs, easing = MotionEase)) + scaleIn(initialScale = 0.96f, animationSpec = tween(MotionFastMs, easing = MotionEase)),
        exit = fadeOut(tween(MotionFastMs)) + scaleOut(targetScale = 0.96f, animationSpec = tween(MotionFastMs)),
      ) {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
          shape = RoundedCornerShape(12.dp),
          color = BgSurface,
          border = BorderStroke(1.dp, BorderHairline),
          shadowElevation = 0.dp,
        ) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.titleLarge, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app.packageName, style = monoStyle(11.5f), color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              Box(
                modifier = Modifier
                  .size(48.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .clickable { managingApp = null },
                contentAlignment = Alignment.Center,
              ) {
                Icon(AppIcons.Close, contentDescription = "Close", tint = TextSecondary, modifier = Modifier.size(18.dp))
              }
            }
            Text(
              app.apkPath,
              style = monoStyle(10.5f),
              color = TextMuted,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            HorizontalDivider(color = DividerSubtle)

            ManageActionRow(
              icon = AppIcons.ExternalLink,
              title = "Launch App",
              subtitle = "Start main launcher activity",
              onClick = {
                managingApp = null
                onOpenApp(app.packageName)
              },
            )
            ManageActionRow(
              icon = AppIcons.Power,
              title = "Force Stop",
              subtitle = "am force-stop ${app.packageName}",
              onClick = {
                managingApp = null
                onForceStop(app.packageName)
              },
            )
            ManageActionRow(
              icon = AppIcons.Sliders,
              title = "Grant Overlay & Write Settings",
              subtitle = "appops set SYSTEM_ALERT_WINDOW / WRITE_SETTINGS",
              onClick = {
                managingApp = null
                onGrantOverlay(app.packageName)
              },
            )
            ManageActionRow(
              icon = AppIcons.ShieldCheck,
              title = "Grant Audio, Location & BT",
              subtitle = "pm grant head-unit runtime permissions",
              onClick = {
                managingApp = null
                onGrantPermissions(app.packageName)
              },
            )
            ManageActionRow(
              icon = AppIcons.Refresh,
              title = "Clear App Data",
              subtitle = "pm clear (resets app state)",
              accent = StatusAmber,
              onClick = {
                managingApp = null
                confirmClear = app
              },
            )
            ManageActionRow(
              icon = AppIcons.Trash,
              title = "Uninstall Package",
              subtitle = "pm uninstall from head unit",
              accent = StatusCrimson,
              onClick = {
                managingApp = null
                confirmUninstall = app
              },
            )
          }
        }
      }
    }
  }

  confirmClear?.let { app ->
    AlertDialog(
      containerColor = BgSurface,
      titleContentColor = TextPrimary,
      textContentColor = TextSecondary,
      onDismissRequest = { confirmClear = null },
      title = { Text("Clear data for ${app.label}?") },
      text = { Text("This runs pm clear on ${app.packageName} and wipes its local settings and cached data.") },
      confirmButton = {
        TextButton(onClick = {
          confirmClear = null
          onClearData(app.packageName)
        }) { Text("Clear data", color = StatusAmber) }
      },
      dismissButton = { TextButton(onClick = { confirmClear = null }) { Text("Cancel", color = TextSecondary) } },
    )
  }

  confirmUninstall?.let { app ->
    AlertDialog(
      containerColor = BgSurface,
      titleContentColor = TextPrimary,
      textContentColor = TextSecondary,
      onDismissRequest = { confirmUninstall = null },
      title = { Text("Uninstall ${app.label}?") },
      text = { Text("Removes ${app.packageName} from the scooter head unit. This cannot be undone.") },
      confirmButton = {
        TextButton(onClick = {
          confirmUninstall = null
          onUninstall(app.packageName)
        }) { Text("Uninstall", color = StatusCrimson) }
      },
      dismissButton = { TextButton(onClick = { confirmUninstall = null }) { Text("Cancel", color = TextSecondary) } },
    )
  }
}

@Composable
private fun ManageActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  accent: androidx.compose.ui.graphics.Color = TextPrimary,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(BgCanvas)
      .border(1.dp, BorderHairline, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.labelLarge, color = accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(subtitle, style = monoStyle(10.5f), color = TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Icon(AppIcons.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(16.dp))
  }
}
