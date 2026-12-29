package com.example.s1installer.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.s1installer.model.CellGroupVoltage
import com.example.s1installer.model.HealthLabel
import com.example.s1installer.model.SohHistoryPoint
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MoveOsThemePalette
import com.example.s1installer.ui.theme.monoStyle
import com.example.s1installer.ui.theme.numericSansStyle
import java.util.Locale

/** Circular Health Score Gauge (0-100) using green / amber / red semantic status colors. */
@Composable
fun HealthScoreGauge(
  score: Int?,
  label: HealthLabel,
  size: Dp = 88.dp,
  modifier: Modifier = Modifier,
) {
  val palette = MoveOsThemePalette
  val reduced = rememberReducedMotion()
  val targetSweep = ((score ?: 0).coerceIn(0, 100) / 100f) * 270f
  val animatedSweep by animateFloatAsState(
    targetValue = targetSweep,
    animationSpec = tween(if (reduced) 0 else 280, easing = MotionEase),
    label = "gaugeSweep",
  )
  val arcColor = when (label) {
    HealthLabel.EXCELLENT, HealthLabel.GOOD -> palette.connectedFg
    HealthLabel.CHECK_SOON -> palette.awaitingFg
    HealthLabel.ATTENTION -> palette.destructiveFg
    HealthLabel.OFFLINE -> palette.textMuted
  }
  Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
    Canvas(modifier = Modifier.size(size)) {
      val strokePx = 6.5.dp.toPx()
      val inset = strokePx / 2f + 2.dp.toPx()
      val arcSize = Size(this.size.width - inset * 2, this.size.height - inset * 2)
      drawArc(
        color = palette.borderHairline,
        startAngle = 135f,
        sweepAngle = 270f,
        useCenter = false,
        topLeft = Offset(inset, inset),
        size = arcSize,
        style = Stroke(width = strokePx, cap = StrokeCap.Round),
      )
      if (score != null) {
        drawArc(
          color = arcColor,
          startAngle = 135f,
          sweepAngle = animatedSweep,
          useCenter = false,
          topLeft = Offset(inset, inset),
          size = arcSize,
          style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
      }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        score?.toString() ?: "--",
        style = numericSansStyle(sizeSp = 23f, weight = FontWeight.SemiBold, lineHeightSp = 25f),
        color = if (score != null) palette.textPrimary else palette.textMuted,
      )
      Text(
        "/100",
        style = monoStyle(sizeSp = 10f, weight = FontWeight.Normal, lineHeightSp = 12f),
        color = palette.textMuted,
      )
    }
  }
}

/** Thermal horizontal bar with Normal / Warm / Hot band semantics. */
@Composable
fun ThermalBarRow(
  label: String,
  tempC: Float?,
  normalMax: Float = 50f,
  warmMax: Float = 70f,
  maxScale: Float = 100f,
  awaitingLabel: String = "Waiting",
) {
  val palette = MoveOsThemePalette
  val (barColor, statusText) = when {
    tempC == null -> palette.borderHairline to awaitingLabel
    tempC >= warmMax -> palette.destructiveFg to "Hot"
    tempC >= normalMax -> palette.awaitingFg to "Warm"
    else -> palette.connectedFg to "Normal"
  }
  val fraction = tempC?.let { (it / maxScale).coerceIn(0.04f, 1f) } ?: 0f
  Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(label, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
          statusText,
          style = MaterialTheme.typography.labelSmall,
          color = if (tempC == null) palette.textMuted else barColor,
        )
        Text(
          tempC?.let { "${"%.1f".format(Locale.US, it)}°C" } ?: "--",
          style = monoStyle(12.5f, FontWeight.SemiBold),
          color = if (tempC == null) palette.textMuted else palette.textPrimary,
        )
      }
    }
    Canvas(modifier = Modifier.fillMaxWidth().height(7.dp)) {
      drawRoundRect(
        color = palette.bgElevated,
        size = size,
        cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx()),
      )
      if (tempC != null) {
        drawRoundRect(
          color = barColor,
          size = Size(size.width * fraction, size.height),
          cornerRadius = CornerRadius(3.5.dp.toPx(), 3.5.dp.toPx()),
        )
      }
    }
  }
}

