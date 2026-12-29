package com.example.s1installer.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.graphics.Color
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
import com.example.s1installer.ui.components.TintedIconCircle
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionFastMs
import com.example.s1installer.ui.theme.MoveOsThemePalette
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
  val palette = MoveOsThemePalette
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
      .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    HairlineCard(cornerRadius = 22.dp) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.weight(1f),
        ) {
          TintedIconCircle(
            icon = AppIcons.Grid,
            tint = palette.accent,
            containerColor = palette.accentSoft,
            borderColor = palette.accentBorder,
            size = 40.dp,
            iconSize = 18.dp,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text("Scooter Apps", style = MaterialTheme.typography.titleLarge, color = palette.textPrimary)
            Text(
              if (connected != null) "${connected.installedApps.size} apps on your scooter" else "Connect to see your apps",
              style = MaterialTheme.typography.bodySmall,
              color = palette.textSecondary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Spacer(Modifier.width(8.dp))
        if (connected != null) {
          PrimaryActionButton(
            label = "Refresh",
            onClick = onRescan,
            enabled = !isBusy,
            loading = isScanning,
            icon = AppIcons.Refresh,
          )
        } else {
          PrimaryActionButton(
            label = "Connect",
            onClick = onConnect,
            enabled = !isBusy,
            icon = AppIcons.Hotspot,
          )
        }
      }

      if (connected != null) {
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
          value = query,
          onValueChange = { query = it },
          placeholder = { Text("Search apps", color = palette.textMuted) },
          leadingIcon = { Icon(AppIcons.Search, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp)) },
          singleLine = true,
          shape = RoundedCornerShape(12.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.accent,
            unfocusedBorderColor = palette.borderHairline,
            focusedContainerColor = palette.bgElevated,
            unfocusedContainerColor = palette.bgElevated,
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary,
            cursorColor = palette.accent,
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
          Text("No scooter connected", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
          Text(
            "Connect your scooter using your phone hotspot to open, stop, update permissions, reset, or remove apps.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary,
          )
        }
      }
    } else if (connected.keyPresence is KeyPresence.ScanFailed) {
      HairlineCard(borderColor = palette.destructiveBorder, containerColor = palette.destructiveBg) {
        Text(
          "Couldn't load your apps. Please tap Refresh to try again.",
          style = MaterialTheme.typography.bodySmall,
          color = palette.destructiveFg,
        )
      }
    } else if (filteredApps.isEmpty()) {
      HairlineCard {
        Text(
          if (query.isBlank()) "No extra apps installed on your scooter yet." else "No apps match \"$query\".",
          style = MaterialTheme.typography.bodySmall,
          color = palette.textMuted,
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
                    color = palette.textPrimary,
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
                  color = palette.textSecondary,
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
            HorizontalDivider(color = palette.dividerSubtle, thickness = 1.dp)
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
      // Preserve MutableTransitionState so the Manage dialog animates in reliably on open.
      val transitionState = remember(app.packageName) {
        MutableTransitionState(false).apply { targetState = true }
      }
      AnimatedVisibility(
        visibleState = transitionState,
        enter = fadeIn(tween(MotionFastMs, easing = MotionEase)) + scaleIn(initialScale = 0.96f, animationSpec = tween(MotionFastMs, easing = MotionEase)),
        exit = fadeOut(tween(MotionFastMs)) + scaleOut(targetScale = 0.96f, animationSpec = tween(MotionFastMs)),
      ) {
        Surface(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
          shape = RoundedCornerShape(20.dp),
          color = palette.bgSurface,
          border = BorderStroke(1.dp, palette.borderHairline),
          shadowElevation = 0.dp,
        ) {
          Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(app.label, style = MaterialTheme.typography.titleLarge, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(app.packageName, style = monoStyle(11.5f), color = palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              Box(
                modifier = Modifier
                  .size(48.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { managingApp = null },
                contentAlignment = Alignment.Center,
              ) {
                Icon(AppIcons.Close, contentDescription = "Close", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
              }
            }
            HorizontalDivider(color = palette.dividerSubtle)

            ManageActionRow(
              icon = AppIcons.ExternalLink,
              title = "Open App",
              subtitle = "Launch on your scooter screen",
              onClick = {
                managingApp = null
                onOpenApp(app.packageName)
              },
            )
            ManageActionRow(
              icon = AppIcons.Power,
              title = "Stop App",
              subtitle = "Close this app if it's stuck",
              onClick = {
                managingApp = null
                onForceStop(app.packageName)
              },
            )
            ManageActionRow(
              icon = AppIcons.Sliders,
              title = "Allow Display & Settings",
              subtitle = "Let app show overlays and adjust settings",
              onClick = {
                managingApp = null
                onGrantOverlay(app.packageName)
              },
            )
            ManageActionRow(
              icon = AppIcons.ShieldCheck,
              title = "Allow Audio, Location & BT",
              subtitle = "Turn on common permissions for this app",
              onClick = {
                managingApp = null
                onGrantPermissions(app.packageName)
              },
            )
            ManageActionRow(
              icon = AppIcons.Refresh,
              title = "Reset App",
              subtitle = "Clear saved settings and app data",
              accent = palette.awaitingFg,
              onClick = {
                managingApp = null
                confirmClear = app
              },
            )
            ManageActionRow(
              icon = AppIcons.Trash,
              title = "Remove App",
              subtitle = "Uninstall from your scooter",
              accent = palette.destructiveFg,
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
      containerColor = palette.bgSurface,
      titleContentColor = palette.textPrimary,
      textContentColor = palette.textSecondary,
      onDismissRequest = { confirmClear = null },
      title = { Text("Reset ${app.label}?") },
      text = { Text("This clears saved settings and data for ${app.label}.") },
      confirmButton = {
        TextButton(onClick = {
          confirmClear = null
          onClearData(app.packageName)
        }) { Text("Reset", color = palette.awaitingFg) }
      },
      dismissButton = { TextButton(onClick = { confirmClear = null }) { Text("Cancel", color = palette.textSecondary) } },
    )
  }

  confirmUninstall?.let { app ->
    AlertDialog(
      containerColor = palette.bgSurface,
      titleContentColor = palette.textPrimary,
      textContentColor = palette.textSecondary,
      onDismissRequest = { confirmUninstall = null },
      title = { Text("Remove ${app.label}?") },
      text = { Text("This removes ${app.label} from your scooter. You can install it again later.") },
      confirmButton = {
        TextButton(onClick = {
          confirmUninstall = null
          onUninstall(app.packageName)
        }) { Text("Remove", color = palette.destructiveFg) }
      },
      dismissButton = { TextButton(onClick = { confirmUninstall = null }) { Text("Cancel", color = palette.textSecondary) } },
    )
  }
}

@Composable
private fun ManageActionRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  accent: Color? = null,
  onClick: () -> Unit,
) {
  val palette = MoveOsThemePalette
  val fg = accent ?: palette.textPrimary
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 52.dp)
      .clip(RoundedCornerShape(12.dp))
      .background(palette.bgElevated)
      .border(1.dp, palette.borderHairline, RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(horizontal = 12.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(17.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Text(subtitle, style = MaterialTheme.typography.bodySmall, color = palette.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Icon(AppIcons.ChevronRight, contentDescription = null, tint = palette.textMuted, modifier = Modifier.size(16.dp))
  }
}
