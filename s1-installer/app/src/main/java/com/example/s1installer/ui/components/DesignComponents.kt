package com.example.s1installer.ui.components

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.s1installer.ui.theme.AccentEmerald
import com.example.s1installer.ui.theme.AccentEmeraldBorder
import com.example.s1installer.ui.theme.AccentEmeraldBright
import com.example.s1installer.ui.theme.AccentEmeraldSubtle
import com.example.s1installer.ui.theme.BgElevated
import com.example.s1installer.ui.theme.BgSurface
import com.example.s1installer.ui.theme.BorderHairline
import com.example.s1installer.ui.theme.MotionEase
import com.example.s1installer.ui.theme.MotionFastMs
import com.example.s1installer.ui.theme.StatusAmber
import com.example.s1installer.ui.theme.StatusAmberBorder
import com.example.s1installer.ui.theme.StatusAmberSubtle
import com.example.s1installer.ui.theme.StatusCrimson
import com.example.s1installer.ui.theme.StatusCrimsonBorder
import com.example.s1installer.ui.theme.StatusCrimsonSubtle
import com.example.s1installer.ui.theme.TextMuted
import com.example.s1installer.ui.theme.TextPrimary
import com.example.s1installer.ui.theme.TextSecondary
import com.example.s1installer.ui.theme.monoStyle

@Composable
fun rememberReducedMotion(): Boolean {
  val context = LocalContext.current
  return remember(context) {
    try {
      Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (_: Exception) {
      false
    }
  }
}

/** Neutral hairline card container: zero shadow, 1dp #27272A border, 12dp radius. */
@Composable
fun HairlineCard(
  modifier: Modifier = Modifier,
  containerColor: Color = BgSurface,
  borderColor: Color = BorderHairline,
  contentPadding: PaddingValues = PaddingValues(16.dp),
  content: @Composable ColumnScope.() -> Unit,
) {
  Surface(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    color = containerColor,
    border = BorderStroke(1.dp, borderColor),
    shadowElevation = 0.dp,
    tonalElevation = 0.dp,
  ) {
    Column(modifier = Modifier.padding(contentPadding), content = content)
  }
}

/** Primary restrained emerald action button with subtle tactile press scale. */
@Composable
fun PrimaryActionButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: ImageVector? = null,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val reduced = rememberReducedMotion()
  val scale by animateFloatAsState(
    targetValue = if (pressed && !reduced) 0.985f else 1f,
    animationSpec = tween(durationMillis = MotionFastMs, easing = MotionEase),
    label = "btnScale",
  )
  Button(
    onClick = onClick,
    enabled = enabled,
    interactionSource = interaction,
    shape = RoundedCornerShape(8.dp),
    colors = ButtonDefaults.buttonColors(
      containerColor = AccentEmerald,
      contentColor = TextPrimary,
      disabledContainerColor = BgElevated,
      disabledContentColor = TextMuted,
    ),
    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    modifier = modifier
      .heightIn(min = 48.dp)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      },
  ) {
    if (icon != null) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(Modifier.width(8.dp))
    }
    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

/** Secondary elevated hairline button with subtle tactile press feedback. */
@Composable
fun SecondaryActionButton(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  icon: ImageVector? = null,
  contentColor: Color = TextPrimary,
  borderColor: Color = BorderHairline,
  containerColor: Color = BgElevated,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val reduced = rememberReducedMotion()
  val scale by animateFloatAsState(
    targetValue = if (pressed && !reduced) 0.985f else 1f,
    animationSpec = tween(durationMillis = MotionFastMs, easing = MotionEase),
    label = "secBtnScale",
  )
  OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    interactionSource = interaction,
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, if (enabled) borderColor else BorderHairline.copy(alpha = 0.5f)),
    colors = ButtonDefaults.outlinedButtonColors(
      containerColor = containerColor,
      contentColor = contentColor,
      disabledContainerColor = BgSurface,
      disabledContentColor = TextMuted,
    ),
    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
    modifier = modifier
      .heightIn(min = 48.dp)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      },
  ) {
    if (icon != null) {
      Icon(icon, contentDescription = null, modifier = Modifier.size(15.dp))
      Spacer(Modifier.width(6.dp))
    }
    Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
  }
}

