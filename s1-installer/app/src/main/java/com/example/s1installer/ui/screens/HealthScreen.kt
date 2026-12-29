package com.example.s1installer.ui.screens

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.s1installer.model.CheckStatus
import com.example.s1installer.model.DiagnosticSnapshot
import com.example.s1installer.model.HealthLabel
import com.example.s1installer.model.SafetyCheckItem
import com.example.s1installer.ui.components.AppIcons
import com.example.s1installer.ui.components.BadgeTone
import com.example.s1installer.ui.components.HairlineCard
import com.example.s1installer.ui.components.HealthScoreGauge
import com.example.s1installer.ui.components.MetricCell
import com.example.s1installer.ui.components.PrimaryActionButton
import com.example.s1installer.ui.components.SecondaryActionButton
import com.example.s1installer.ui.components.SkeletonBlock
import com.example.s1installer.ui.components.StatusBadge
import com.example.s1installer.ui.components.rememberReducedMotion
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionFastMs
import com.example.s1installer.ui.theme.MoveOsThemePalette
import java.util.Locale

private enum class HealthSubTab(val label: String) {
  OVERVIEW("Overview"),
  BATTERY("Battery"),
  CHECKS("Checks"),
  TOOLS("Tools"),
}

@Composable
fun HealthScreen(
  snapshot: DiagnosticSnapshot?,
  isConnected: Boolean,
  isRefreshing: Boolean,
  safetyChecks: List<SafetyCheckItem>,
  isRunningSelfCheck: Boolean,
  isTakingScreenshot: Boolean,
  screenshotBytes: ByteArray?,
  onRefresh: () -> Unit,
  onRunSelfCheck: () -> Unit,
  onCopyReport: () -> Unit,
  onShareReport: () -> Unit,
  onExportReport: () -> Unit,
  onTakeScreenshot: () -> Unit,
  onClearScreenshot: () -> Unit,
  onApplyServMode: () -> Unit,
  onRebootDashboard: () -> Unit,
  onOpenSetting: (String, String) -> Unit,
) {
  val palette = MoveOsThemePalette
  var activeSubTab by remember { mutableStateOf(HealthSubTab.OVERVIEW) }
  val reduced = rememberReducedMotion()
  val scoreResult = remember(snapshot, safetyChecks) {
    snapshot?.computeHealthScore(safetyChecks)
  }
  val passCount = remember(safetyChecks) {
    safetyChecks.count { it.status == CheckStatus.PASS }
  }
  val alertCount = remember(safetyChecks) {
    safetyChecks.count { it.status == CheckStatus.ALERT || it.status == CheckStatus.ATTENTION }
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
        horizontalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        HealthScoreGauge(
          score = scoreResult?.score,
          label = scoreResult?.label ?: HealthLabel.OFFLINE,
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              snapshot?.health?.profileName ?: "Ola S1 Pro",
              style = MaterialTheme.typography.titleLarge,
              color = palette.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            StatusBadge(
              label = scoreResult?.label?.display ?: "Offline",
              tone = when (scoreResult?.label) {
                HealthLabel.EXCELLENT, HealthLabel.GOOD -> BadgeTone.HEALTHY
                HealthLabel.CHECK_SOON -> BadgeTone.WARM
                HealthLabel.ATTENTION -> BadgeTone.HOT
                else -> BadgeTone.NEUTRAL
              },
            )
          }
          Text(
            snapshot?.health?.profileDetail ?: "Connect scooter to see live details",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            if (snapshot != null) {
              "$passCount/${safetyChecks.size} checks good · $alertCount to review"
            } else {
              "No live readings yet"
            },
            style = MaterialTheme.typography.labelSmall,
            color = palette.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      if (isRefreshing) {
        Spacer(Modifier.height(10.dp))
        SkeletonBlock(modifier = Modifier.fillMaxWidth(), height = 8.dp)
      }

      Spacer(Modifier.height(12.dp))
      BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val narrow = maxWidth < 340.dp
        if (narrow) {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PrimaryActionButton(
              label = if (isRunningSelfCheck) "Checking..." else "Check Scooter",
              onClick = {
                activeSubTab = HealthSubTab.CHECKS
                onRunSelfCheck()
              },
              enabled = !isRunningSelfCheck,
              loading = isRunningSelfCheck,
              icon = AppIcons.ShieldCheck,
              modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
              SecondaryActionButton(
                label = "Share",
                onClick = onShareReport,
                icon = AppIcons.Share,
                modifier = Modifier
                  .weight(1f)
                  .testTag("health_top_share_button"),
              )
              SecondaryActionButton(
                label = "Refresh",
                onClick = onRefresh,
                enabled = isConnected && !isRefreshing,
                icon = AppIcons.Refresh,
                modifier = Modifier.weight(1f),
              )
            }
          }
        } else {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            PrimaryActionButton(
              label = if (isRunningSelfCheck) "Checking..." else "Check Scooter",
              onClick = {
                activeSubTab = HealthSubTab.CHECKS
                onRunSelfCheck()
              },
              enabled = !isRunningSelfCheck,
              loading = isRunningSelfCheck,
              icon = AppIcons.ShieldCheck,
              modifier = Modifier.weight(1.25f),
            )
            SecondaryActionButton(
              label = "Share",
              onClick = onShareReport,
              icon = AppIcons.Share,
              modifier = Modifier
                .weight(0.88f)
                .testTag("health_top_share_button"),
            )
            SecondaryActionButton(
              label = "Refresh",
              onClick = onRefresh,
              enabled = isConnected && !isRefreshing,
              icon = AppIcons.Refresh,
              modifier = Modifier.weight(0.88f),
            )
          }
        }
      }

      Spacer(Modifier.height(12.dp))
      val chargeVal = snapshot?.battery?.levelPct?.let { "$it%" } ?: "--"
      val chargeSub = snapshot?.battery?.status?.ifBlank { null } ?: if (isConnected) "Live" else "Offline"
      val healthVal = snapshot?.battery?.health?.ifBlank { null } ?: "--"
      val healthSub = if (healthVal != "--") "Battery status" else "Not available"
      val highestTemp = listOfNotNull(
        snapshot?.battery?.tempC,
        snapshot?.thermals?.maxOfOrNull { it.tempC },
      ).maxOrNull()
      val tempVal = highestTemp?.let { "${"%.0f".format(Locale.US, it)}°C" } ?: "--"
      val tempSub = when {
        highestTemp == null -> "Waiting"
        snapshot?.battery?.tempC != null && highestTemp == snapshot.battery.tempC -> "Battery"
        else -> "Highest sensor"
      }
      val canVal = when {
        snapshot == null -> "--"
        snapshot.canProbe.active -> "Active"
        else -> "Quiet"
      }
      val canSub = when {
        snapshot == null -> "Offline"
        snapshot.canProbe.active -> "${snapshot.canProbe.frameCount} frames"
        else -> "No live frames"
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell("Charge", chargeVal, chargeSub, Modifier.weight(1f))
        MetricCell("Battery Health", healthVal, healthSub, Modifier.weight(1f))
      }
      Spacer(Modifier.height(8.dp))
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        MetricCell("Temperature", tempVal, tempSub, Modifier.weight(1f))
        MetricCell(
          "CAN Check",
          canVal,
          canSub,
          valueColor = if (snapshot?.canProbe?.active == true) palette.connectedFg else palette.textPrimary,
          modifier = Modifier.weight(1f),
        )
      }
    }

    // 4 real working sub-tabs
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        HealthSubTab.entries.forEach { tab ->
          val active = tab == activeSubTab
          Column(
            modifier = Modifier
              .heightIn(min = 48.dp)
              .clip(RoundedCornerShape(10.dp))
              .clickable { activeSubTab = tab }
              .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            Text(
              tab.label,
              style = MaterialTheme.typography.labelLarge,
              color = if (active) palette.accent else palette.textMuted,
              maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            Box(
              modifier = Modifier
                .width(if (active) 30.dp else 0.dp)
                .height(2.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(palette.accent),
            )
          }
        }
      }
      HorizontalDivider(color = palette.dividerSubtle)
    }

    Crossfade(
      targetState = activeSubTab,
      animationSpec = tween(if (reduced) 0 else MotionFastMs, easing = MotionEase),
      label = "healthSubTabFade",
    ) { tab ->
      when (tab) {
        HealthSubTab.OVERVIEW -> HealthOverviewTab(
          snapshot = snapshot,
          safetyChecks = safetyChecks,
          isConnected = isConnected,
          onCopyReport = onCopyReport,
          onShareReport = onShareReport,
        )
        HealthSubTab.BATTERY -> BatteryChargeTab(snapshot)
        HealthSubTab.CHECKS -> ChecksServiceTab(snapshot, safetyChecks, isRunningSelfCheck)
        HealthSubTab.TOOLS -> HealthToolsTab(
          snapshot = snapshot,
          isConnected = isConnected,
          isTakingScreenshot = isTakingScreenshot,
          screenshotBytes = screenshotBytes,
          onTakeScreenshot = onTakeScreenshot,
          onClearScreenshot = onClearScreenshot,
          onExportReport = onExportReport,
          onApplyServMode = onApplyServMode,
          onRebootDashboard = onRebootDashboard,
          onOpenSetting = onOpenSetting,
        )
      }
    }
  }
}
