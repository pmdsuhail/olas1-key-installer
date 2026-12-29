package com.example.s1installer.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom MoveOS automotive vector icons with consistent 2.0px rounded stroke geometry (24x24 viewport).
 */
object AppIcons {
  private const val STROKE = 2.0f

  private fun icon(name: String, builder: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
      name = name,
      defaultWidth = 24.dp,
      defaultHeight = 24.dp,
      viewportWidth = 24f,
      viewportHeight = 24f,
    ).apply(builder).build()

  private fun ImageVector.Builder.strokePath(block: PathBuilder.() -> Unit) {
    path(
      fill = null,
      stroke = SolidColor(Color.Black),
      strokeLineWidth = STROKE,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round,
      pathBuilder = block,
    )
  }

  /** Sun icon for switching to Daylight Mode. */
  val Sun: ImageVector by lazy {
    icon("Sun") {
      strokePath {
        moveTo(16f, 12f)
        arcTo(4f, 4f, 0f, true, false, 8f, 12f)
        arcTo(4f, 4f, 0f, true, false, 16f, 12f)
        moveTo(12f, 2.5f); verticalLineTo(4.5f)
        moveTo(12f, 19.5f); verticalLineTo(21.5f)
        moveTo(4.93f, 4.93f); lineTo(6.34f, 6.34f)
        moveTo(17.66f, 17.66f); lineTo(19.07f, 19.07f)
        moveTo(2.5f, 12f); horizontalLineTo(4.5f)
        moveTo(19.5f, 12f); horizontalLineTo(21.5f)
        moveTo(4.93f, 19.07f); lineTo(6.34f, 17.66f)
        moveTo(17.66f, 6.34f); lineTo(19.07f, 4.93f)
      }
    }
  }

  /** Crescent moon icon for switching to Midnight Dark Mode. */
  val Moon: ImageVector by lazy {
    icon("Moon") {
      strokePath {
        moveTo(20.5f, 14.2f)
        arcTo(8.5f, 8.5f, 0f, true, true, 9.8f, 3.5f)
        arcTo(6.8f, 6.8f, 0f, false, false, 20.5f, 14.2f)
        close()
      }
    }
  }

  /** Smart-key fob silhouette with button detail and top loop. */
  val KeyFob: ImageVector by lazy {
    icon("KeyFob") {
      strokePath {
        moveTo(9f, 3f)
        horizontalLineTo(15f)
        arcTo(3f, 3f, 0f, false, true, 18f, 6f)
        verticalLineTo(15.5f)
        curveTo(18f, 18.8f, 15.3f, 21f, 12f, 21f)
        curveTo(8.7f, 21f, 6f, 18.8f, 6f, 15.5f)
        verticalLineTo(6f)
        arcTo(3f, 3f, 0f, false, true, 9f, 3f)
        close()
      }
      strokePath {
        moveTo(10.5f, 6.5f); horizontalLineTo(13.5f)
        moveTo(14f, 12.2f)
        arcTo(2f, 2f, 0f, true, false, 10f, 12.2f)
        arcTo(2f, 2f, 0f, true, false, 14f, 12.2f)
        moveTo(12f, 16.5f); horizontalLineTo(12.01f)
      }
    }
  }

  /** Hotspot radiating signal arcs around center beacon dot. */
  val Hotspot: ImageVector by lazy {
    icon("Hotspot") {
      strokePath {
        moveTo(13.6f, 12f)
        arcTo(1.6f, 1.6f, 0f, true, false, 10.4f, 12f)
        arcTo(1.6f, 1.6f, 0f, true, false, 13.6f, 12f)
        moveTo(7.8f, 16.2f)
        arcTo(5.8f, 5.8f, 0f, false, true, 7.8f, 7.8f)
        moveTo(16.2f, 7.8f)
        arcTo(5.8f, 5.8f, 0f, false, true, 16.2f, 16.2f)
        moveTo(4.9f, 19.1f)
        arcTo(9.8f, 9.8f, 0f, false, true, 4.9f, 4.9f)
        moveTo(19.1f, 4.9f)
        arcTo(9.8f, 9.8f, 0f, false, true, 19.1f, 19.1f)
      }
    }
  }