enum class BadgeTone { NEUTRAL, HEALTHY, WARM, HOT }

@Composable
fun StatusBadge(
  label: String,
  tone: BadgeTone,
  modifier: Modifier = Modifier,
  showDot: Boolean = true,
) {
  val (bg, border, fg) = when (tone) {
    BadgeTone.HEALTHY -> Triple(AccentEmeraldSubtle, AccentEmeraldBorder, AccentEmeraldBright)
    BadgeTone.WARM -> Triple(StatusAmberSubtle, StatusAmberBorder, StatusAmber)
    BadgeTone.HOT -> Triple(StatusCrimsonSubtle, StatusCrimsonBorder, StatusCrimson)
    BadgeTone.NEUTRAL -> Triple(BgElevated, BorderHairline, TextSecondary)
  }
  Row(
    modifier = modifier
      .clip(RoundedCornerShape(6.dp))
      .background(bg)
      .border(1.dp, border, RoundedCornerShape(6.dp))
      .padding(horizontal = 8.dp, vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    if (showDot) {
      Box(Modifier.size(6.dp).clip(CircleShape).background(fg))
    }
    Text(
      label,
      style = MaterialTheme.typography.labelSmall,
      color = fg,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** Neutral shimmering skeleton placeholder (never a spinning circle). */
@Composable
fun SkeletonBlock(
  modifier: Modifier = Modifier,
  height: Dp = 14.dp,
  cornerRadius: Dp = 6.dp,
) {
  val reduced = rememberReducedMotion()
  val alpha = if (reduced) {
    0.55f
  } else {
    val transition = rememberInfiniteTransition(label = "skeletonPulse")
    val anim by transition.animateFloat(
      initialValue = 0.35f,
      targetValue = 0.85f,
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 900, easing = LinearEasing),
        repeatMode = RepeatMode.Reverse,
      ),
      label = "skeletonAlpha",
    )
    anim
  }
  Box(
    modifier = modifier
      .height(height)
      .alpha(alpha)
      .clip(RoundedCornerShape(cornerRadius))
      .background(BgElevated)
      .border(1.dp, BorderHairline.copy(alpha = 0.6f), RoundedCornerShape(cornerRadius)),
  )
}

@Composable
fun MetricCell(
  label: String,
  value: String,
  subLabel: String,
  modifier: Modifier = Modifier,
  valueColor: Color = TextPrimary,
  onClick: (() -> Unit)? = null,
) {
  val base = modifier
    .clip(RoundedCornerShape(10.dp))
    .background(BgElevated)
    .border(1.dp, BorderHairline, RoundedCornerShape(10.dp))
  val clickableMod = if (onClick != null) base.clickable(onClick = onClick) else base
  Column(
    modifier = clickableMod.padding(horizontal = 12.dp, vertical = 10.dp),
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Text(
      label,
      style = MaterialTheme.typography.labelSmall,
      color = TextMuted,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      value,
      style = monoStyle(sizeSp = 15f, weight = FontWeight.SemiBold),
      color = valueColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
    Text(
      subLabel,
      style = MaterialTheme.typography.bodySmall,
      color = TextSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun KeyValueRow(
  label: String,
  value: String,
  modifier: Modifier = Modifier,
  valueColor: Color = TextPrimary,
  isMono: Boolean = true,
) {
  Row(
    modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      label,
      style = MaterialTheme.typography.bodySmall,
      color = TextSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(end = 12.dp),
    )
    Text(
      value,
      style = if (isMono) monoStyle(12.5f, FontWeight.Medium) else MaterialTheme.typography.bodySmall,
      color = valueColor,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun SectionHeader(
  title: String,
  modifier: Modifier = Modifier,
  trailing: (@Composable () -> Unit)? = null,
) {
  Row(
    modifier = modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      title,
      style = MaterialTheme.typography.titleMedium,
      color = TextPrimary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    if (trailing != null) trailing()
  }
}
