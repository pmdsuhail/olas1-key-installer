package com.example.s1installer.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.s1installer.BundleState
import com.example.s1installer.R
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.InstallState
import com.example.s1installer.model.InstalledApp
import com.example.s1installer.model.KeyPresence
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.HotspotRippleIcon
import com.example.s1installer.ui.components.MetricCell
import com.example.s1installer.ui.components.PrimaryActionButton
import com.example.s1installer.ui.components.SecondaryActionButton
import com.example.s1installer.ui.components.SectionHeader
import com.example.s1installer.ui.components.SkeletonBlock
import com.example.s1installer.ui.components.StaggeredEntrance
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.components.TintedIconCircle
import com.example.s1installer.ui.components.rememberReducedMotion
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionThemeMs
import com.example.s1installer.ui.theme.MoveOsThemePalette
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
  onExportReport: () -> Unit = {},
) {
  val palette = MoveOsThemePalette
  val reduced = rememberReducedMotion()
  val connected = state as? InstallState.Connected
  val isConnecting = state is InstallState.Connecting || state is InstallState.UpdatingKey || state is InstallState.Rescanning
  val bundleReady = bundle is BundleState.Ready
  val olaKeyPresent = connected?.installedApps?.any { it.isOlaKey } == true

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 14.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1. MoveOS Studio-Lit Scooter Hero Card with concentric signal rings & hotspot ripple
    StaggeredEntrance(index = 0) {
      HairlineCard(
        contentPadding = PaddingValues(16.dp),
        cornerRadius = 22.dp,
      ) {
        // Top status row with expanding hotspot ripple icon
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
          ) {
            HotspotRippleIcon(
              isSearching = isConnecting,
              isConnected = connected != null,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = when (state) {
                  is InstallState.Connected -> "Scooter Connected"
                  InstallState.Connecting -> "Finding your scooter..."
                  InstallState.UpdatingKey -> "Installing Key App..."
                  InstallState.Rescanning -> "Refreshing apps..."
                  is InstallState.Failed -> "Couldn't connect"
                  InstallState.Idle -> "Ready to connect"
                },
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = when (state) {
                  is InstallState.Connected -> "Connected to your scooter"
                  is InstallState.Failed -> state.message
                  InstallState.Connecting -> "Searching phone hotspot"
                  InstallState.UpdatingKey -> "Please keep the scooter nearby"
                  InstallState.Rescanning -> "Reading installed apps"
                  InstallState.Idle -> "Use your phone hotspot to link"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (state is InstallState.Failed) palette.destructiveFg else palette.textSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          Spacer(Modifier.width(8.dp))
          StatusBadge(
            label = when (state) {
              is InstallState.Connected -> "Online"
              InstallState.Connecting, InstallState.UpdatingKey, InstallState.Rescanning -> "Linking"
              is InstallState.Failed -> "Retry"
              InstallState.Idle -> "Waiting"
            },
            tone = when (state) {
              is InstallState.Connected -> BadgeTone.HEALTHY
              is InstallState.Failed -> BadgeTone.HOT
              else -> BadgeTone.WARM
            },
          )
        }

        Spacer(Modifier.height(6.dp))

        // Studio-lit scooter silhouette framed by subtle concentric signal rings
        ScooterHeroStage(
          isDark = palette.isDark,
          isConnected = connected != null,
          isSearching = isConnecting,
          reducedMotion = reduced,
        )

        Spacer(Modifier.height(8.dp))

        if (isConnecting) {
          SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 8.dp)
          Spacer(Modifier.height(6.dp))
          SkeletonBlock(modifier = Modifier.fillMaxWidth(0.58f), height = 8.dp)
          Spacer(Modifier.height(10.dp))
        } else if (lastUpdatedMs != null) {
          val ts = SimpleDateFormat("HH:mm", Locale.US).format(Date(lastUpdatedMs))
          Text(
            "Last updated at $ts · Connected to your scooter",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textMuted,
          )
          Spacer(Modifier.height(10.dp))
        } else if (state is InstallState.Idle) {
          Text(
            "Turn on your phone's hotspot and connect from your scooter screen, then tap Connect.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary,
          )
          Spacer(Modifier.height(10.dp))
        }

        // Responsive CTAs — never clip or truncate on narrow phones
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
          val narrow = maxWidth < 340.dp
          if (connected == null) {
            if (narrow) {
              Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PrimaryActionButton(
                  label = when {
                    isConnecting -> "Connecting..."
                    state is InstallState.Failed -> "Try Again"
                    else -> "Connect Scooter"
                  },
                  onClick = if (state is InstallState.Failed) onRetry else onConnect,
                  enabled = !isBusy,
                  loading = isConnecting,
                  shimmer = state is InstallState.Idle && !isBusy,
                  icon = AppIcons.Hotspot,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("connect_scooter_button"),
                )
                SecondaryActionButton(
                  label = "Health Report",
                  onClick = onExportReport,
                  icon = AppIcons.FileText,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("overview_health_report_button"),
                )
              }
            } else {
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                PrimaryActionButton(
                  label = when {
                    isConnecting -> "Connecting..."
                    state is InstallState.Failed -> "Try Again"
                    else -> "Connect Scooter"
                  },
                  onClick = if (state is InstallState.Failed) onRetry else onConnect,
                  enabled = !isBusy,
                  loading = isConnecting,
                  shimmer = state is InstallState.Idle && !isBusy,
                  icon = AppIcons.Hotspot,
                  modifier = Modifier
                    .weight(1.25f)
                    .testTag("connect_scooter_button"),
                )
                SecondaryActionButton(
                  label = "Report",
                  onClick = onExportReport,
                  icon = AppIcons.FileText,
                  modifier = Modifier
                    .weight(0.85f)
                    .testTag("overview_health_report_button"),
                )
              }
            }
          } else {
            Row(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              PrimaryActionButton(
                label = "Reconnect",
                onClick = onConnect,
                enabled = !isBusy,
                icon = AppIcons.Refresh,
                modifier = Modifier
                  .weight(1f)
                  .testTag("reconnect_scooter_button"),
              )
              SecondaryActionButton(
                label = "Report",
                onClick = onExportReport,
                icon = AppIcons.FileText,
                modifier = Modifier
                  .weight(1f)
                  .testTag("overview_health_report_button"),
              )
            }
          }
        }
      }
    }

    // 2. Key App Card (Install / Update + Open + Home side-by-side)
    StaggeredEntrance(index = 1) {
      HairlineCard(cornerRadius = 20.dp) {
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
              icon = AppIcons.KeyFob,
              tint = palette.accent,
              containerColor = palette.accentSoft,
              borderColor = palette.accentBorder,
              size = 42.dp,
              iconSize = 19.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
              Text(
                "Ola Key App",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              val bundleDesc = when (bundle) {
                is BundleState.Preparing -> "Getting Key App ready..."
                is BundleState.Ready -> "Key App v${bundle.apk.versionName} ready"
                is BundleState.Error -> bundle.message
              }
              Text(
                bundleDesc,
                style = if (bundle is BundleState.Ready) monoStyle(12f) else MaterialTheme.typography.bodySmall,
                color = if (bundle is BundleState.Error) palette.destructiveFg else palette.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
          val presence = connected?.keyPresence
          if (presence != null) {
            Spacer(Modifier.width(8.dp))
            StatusBadge(
              label = when (presence) {
                KeyPresence.Absent -> "Not installed"
                is KeyPresence.Outdated -> "Update"
                KeyPresence.UpToDate -> "Up to date"
                is KeyPresence.NewerOnScooter -> "Newer"
                KeyPresence.VersionUnknown -> "Installed"
                is KeyPresence.ScanFailed -> "Check"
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
            label = "Check Again",
            onClick = onRetryBundle,
            icon = AppIcons.Refresh,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        Spacer(Modifier.height(12.dp))
        val installLabel = when (connected?.keyPresence) {
          null -> "Install Key App"
          KeyPresence.Absent -> "Install Key App"
          is KeyPresence.Outdated -> "Update Key App"
          KeyPresence.UpToDate -> "Reinstall Key App"
          is KeyPresence.NewerOnScooter -> "Up to date"
          KeyPresence.VersionUnknown -> "Update Key App"
          is KeyPresence.ScanFailed -> "Refresh"
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
          SecondaryActionButton(
            label = installLabel,
            onClick = onUpdateKey,
            enabled = connected != null && bundleReady && !isBusy,
            icon = AppIcons.Download,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("install_ola_key_button"),
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            SecondaryActionButton(
              label = "Open",
              onClick = onOpenOlaKey,
              enabled = olaKeyPresent && !isBusy,
              icon = AppIcons.ExternalLink,
              modifier = Modifier
                .weight(1f)
                .testTag("open_ola_key_button"),
            )
            SecondaryActionButton(
              label = "Home",
              onClick = onExitToOla,
              enabled = connected != null && !isBusy,
              icon = AppIcons.ScooterDisplay,
              modifier = Modifier
                .weight(1f)
                .testTag("ola_screen_button"),
            )
          }
        }
      }
    }

    // 3. 4-Cell Scooter Status Strip (no TPMS)
    StaggeredEntrance(index = 2) {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionHeader(
          title = "Scooter Status",
          trailing = {
            Text(
              "See health",
              style = MaterialTheme.typography.labelLarge,
              color = palette.accent,
              modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .heightIn(min = 48.dp)
                .clickable(onClick = onNavigateHealth)
                .padding(horizontal = 10.dp, vertical = 14.dp),
            )
          },
        )
        val batPct = snapshot?.battery?.levelPct
        val batHealth = snapshot?.battery?.health?.ifBlank { null }
        val motorTemp = snapshot?.health?.motorTempC
        val cpuTemp = snapshot?.health?.cpuTempC
        val batteryTemp = snapshot?.health?.batteryTempC ?: snapshot?.battery?.tempC

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          MetricCell(
            label = "Battery Charge",
            value = batPct?.let { "$it%" } ?: "--",
            subLabel = snapshot?.battery?.status?.ifBlank { null } ?: if (connected != null) "Waiting" else "Offline",
            valueColor = if (batPct != null && batPct <= 20) palette.awaitingFg else palette.textPrimary,
            modifier = Modifier.weight(1f),
            onClick = onNavigateHealth,
          )
          MetricCell(
            label = "Battery Health",
            value = snapshot?.health?.sohPercent?.let { "${it.toInt()}%" } ?: batHealth ?: "--",
            subLabel = snapshot?.health?.cycleCount?.let { "$it cycles" } ?: "Not available yet",
            modifier = Modifier.weight(1f),
            onClick = onNavigateHealth,
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
          MetricCell(
            label = "Scooter Temp",
            value = motorTemp?.let { "${"%.0f".format(Locale.US, it)}°C" }
              ?: batteryTemp?.let { "${"%.0f".format(Locale.US, it)}°C" }
              ?: cpuTemp?.let { "${"%.0f".format(Locale.US, it)}°C" }
              ?: "--",
            subLabel = when {
              motorTemp != null -> "Motor"
              batteryTemp != null -> "Battery"
              cpuTemp != null -> "Dashboard"
              else -> "Waiting"
            },
            modifier = Modifier.weight(1f),
            onClick = onNavigateHealth,
          )
          MetricCell(
            label = "Scooter Link",
            value = if (connected != null) "Active" else "Offline",
            subLabel = if (connected != null) "${connected.installedApps.size} apps found" else "Tap Connect",
            valueColor = if (connected != null) palette.connectedFg else palette.textSecondary,
            modifier = Modifier.weight(1f),
            onClick = onNavigateHealth,
          )
        }
      }
    }

    // 4. Quick Installed Apps Preview
    StaggeredEntrance(index = 3) {
      HairlineCard(cornerRadius = 20.dp) {
        SectionHeader(
          title = "Scooter Apps",
          trailing = {
            Text(
              "View all",
              style = MaterialTheme.typography.labelLarge,
              color = palette.accent,
              modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .heightIn(min = 48.dp)
                .clickable(onClick = onNavigateApps)
                .padding(horizontal = 10.dp, vertical = 14.dp),
            )
          },
        )
        Spacer(Modifier.height(4.dp))
        val apps = connected?.installedApps.orEmpty()
        if (connected == null) {
          Text(
            "Connect your scooter to see and open apps on the dashboard.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textMuted,
          )
        } else if (apps.isEmpty()) {
          val kp = connected.keyPresence
          Text(
            if (kp is KeyPresence.ScanFailed) "Couldn't load your apps. Try refreshing." else "No extra apps installed yet.",
            style = MaterialTheme.typography.bodySmall,
            color = if (kp is KeyPresence.ScanFailed) palette.destructiveFg else palette.textMuted,
          )
        } else {
          apps.take(4).forEachIndexed { idx, app ->
            QuickAppRow(app = app, enabled = !isBusy, onOpen = { onOpenApp(app.packageName) })
            if (idx < apps.take(4).lastIndex) {
              HorizontalDivider(color = palette.dividerSubtle, thickness = 1.dp)
            }
          }
          if (apps.size > 4) {
            Spacer(Modifier.height(6.dp))
            Text(
              "+${apps.size - 4} more apps in the Apps tab",
              style = MaterialTheme.typography.bodySmall,
              color = palette.textMuted,
            )
          }
        }
      }
    }
  }
}

/**
 * Clean studio-lit electric scooter render framed by subtle concentric hairline signal rings.
 * Smoothly crossfades between Daylight and Midnight renders on theme toggle.
 */
@Composable
private fun ScooterHeroStage(
  isDark: Boolean,
  isConnected: Boolean,
  isSearching: Boolean,
  reducedMotion: Boolean,
) {
  val palette = MoveOsThemePalette
  val ringBase = if (isConnected) palette.connectedFg else palette.accent
  val stageBg = palette.bgSurface

  val pulseState = if (isSearching && !reducedMotion) {
    val t = rememberInfiniteTransition(label = "heroRings")
    t.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
      label = "heroPulse",
    )
  } else {
    null
  }

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .aspectRatio(16f / 8.5f)
      .heightIn(max = 200.dp)
      .clip(RoundedCornerShape(16.dp))
      .background(stageBg)
      .border(1.dp, palette.borderHairline, RoundedCornerShape(16.dp)),
    contentAlignment = Alignment.Center,
  ) {
    val neutralFilter = remember {
      ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }
    Crossfade(
      targetState = isDark,
      animationSpec = tween(durationMillis = if (reducedMotion) 0 else MotionThemeMs, easing = MotionEase),
      label = "scooterHeroCrossfade",
    ) { dark ->
      Image(
        painter = painterResource(
          id = if (dark) R.drawable.img_scooter_hero_dark else R.drawable.img_scooter_hero_light,
        ),
        contentDescription = "Electric scooter studio silhouette",
        contentScale = ContentScale.Crop,
        colorFilter = neutralFilter,
        modifier = Modifier.fillMaxSize(),
      )
    }

    Canvas(modifier = Modifier.fillMaxSize()) {
      val minSide = size.minDimension
      val baseRadii = listOf(0.56f, 0.72f, 0.88f)
      baseRadii.forEachIndexed { idx, factor ->
        val alpha = (0.13f - idx * 0.032f).coerceAtLeast(0.04f)
        drawCircle(
          color = ringBase.copy(alpha = alpha),
          radius = minSide * factor,
          style = Stroke(width = 1.dp.toPx()),
        )
      }
      val pulse = pulseState?.value
      if (pulse != null) {
        val r = minSide * (0.42f + 0.48f * pulse)
        drawCircle(
          color = ringBase.copy(alpha = (1f - pulse) * 0.36f),
          radius = r,
          style = Stroke(width = 1.6.dp.toPx()),
        )
      }
    }
  }
}

@Composable
private fun QuickAppRow(app: InstalledApp, enabled: Boolean, onOpen: () -> Unit) {
  val palette = MoveOsThemePalette
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          app.label,
          style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
          color = palette.textPrimary,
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
        color = palette.textMuted,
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