  /** Scooter digital head-unit display bezel with subtle speed arc. */
  val ScooterDisplay: ImageVector by lazy {
    icon("ScooterDisplay") {
      strokePath {
        moveTo(5.5f, 4.5f)
        horizontalLineTo(18.5f)
        arcTo(2.5f, 2.5f, 0f, false, true, 21f, 7f)
        verticalLineTo(14.5f)
        arcTo(2.5f, 2.5f, 0f, false, true, 18.5f, 17f)
        horizontalLineTo(5.5f)
        arcTo(2.5f, 2.5f, 0f, false, true, 3f, 14.5f)
        verticalLineTo(7f)
        arcTo(2.5f, 2.5f, 0f, false, true, 5.5f, 4.5f)
        close()
      }
      strokePath {
        moveTo(9f, 20f); horizontalLineTo(15f)
        moveTo(12f, 17f); verticalLineTo(20f)
        moveTo(8.5f, 12.2f); arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 12.2f)
      }
    }
  }

  /** Rounded diagnostic pulse waveform. */
  val DiagnosticPulse: ImageVector by lazy {
    icon("DiagnosticPulse") {
      strokePath {
        moveTo(3f, 12f)
        horizontalLineTo(6.8f)
        lineTo(9.5f, 5.5f)
        lineTo(14.5f, 18.5f)
        lineTo(17.2f, 12f)
        horizontalLineTo(21f)
      }
    }
  }

  val Home: ImageVector get() = ScooterDisplay
  val Activity: ImageVector get() = DiagnosticPulse
  val Wifi: ImageVector get() = Hotspot
  val Key: ImageVector get() = KeyFob

  val Grid: ImageVector by lazy {
    icon("Grid") {
      strokePath {
        moveTo(5.5f, 4f); horizontalLineTo(8.5f); arcTo(1.5f, 1.5f, 0f, false, true, 10f, 5.5f); verticalLineTo(8.5f); arcTo(1.5f, 1.5f, 0f, false, true, 8.5f, 10f); horizontalLineTo(5.5f); arcTo(1.5f, 1.5f, 0f, false, true, 4f, 8.5f); verticalLineTo(5.5f); arcTo(1.5f, 1.5f, 0f, false, true, 5.5f, 4f); close()
        moveTo(15.5f, 4f); horizontalLineTo(18.5f); arcTo(1.5f, 1.5f, 0f, false, true, 20f, 5.5f); verticalLineTo(8.5f); arcTo(1.5f, 1.5f, 0f, false, true, 18.5f, 10f); horizontalLineTo(15.5f); arcTo(1.5f, 1.5f, 0f, false, true, 14f, 8.5f); verticalLineTo(5.5f); arcTo(1.5f, 1.5f, 0f, false, true, 15.5f, 4f); close()
        moveTo(5.5f, 14f); horizontalLineTo(8.5f); arcTo(1.5f, 1.5f, 0f, false, true, 10f, 15.5f); verticalLineTo(18.5f); arcTo(1.5f, 1.5f, 0f, false, true, 8.5f, 20f); horizontalLineTo(5.5f); arcTo(1.5f, 1.5f, 0f, false, true, 4f, 18.5f); verticalLineTo(15.5f); arcTo(1.5f, 1.5f, 0f, false, true, 5.5f, 14f); close()
        moveTo(15.5f, 14f); horizontalLineTo(18.5f); arcTo(1.5f, 1.5f, 0f, false, true, 20f, 15.5f); verticalLineTo(18.5f); arcTo(1.5f, 1.5f, 0f, false, true, 18.5f, 20f); horizontalLineTo(15.5f); arcTo(1.5f, 1.5f, 0f, false, true, 14f, 18.5f); verticalLineTo(15.5f); arcTo(1.5f, 1.5f, 0f, false, true, 15.5f, 14f); close()
      }
    }
  }

  val Terminal: ImageVector by lazy {
    icon("Terminal") {
      strokePath {
        moveTo(4.5f, 6.5f); lineTo(10f, 12f); lineTo(4.5f, 17.5f)
        moveTo(12.5f, 17.5f); horizontalLineTo(19.5f)
      }
    }
  }

  val Refresh: ImageVector by lazy {
    icon("Refresh") {
      strokePath {
        moveTo(20f, 11f)
        arcTo(8f, 8f, 0f, false, false, 6.2f, 6.2f)
        lineTo(4f, 8.5f)
        moveTo(4f, 4f); verticalLineTo(8.5f); horizontalLineTo(8.5f)
        moveTo(4f, 13f)
        arcTo(8f, 8f, 0f, false, false, 17.8f, 17.8f)
        lineTo(20f, 15.5f)
        moveTo(20f, 20f); verticalLineTo(15.5f); horizontalLineTo(15.5f)
      }
    }
  }

  val Download: ImageVector by lazy {
    icon("Download") {
      strokePath {
        moveTo(12f, 3.5f); verticalLineTo(14.5f)
        moveTo(7.5f, 10.2f); lineTo(12f, 14.8f); lineTo(16.5f, 10.2f)
        moveTo(4f, 16.5f); verticalLineTo(18.5f)
        arcTo(2f, 2f, 0f, false, false, 6f, 20.5f)
        horizontalLineTo(18f)
        arcTo(2f, 2f, 0f, false, false, 20f, 18.5f)
        verticalLineTo(16.5f)
      }
    }
  }

  val ShieldCheck: ImageVector by lazy {
    icon("ShieldCheck") {
      strokePath {
        moveTo(12f, 3f)
        lineTo(19.5f, 6f)
        verticalLineTo(11.5f)
        curveTo(19.5f, 16.2f, 16.3f, 19.6f, 12f, 21f)
        curveTo(7.7f, 19.6f, 4.5f, 16.2f, 4.5f, 11.5f)
        verticalLineTo(6f)
        close()
      }
      strokePath {
        moveTo(8.8f, 12.2f); lineTo(11f, 14.4f); lineTo(15.5f, 9.8f)
      }
    }
  }

  val FileText: ImageVector by lazy {
    icon("FileText") {
      strokePath {
        moveTo(6f, 3.5f); horizontalLineTo(14f); lineTo(18.5f, 8f); verticalLineTo(19f)
        arcTo(1.5f, 1.5f, 0f, false, true, 17f, 20.5f)
        horizontalLineTo(7f)
        arcTo(1.5f, 1.5f, 0f, false, true, 5.5f, 19f)
        verticalLineTo(5f)
        arcTo(1.5f, 1.5f, 0f, false, true, 7f, 3.5f)
        moveTo(14f, 3.5f); verticalLineTo(8f); horizontalLineTo(18.5f)
        moveTo(9f, 12.5f); horizontalLineTo(15f)
        moveTo(9f, 16f); horizontalLineTo(13f)
      }
    }
  }

  val Search: ImageVector by lazy {
    icon("Search") {
      strokePath {
        moveTo(17.5f, 11f)
        arcTo(6.5f, 6.5f, 0f, true, false, 4.5f, 11f)
        arcTo(6.5f, 6.5f, 0f, true, false, 17.5f, 11f)
        moveTo(15.8f, 15.8f); lineTo(20.5f, 20.5f)
      }
    }
  }

  val ChevronDown: ImageVector by lazy {
    icon("ChevronDown") { strokePath { moveTo(6f, 9.5f); lineTo(12f, 15.5f); lineTo(18f, 9.5f) } }
  }

  val ChevronRight: ImageVector by lazy {
    icon("ChevronRight") { strokePath { moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f) } }
  }

  val ChevronLeft: ImageVector by lazy {
    icon("ChevronLeft") { strokePath { moveTo(14.5f, 6f); lineTo(8.5f, 12f); lineTo(14.5f, 18f) } }
  }

  val Sliders: ImageVector by lazy {
    icon("Sliders") {
      strokePath {
        moveTo(4f, 7f); horizontalLineTo(14f)
        moveTo(18f, 7f); horizontalLineTo(20f)
        moveTo(16f, 5f); verticalLineTo(9f)
        moveTo(4f, 12f); horizontalLineTo(7f)
        moveTo(11f, 12f); horizontalLineTo(20f)
        moveTo(9f, 10f); verticalLineTo(14f)
        moveTo(4f, 17f); horizontalLineTo(13f)
        moveTo(17f, 17f); horizontalLineTo(20f)
        moveTo(15f, 15f); verticalLineTo(19f)
      }
    }
  }

  val Power: ImageVector by lazy {
    icon("Power") {
      strokePath {
        moveTo(12f, 3.5f); verticalLineTo(11f)
        moveTo(7f, 6.5f)
        arcTo(7.5f, 7.5f, 0f, true, false, 17f, 6.5f)
      }
    }
  }

  val Trash: ImageVector by lazy {
    icon("Trash") {
      strokePath {
        moveTo(4.5f, 6.5f); horizontalLineTo(19.5f)
        moveTo(9f, 6.5f); verticalLineTo(4.5f); horizontalLineTo(15f); verticalLineTo(6.5f)
        moveTo(6.5f, 6.5f); lineTo(7.3f, 19.2f); arcTo(1.5f, 1.5f, 0f, false, false, 8.8f, 20.5f)
        horizontalLineTo(15.2f); arcTo(1.5f, 1.5f, 0f, false, false, 16.7f, 19.2f); lineTo(17.5f, 6.5f)
        moveTo(10.2f, 10.5f); verticalLineTo(16.5f)
        moveTo(13.8f, 10.5f); verticalLineTo(16.5f)
      }
    }
  }

  val Copy: ImageVector by lazy {
    icon("Copy") {
      strokePath {
        moveTo(10.5f, 9f); horizontalLineTo(18f); arcTo(1.5f, 1.5f, 0f, false, true, 19.5f, 10.5f); verticalLineTo(18f); arcTo(1.5f, 1.5f, 0f, false, true, 18f, 19.5f); horizontalLineTo(10.5f); arcTo(1.5f, 1.5f, 0f, false, true, 9f, 18f); verticalLineTo(10.5f); arcTo(1.5f, 1.5f, 0f, false, true, 10.5f, 9f); close()
        moveTo(15f, 9f); verticalLineTo(6f); arcTo(1.5f, 1.5f, 0f, false, false, 13.5f, 4.5f); horizontalLineTo(6f); arcTo(1.5f, 1.5f, 0f, false, false, 4.5f, 6f); verticalLineTo(13.5f); arcTo(1.5f, 1.5f, 0f, false, false, 6f, 15f); horizontalLineTo(9f)
      }
    }
  }

  val Camera: ImageVector by lazy {
    icon("Camera") {
      strokePath {
        moveTo(5.5f, 7.5f); horizontalLineTo(7f); lineTo(8.5f, 5f); horizontalLineTo(15.5f); lineTo(17f, 7.5f); horizontalLineTo(18.5f)
        arcTo(2f, 2f, 0f, false, true, 20.5f, 9.5f); verticalLineTo(17f); arcTo(2f, 2f, 0f, false, true, 18.5f, 19f)
        horizontalLineTo(5.5f); arcTo(2f, 2f, 0f, false, true, 3.5f, 17f); verticalLineTo(9.5f); arcTo(2f, 2f, 0f, false, true, 5.5f, 7.5f); close()
        moveTo(15.3f, 13f)
        arcTo(3.3f, 3.3f, 0f, true, false, 8.7f, 13f)
        arcTo(3.3f, 3.3f, 0f, true, false, 15.3f, 13f)
      }
    }
  }

  val Battery: ImageVector by lazy {
    icon("Battery") {
      strokePath {
        moveTo(4.5f, 7.5f); horizontalLineTo(17f); arcTo(1.5f, 1.5f, 0f, false, true, 18.5f, 9f); verticalLineTo(15f); arcTo(1.5f, 1.5f, 0f, false, true, 17f, 16.5f); horizontalLineTo(4.5f); arcTo(1.5f, 1.5f, 0f, false, true, 3f, 15f); verticalLineTo(9f); arcTo(1.5f, 1.5f, 0f, false, true, 4.5f, 7.5f); close()
        moveTo(21f, 10f); verticalLineTo(14f)
        moveTo(6.8f, 10.5f); verticalLineTo(13.5f)
        moveTo(10.2f, 10.5f); verticalLineTo(13.5f)
      }
    }
  }

  val Thermometer: ImageVector by lazy {
    icon("Thermometer") {
      strokePath {
        moveTo(14f, 14.5f); verticalLineTo(5.5f)
        arcTo(2f, 2f, 0f, true, false, 10f, 5.5f)
        verticalLineTo(14.5f)
        arcTo(3.8f, 3.8f, 0f, true, false, 14f, 14.5f)
        moveTo(12f, 10.5f); verticalLineTo(16.5f)
      }
    }
  }

  val Gauge: ImageVector by lazy {
    icon("Gauge") {
      strokePath {
        moveTo(4.5f, 17.5f)
        arcTo(8.5f, 8.5f, 0f, true, true, 19.5f, 17.5f)
        moveTo(12f, 13.5f); lineTo(15.8f, 9.2f)
        moveTo(12f, 13.5f); horizontalLineTo(12.01f)
      }
    }
  }

  val CheckCircle: ImageVector by lazy {
    icon("CheckCircle") {
      strokePath {
        moveTo(20.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, false, 3.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, false, 20.5f, 12f)
        moveTo(8.5f, 12.3f); lineTo(10.8f, 14.6f); lineTo(15.8f, 9.6f)
      }
    }
  }

  val AlertTriangle: ImageVector by lazy {
    icon("AlertTriangle") {
      strokePath {
        moveTo(12f, 3.8f); lineTo(20.8f, 19.2f); horizontalLineTo(3.2f); close()
        moveTo(12f, 9.5f); verticalLineTo(13.8f)
        moveTo(12f, 16.6f); horizontalLineTo(12.01f)
      }
    }
  }

  val XCircle: ImageVector by lazy {
    icon("XCircle") {
      strokePath {
        moveTo(20.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, false, 3.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, false, 20.5f, 12f)
        moveTo(9f, 9f); lineTo(15f, 15f)
        moveTo(15f, 9f); lineTo(9f, 15f)
      }
    }
  }

  val Clock: ImageVector by lazy {
    icon("Clock") {
      strokePath {
        moveTo(20.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, false, 3.5f, 12f)
        arcTo(8.5f, 8.5f, 0f, true, false, 20.5f, 12f)
        moveTo(12f, 7.2f); verticalLineTo(12f); lineTo(15.2f, 14f)
      }
    }
  }

  val Close: ImageVector by lazy {
    icon("Close") {
      strokePath {
        moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
        moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
      }
    }
  }

  val ExternalLink: ImageVector by lazy {
    icon("ExternalLink") {
      strokePath {
        moveTo(14f, 4f); horizontalLineTo(20f); verticalLineTo(10f)
        moveTo(10.5f, 13.5f); lineTo(20f, 4f)
        moveTo(18f, 13.5f); verticalLineTo(18f); arcTo(2f, 2f, 0f, false, true, 16f, 20f)
        horizontalLineTo(6.5f); arcTo(2f, 2f, 0f, false, true, 4.5f, 18f)
        verticalLineTo(8f); arcTo(2f, 2f, 0f, false, true, 6.5f, 6f); horizontalLineTo(10.5f)
      }
    }
  }

  val Wrench: ImageVector by lazy {
    icon("Wrench") {
      strokePath {
        moveTo(14.7f, 6.3f)
        arcTo(4.5f, 4.5f, 0f, false, false, 9.2f, 11.8f)
        lineTo(4.3f, 16.7f)
        arcTo(2.1f, 2.1f, 0f, false, false, 7.3f, 19.7f)
        lineTo(12.2f, 14.8f)
        arcTo(4.5f, 4.5f, 0f, false, false, 17.7f, 9.3f)
        lineTo(14.9f, 12.1f)
        lineTo(11.9f, 9.1f)
        close()
      }
    }
  }

  val Share: ImageVector by lazy {
    icon("Share") {
      strokePath {
        moveTo(12f, 3.5f); verticalLineTo(14.5f)
        moveTo(7.5f, 8f); lineTo(12f, 3.5f); lineTo(16.5f, 8f)
        moveTo(4.5f, 13.5f); verticalLineTo(18.5f)
        arcTo(2f, 2f, 0f, false, false, 6.5f, 20.5f)
        horizontalLineTo(17.5f)
        arcTo(2f, 2f, 0f, false, false, 19.5f, 18.5f)
        verticalLineTo(13.5f)
      }
    }
  }
}
