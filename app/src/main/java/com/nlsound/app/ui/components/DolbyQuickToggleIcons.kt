package com.nlsound.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import com.nlsound.app.ui.state.QuickToggleId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** DaxTune’s quick control glyphs, cached independently of the layout order. */
internal object DolbyQuickToggleIcons {
    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            strokePath(3.6f) {
                moveTo(5.28f, 15.36f)
                lineTo(12f, 8.16f)
                lineTo(18.72f, 15.36f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            strokePath(3.6f) {
                moveTo(5.28f, 8.64f)
                lineTo(12f, 15.84f)
                lineTo(18.72f, 8.64f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            line(5.28f, 12f, 18.72f, 12f, strokeWidth = 3.6f)
            line(12f, 5.28f, 12f, 18.72f, strokeWidth = 3.6f)
        }
    }

    val Minus: ImageVector by lazy {
        icon("Minus") {
            line(5.28f, 12f, 18.72f, 12f, strokeWidth = 3.6f)
        }
    }

    private val Bass: ImageVector by lazy {
        icon("Bass") {
            circleStroke(12f, 12f, 9.84f, 2.52f)
            filledCircle(12f, 12f, 4.08f)
        }
    }

    private val Surround: ImageVector by lazy {
        icon("Surround") {
            filledCircle(12f, 12f, 2.88f)
            arcStroke(12f, 12f, 9.12f, startDegrees = -55f, endDegrees = 55f, strokeWidth = 2.52f)
            arcStroke(12f, 12f, 9.12f, startDegrees = 125f, endDegrees = 235f, strokeWidth = 2.52f)
        }
    }

    private val Dialogue: ImageVector by lazy {
        icon("Dialogue") {
            line(4.32f, 9.6f, 4.32f, 14.4f, 2.52f)
            line(9.36f, 4.32f, 9.36f, 19.68f, 2.52f)
            line(14.64f, 6.72f, 14.64f, 17.28f, 2.52f)
            line(19.68f, 9.12f, 19.68f, 14.88f, 2.52f)
        }
    }

    private val Leveler: ImageVector by lazy {
        icon("Leveler") {
            line(2.88f, 5.76f, 21.12f, 5.76f, strokeWidth = 2.142f, alpha = 0.55f)
            line(2.88f, 18.24f, 21.12f, 18.24f, strokeWidth = 2.142f, alpha = 0.55f)
            line(3.84f, 12f, 20.16f, 12f, strokeWidth = 2.898f)
            filledCircle(12f, 12f, 2.64f)
        }
    }

    private val Geq: ImageVector by lazy {
        icon("GEQ") {
            line(5.28f, 3.84f, 5.28f, 20.16f, strokeWidth = 2.268f, alpha = 0.45f)
            line(12f, 3.84f, 12f, 20.16f, strokeWidth = 2.268f, alpha = 0.45f)
            line(18.72f, 3.84f, 18.72f, 20.16f, strokeWidth = 2.268f, alpha = 0.45f)
            filledCircle(5.28f, 14.88f, 2.4f)
            filledCircle(12f, 7.68f, 2.4f)
            filledCircle(18.72f, 12f, 2.4f)
        }
    }

    private val Peq: ImageVector by lazy {
        icon("PEQ") {
            strokePath(2.52f) {
                moveTo(2.4f, 15.84f)
                curveTo(7.68f, 15.84f, 8.64f, 5.28f, 12.48f, 6.24f)
                curveTo(16.32f, 7.2f, 17.28f, 17.28f, 21.6f, 13.44f)
            }
            filledCircle(12.48f, 6.24f, 2.16f)
        }
    }

    private val Ieq: ImageVector by lazy {
        icon("IEQ") {
            strokePath(2.52f) {
                moveTo(12f, 2.88f)
                lineTo(14.4f, 9.6f)
                lineTo(21.12f, 12f)
                lineTo(14.4f, 14.4f)
                lineTo(12f, 21.12f)
                lineTo(9.6f, 14.4f)
                lineTo(2.88f, 12f)
                lineTo(9.6f, 9.6f)
                close()
            }
        }
    }

    private val Optimizer: ImageVector by lazy {
        icon("Optimizer") {
            line(2.88f, 12f, 21.12f, 12f, strokeWidth = 2.016f, alpha = 0.45f)
            strokePath(2.52f) {
                moveTo(3.36f, 17.28f)
                lineTo(10.08f, 7.68f)
                lineTo(15.36f, 13.92f)
                lineTo(20.64f, 5.76f)
            }
        }
    }

    private val VirtualBass: ImageVector by lazy {
        icon("VirtualBass") {
            filledCircle(12f, 12f, 3.6f)
            circleStroke(12f, 12f, 7.2f, 2.52f, alpha = 0.65f)
            circleStroke(12f, 12f, 10.56f, 2.52f, alpha = 0.35f)
        }
    }

    private val SurroundDecoder: ImageVector by lazy {
        icon("SurroundDecoder") {
            roundRect(x = 3.36f, y = 3.36f, width = 5.76f, height = 5.76f, corner = 1.44f)
            roundRect(x = 14.88f, y = 3.36f, width = 5.76f, height = 5.76f, corner = 1.44f)
            roundRect(x = 3.36f, y = 14.88f, width = 5.76f, height = 5.76f, corner = 1.44f)
            roundRect(x = 14.88f, y = 14.88f, width = 5.76f, height = 5.76f, corner = 1.44f)
            filledCircle(12f, 12f, 2.4f)
        }
    }

    private val BassMbdrc: ImageVector by lazy {
        icon("BassMbdrc") {
            line(4.8f, 18.72f, 4.8f, 6.72f, strokeWidth = 3.15f)
            line(12f, 18.72f, 12f, 10.56f, strokeWidth = 3.15f)
            line(19.2f, 18.72f, 19.2f, 13.92f, strokeWidth = 3.15f)
        }
    }

    private val VolumeModeler: ImageVector by lazy {
        icon("VolumeModeler") {
            arcStroke(12f, 12f, 8.64f, startDegrees = 140f, endDegrees = 400f, strokeWidth = 2.52f)
            line(12f, 12.48f, 17.28f, 7.2f, strokeWidth = 2.52f)
            filledCircle(12f, 12.48f, 2.16f)
        }
    }

    fun forQuickToggle(kind: QuickToggleId): ImageVector = when (kind) {
        QuickToggleId.BASS -> Bass
        QuickToggleId.SURROUND -> Surround
        QuickToggleId.DIALOGUE -> Dialogue
        QuickToggleId.LEVELER -> Leveler
        QuickToggleId.GEQ -> Geq
        QuickToggleId.PEQ -> Peq
        QuickToggleId.IEQ -> Ieq
        QuickToggleId.OPTIMIZER -> Optimizer
        QuickToggleId.VIRTUAL_BASS -> VirtualBass
        QuickToggleId.SURROUND_DECODER -> SurroundDecoder
        QuickToggleId.BASS_MBDRC -> BassMbdrc
        QuickToggleId.VOLUME_MODELER -> VolumeModeler
    }
}

private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply(block).build()

private fun ImageVector.Builder.strokePath(strokeWidth: Float, alpha: Float = 1f, block: PathBuilder.() -> Unit) {
    path(
        stroke = SolidColor(Color.Black),
        strokeAlpha = alpha,
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = block,
    )
}

private fun ImageVector.Builder.line(
    x1: Float, y1: Float, x2: Float, y2: Float, strokeWidth: Float, alpha: Float = 1f,
) {
    strokePath(strokeWidth, alpha) {
        moveTo(x1, y1)
        lineTo(x2, y2)
    }
}

private fun PathBuilder.circle(cx: Float, cy: Float, radius: Float) {
    moveTo(cx, cy - radius)
    arcTo(radius, radius, 0f, false, true, cx, cy + radius)
    arcTo(radius, radius, 0f, false, true, cx, cy - radius)
    close()
}

private fun ImageVector.Builder.filledCircle(cx: Float, cy: Float, radius: Float) {
    path(fill = SolidColor(Color.Black)) { circle(cx, cy, radius) }
}

private fun ImageVector.Builder.circleStroke(
    cx: Float, cy: Float, radius: Float, strokeWidth: Float, alpha: Float = 1f,
) {
    strokePath(strokeWidth, alpha) { circle(cx, cy, radius) }
}

private fun ImageVector.Builder.roundRect(x: Float, y: Float, width: Float, height: Float, corner: Float) {
    path(fill = SolidColor(Color.Black)) {
        moveTo(x + corner, y)
        lineTo(x + width - corner, y)
        quadTo(x + width, y, x + width, y + corner)
        lineTo(x + width, y + height - corner)
        quadTo(x + width, y + height, x + width - corner, y + height)
        lineTo(x + corner, y + height)
        quadTo(x, y + height, x, y + height - corner)
        lineTo(x, y + corner)
        quadTo(x, y, x + corner, y)
        close()
    }
}

private fun ImageVector.Builder.arcStroke(
    cx: Float, cy: Float, radius: Float, startDegrees: Float, endDegrees: Float, strokeWidth: Float,
) {
    val start = startDegrees * PI / 180.0
    val end = endDegrees * PI / 180.0
    strokePath(strokeWidth) {
        moveTo(cx + radius * cos(start).toFloat(), cy + radius * sin(start).toFloat())
        arcTo(
            radius, radius, 0f,
            isMoreThanHalf = endDegrees - startDegrees > 180f,
            isPositiveArc = true,
            x1 = cx + radius * cos(end).toFloat(),
            y1 = cy + radius * sin(end).toFloat(),
        )
    }
}