/** 14-Cell Group Balance Visualizer (14S) with honest empty slots when BMS data is absent. */
@Composable
fun CellBalance14SChart(
  cells: List<CellGroupVoltage>,
  selectedCell: Int?,
  onSelectCell: (Int) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = MoveOsThemePalette
  val hasData = cells.size == 14
  val minMv = cells.minOfOrNull { it.voltageMv } ?: 3600
  val maxMv = cells.maxOfOrNull { it.voltageMv } ?: 4200
  val rangeMv = (maxMv - minMv).coerceAtLeast(30)

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth().height(92.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.Bottom,
    ) {
      for (idx in 1..14) {
        val cell = cells.firstOrNull { it.index == idx }
        val isSelected = selectedCell == idx
        val heightFraction = if (cell != null) {
          (0.28f + 0.72f * ((cell.voltageMv - minMv).toFloat() / rangeMv.toFloat())).coerceIn(0.2f, 1f)
        } else {
          0.32f
        }
        val barColor = when {
          !hasData -> palette.bgElevated
          isSelected -> palette.accent
          cell != null && cell.voltageMv - minMv > 40 -> palette.awaitingFg
          else -> palette.connectedFg.copy(alpha = 0.75f)
        }
        Box(
          modifier = Modifier
            .weight(1f)
            .height(92.dp)
            .clickable { onSelectCell(idx) },
          contentAlignment = Alignment.BottomCenter,
        ) {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height((92f * heightFraction).dp)
              .clip(RoundedCornerShape(4.dp))
              .background(barColor)
              .border(
                width = 1.dp,
                color = if (isSelected) palette.accent else palette.borderHairline,
                shape = RoundedCornerShape(4.dp),
              ),
          )
        }
      }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text("C1", style = monoStyle(10f), color = palette.textMuted)
      Text("C7", style = monoStyle(10f), color = palette.textMuted)
      Text("C14", style = monoStyle(10f), color = palette.textMuted)
    }
    if (!hasData) {
      Text(
        "Individual cell levels will appear when shared by your scooter.",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textMuted,
      )
    } else if (selectedCell != null) {
      val picked = cells.firstOrNull { it.index == selectedCell }
      Text(
        "Cell C$selectedCell: ${picked?.voltageMv ?: "--"} mV",
        style = monoStyle(12.5f, FontWeight.SemiBold),
        color = palette.accent,
      )
    }
  }
}

/** 6-Month Battery Health Trend line chart with honest grid state when BMS history is unavailable. */
@Composable
fun SohTrendChart(
  history: List<SohHistoryPoint>,
  modifier: Modifier = Modifier,
) {
  val palette = MoveOsThemePalette
  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(112.dp)
        .clip(RoundedCornerShape(12.dp))
        .background(palette.bgElevated)
        .border(1.dp, palette.borderHairline, RoundedCornerShape(12.dp))
        .padding(12.dp),
    ) {
      Canvas(modifier = Modifier.fillMaxWidth().height(88.dp)) {
        val rows = 3
        for (i in 0 until rows) {
          val y = size.height * (i.toFloat() / (rows - 1).toFloat())
          drawLine(
            color = palette.borderHairline,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.dp.toPx(),
          )
        }
        if (history.size >= 2) {
          val minY = (history.minOf { it.sohPct } - 2f).coerceAtMost(80f)
          val maxY = 100f
          val span = (maxY - minY).coerceAtLeast(10f)
          val stepX = size.width / (history.size - 1)
          val path = Path()
          history.forEachIndexed { idx, pt ->
            val x = stepX * idx
            val y = size.height - ((pt.sohPct - minY) / span) * size.height
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(color = palette.accent, radius = 3.5.dp.toPx(), center = Offset(x, y))
          }
          drawPath(path = path, color = palette.accent, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
      }
      if (history.size < 2) {
        Column(
          modifier = Modifier.align(Alignment.Center),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text("No battery history yet", style = MaterialTheme.typography.labelMedium, color = palette.textSecondary)
          Spacer(Modifier.height(2.dp))
          Text("Updates once your scooter shares history", style = MaterialTheme.typography.bodySmall, color = palette.textMuted)
        }
      }
    }
    if (history.size >= 2) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        history.forEach { Text(it.monthLabel, style = monoStyle(10f), color = palette.textMuted) }
      }
    }
  }
}

/** Simple horizontal progress bar for service intervals, brake pads, or storage usage. */
@Composable
fun HairlineProgressBar(
  fraction: Float?,
  color: Color? = null,
  height: Dp = 6.dp,
  modifier: Modifier = Modifier,
) {
  val palette = MoveOsThemePalette
  Canvas(modifier = modifier.fillMaxWidth().height(height)) {
    drawRoundRect(
      color = palette.bgElevated,
      size = size,
      cornerRadius = CornerRadius(height.toPx() / 2f, height.toPx() / 2f),
    )
    if (fraction != null) {
      drawRoundRect(
        color = color ?: palette.accent,
        size = Size(size.width * fraction.coerceIn(0f, 1f), size.height),
        cornerRadius = CornerRadius(height.toPx() / 2f, height.toPx() / 2f),
      )
    }
  }
}
