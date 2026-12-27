package com.nlsound.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight inline 24dp Material vector icons (zero material-icons-extended bloat).
 */
object AppIcons {

    val Shield: ImageVector by lazy {
        vec("Shield") {
            moveTo(12f, 2f); lineTo(4f, 5f); verticalLineTo(11f)
            curveTo(4f, 16.55f, 7.41f, 21.74f, 12f, 23f)
            curveTo(16.59f, 21.74f, 20f, 16.55f, 20f, 11f)
            verticalLineTo(5f); close()
            moveTo(18f, 11f)
            curveTo(18f, 15.52f, 15.45f, 19.69f, 12f, 20.93f)
            curveTo(8.55f, 19.69f, 6f, 15.52f, 6f, 11f)
            verticalLineTo(6.39f); lineTo(12f, 4.14f); lineTo(18f, 6.39f); close()
        }
    }

    val Overview: ImageVector by lazy {
        vec("Overview") {
            moveTo(3f, 3f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(3f); close()
            moveTo(5f, 5f); verticalLineTo(9f); horizontalLineTo(9f); verticalLineTo(5f); close()
            moveTo(13f, 3f); horizontalLineTo(21f); verticalLineTo(11f); horizontalLineTo(13f); close()
            moveTo(15f, 5f); verticalLineTo(9f); horizontalLineTo(19f); verticalLineTo(5f); close()
            moveTo(3f, 13f); horizontalLineTo(11f); verticalLineTo(21f); horizontalLineTo(3f); close()
            moveTo(5f, 15f); verticalLineTo(19f); horizontalLineTo(9f); verticalLineTo(15f); close()
            moveTo(13f, 13f); horizontalLineTo(21f); verticalLineTo(21f); horizontalLineTo(13f); close()
            moveTo(15f, 15f); verticalLineTo(19f); horizontalLineTo(19f); verticalLineTo(15f); close()
        }
    }

    val Tune: ImageVector by lazy {
        vec("Tune") {
            moveTo(3f, 17f); verticalLineTo(19f); horizontalLineTo(9f); verticalLineTo(17f); close()
            moveTo(3f, 5f); verticalLineTo(7f); horizontalLineTo(13f); verticalLineTo(5f); close()
            moveTo(13f, 21f); verticalLineTo(19f); horizontalLineTo(21f); verticalLineTo(17f); horizontalLineTo(13f); verticalLineTo(15f); horizontalLineTo(11f); verticalLineTo(21f); close()
            moveTo(7f, 9f); verticalLineTo(11f); horizontalLineTo(3f); verticalLineTo(13f); horizontalLineTo(7f); verticalLineTo(15f); horizontalLineTo(9f); verticalLineTo(9f); close()
            moveTo(21f, 13f); verticalLineTo(11f); horizontalLineTo(11f); verticalLineTo(13f); close()
            moveTo(15f, 9f); horizontalLineTo(17f); verticalLineTo(7f); horizontalLineTo(21f); verticalLineTo(5f); horizontalLineTo(17f); verticalLineTo(3f); horizontalLineTo(15f); close()
        }
    }

    val Diagnostics: ImageVector by lazy {
        vec("Diagnostics") {
            moveTo(3f, 13f); horizontalLineTo(6.5f); lineTo(9.5f, 5.5f); lineTo(14.5f, 18.5f); lineTo(17.5f, 11f); horizontalLineTo(21f)
            verticalLineTo(13f); horizontalLineTo(18.8f); lineTo(14.5f, 22f); lineTo(9.5f, 10.5f); lineTo(7.8f, 15f); horizontalLineTo(3f); close()
        }
    }

    val History: ImageVector by lazy {
        vec("History") {
            moveTo(13f, 3f)
            curveTo(8.03f, 3f, 4f, 7.03f, 4f, 12f)
            horizontalLineTo(1f); lineTo(4.89f, 15.89f); lineTo(4.96f, 16.03f); lineTo(9f, 12f); horizontalLineTo(6f)
            curveTo(6f, 8.13f, 9.13f, 5f, 13f, 5f)
            curveTo(16.87f, 5f, 20f, 8.13f, 20f, 12f)
            curveTo(20f, 15.87f, 16.87f, 19f, 13f, 19f)
            curveTo(11.07f, 19f, 9.32f, 18.21f, 8.06f, 16.94f)
            lineTo(6.64f, 18.36f)
            curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
            curveTo(17.97f, 21f, 22f, 16.97f, 22f, 12f)
            curveTo(22f, 7.03f, 17.97f, 3f, 13f, 3f); close()
            moveTo(12f, 8f); verticalLineTo(13f); lineTo(16.28f, 15.54f); lineTo(17f, 14.33f); lineTo(13.5f, 12.25f); verticalLineTo(8f); close()
        }
    }

    val Info: ImageVector by lazy {
        vec("Info") {
            moveTo(12f, 2f)
            curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
            curveTo(2f, 17.52f, 6.48f, 22f, 12f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
            curveTo(22f, 6.48f, 17.52f, 2f, 12f, 2f); close()
            moveTo(12f, 20f)
            curveTo(7.59f, 20f, 4f, 16.41f, 4f, 12f)
            curveTo(4f, 7.59f, 7.59f, 4f, 12f, 4f)
            curveTo(16.41f, 4f, 20f, 7.59f, 20f, 12f)
            curveTo(20f, 16.41f, 16.41f, 20f, 12f, 20f); close()
            moveTo(11f, 10f); horizontalLineTo(13f); verticalLineTo(17f); horizontalLineTo(11f); close()
            moveTo(11f, 7f); horizontalLineTo(13f); verticalLineTo(9f); horizontalLineTo(11f); close()
        }
    }

    val ArrowBack: ImageVector by lazy {
        vec("ArrowBack") {
            moveTo(20f, 11f); horizontalLineTo(7.83f); lineTo(13.42f, 5.41f); lineTo(12f, 4f)
            lineTo(4f, 12f); lineTo(12f, 20f); lineTo(13.41f, 18.59f); lineTo(7.83f, 13f); horizontalLineTo(20f); close()
        }
    }

    val ChevronRight: ImageVector by lazy {
        vec("ChevronRight") {
            moveTo(10f, 6f); lineTo(8.59f, 7.41f); lineTo(13.17f, 12f); lineTo(8.59f, 16.59f); lineTo(10f, 18f); lineTo(16f, 12f); close()
        }
    }

    val OpenInNew: ImageVector by lazy {
        vec("OpenInNew") {
            moveTo(19f, 19f); horizontalLineTo(5f); verticalLineTo(5f); horizontalLineTo(12f); verticalLineTo(3f)
            horizontalLineTo(5f); curveTo(3.89f, 3f, 3f, 3.9f, 3f, 5f); verticalLineTo(19f)
            curveTo(3f, 20.1f, 3.89f, 21f, 5f, 21f); horizontalLineTo(19f)
            curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(12f); horizontalLineTo(19f); close()
            moveTo(14f, 3f); verticalLineTo(5f); horizontalLineTo(17.59f); lineTo(7.76f, 14.83f)
            lineTo(9.17f, 16.24f); lineTo(19f, 6.41f); verticalLineTo(10f); horizontalLineTo(21f); verticalLineTo(3f); close()
        }
    }

    val Code: ImageVector by lazy {
        vec("Code") {
            moveTo(9.4f, 16.6f); lineTo(4.8f, 12f); lineTo(9.4f, 7.4f); lineTo(8f, 6f); lineTo(2f, 12f); lineTo(8f, 18f); close()
            moveTo(14.6f, 16.6f); lineTo(19.2f, 12f); lineTo(14.6f, 7.4f); lineTo(16f, 6f); lineTo(22f, 12f); lineTo(16f, 18f); close()
        }
    }

    val Send: ImageVector by lazy {
        vec("Send") {
            moveTo(2.01f, 21f); lineTo(23f, 12f); lineTo(2.01f, 3f); lineTo(2f, 10f); lineTo(17f, 12f); lineTo(2f, 14f); close()
        }
    }

    val Upload: ImageVector by lazy {
        vec("Upload") {
            moveTo(9f, 16f); horizontalLineTo(15f); verticalLineTo(10f); horizontalLineTo(19f); lineTo(12f, 3f); lineTo(5f, 10f); horizontalLineTo(9f); close()
            moveTo(5f, 18f); horizontalLineTo(19f); verticalLineTo(20f); horizontalLineTo(5f); close()
        }
    }

    val Download: ImageVector by lazy {
        vec("Download") {
            moveTo(19f, 9f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(9f); verticalLineTo(9f); horizontalLineTo(5f); lineTo(12f, 16f); close()
            moveTo(5f, 18f); horizontalLineTo(19f); verticalLineTo(20f); horizontalLineTo(5f); close()
        }
    }

    val Mic: ImageVector by lazy {
        vec("Mic") {
            moveTo(12f, 14f)
            curveTo(13.66f, 14f, 15f, 12.66f, 15f, 11f)
            verticalLineTo(5f)
            curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
            curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f)
            verticalLineTo(11f)
            curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f); close()
            moveTo(17f, 11f)
            curveTo(17f, 13.76f, 14.76f, 16f, 12f, 16f)
            curveTo(9.24f, 16f, 7f, 13.76f, 7f, 11f)
            horizontalLineTo(5f)
            curveTo(5f, 14.53f, 7.61f, 17.43f, 11f, 17.92f)
            verticalLineTo(21f); horizontalLineTo(13f); verticalLineTo(17.92f)
            curveTo(16.39f, 17.43f, 19f, 14.53f, 19f, 11f); close()
        }
    }

    val Call: ImageVector by lazy {
        vec("Call") {
            moveTo(6.62f, 10.79f)
            curveTo(8.06f, 13.62f, 10.38f, 15.94f, 13.21f, 17.38f)
            lineTo(15.41f, 15.18f)
            curveTo(15.68f, 14.91f, 16.08f, 14.82f, 16.43f, 14.94f)
            curveTo(17.55f, 15.31f, 18.76f, 15.51f, 20f, 15.51f)
            curveTo(20.55f, 15.51f, 21f, 15.96f, 21f, 16.51f)
            verticalLineTo(20f)
            curveTo(21f, 20.55f, 20.55f, 21f, 20f, 21f)
            curveTo(10.61f, 21f, 3f, 13.39f, 3f, 4f)
            curveTo(3f, 3.45f, 3.45f, 3f, 4f, 3f)
            horizontalLineTo(7.5f)
            curveTo(8.05f, 3f, 8.5f, 3.45f, 8.5f, 4f)
            curveTo(8.5f, 5.25f, 8.7f, 6.45f, 9.07f, 7.57f)
            curveTo(9.18f, 7.92f, 9.1f, 8.31f, 8.82f, 8.59f)
            lineTo(6.62f, 10.79f); close()
        }
    }

    val Pause: ImageVector by lazy {
        vec("Pause") {
            moveTo(6f, 19f); horizontalLineTo(10f); verticalLineTo(5f); horizontalLineTo(6f); close()
            moveTo(14f, 5f); verticalLineTo(19f); horizontalLineTo(18f); verticalLineTo(5f); close()
        }
    }

    val Play: ImageVector by lazy {
        vec("Play") {
            moveTo(8f, 5f); verticalLineTo(19f); lineTo(19f, 12f); close()
        }
    }

    val Refresh: ImageVector by lazy {
        vec("Refresh") {
            moveTo(17.65f, 6.35f)
            curveTo(16.2f, 4.9f, 14.21f, 4f, 12f, 4f)
            curveTo(7.58f, 4f, 4.01f, 7.58f, 4.01f, 12f)
            curveTo(4.01f, 16.42f, 7.58f, 20f, 12f, 20f)
            curveTo(15.73f, 20f, 18.84f, 17.45f, 19.73f, 14f)
            horizontalLineTo(17.65f)
            curveTo(16.83f, 16.33f, 14.61f, 18f, 12f, 18f)
            curveTo(8.69f, 18f, 6f, 15.31f, 6f, 12f)
            curveTo(6f, 8.69f, 8.69f, 6f, 12f, 6f)
            curveTo(13.66f, 6f, 15.14f, 6.69f, 16.22f, 7.78f)
            lineTo(13f, 11f); horizontalLineTo(20f); verticalLineTo(4f); close()
        }
    }

    val Settings: ImageVector by lazy {
        vec("Settings") {
            moveTo(19.14f, 12.94f)
            curveTo(19.18f, 12.64f, 19.2f, 12.33f, 19.2f, 12f)
            curveTo(19.2f, 11.68f, 19.18f, 11.36f, 19.13f, 11.06f)
            lineTo(21.16f, 9.48f)
            curveTo(21.34f, 9.34f, 21.39f, 9.07f, 21.28f, 8.87f)
            lineTo(19.36f, 5.55f)
            curveTo(19.24f, 5.33f, 18.99f, 5.26f, 18.77f, 5.33f)
            lineTo(16.38f, 6.29f)
            curveTo(15.88f, 5.91f, 15.35f, 5.59f, 14.76f, 5.35f)
            lineTo(14.4f, 2.81f)
            curveTo(14.36f, 2.57f, 14.16f, 2.4f, 13.92f, 2.4f)
            horizontalLineTo(10.08f)
            curveTo(9.84f, 2.4f, 9.65f, 2.57f, 9.61f, 2.81f)
            lineTo(9.25f, 5.35f)
            curveTo(8.66f, 5.59f, 8.12f, 5.92f, 7.63f, 6.29f)
            lineTo(5.24f, 5.33f)
            curveTo(5.02f, 5.25f, 4.77f, 5.33f, 4.65f, 5.55f)
            lineTo(2.74f, 8.87f)
            curveTo(2.62f, 9.08f, 2.66f, 9.34f, 2.86f, 9.48f)
            lineTo(4.89f, 11.06f)
            curveTo(4.84f, 11.36f, 4.8f, 11.69f, 4.8f, 12f)
            curveTo(4.8f, 12.31f, 4.82f, 12.64f, 4.87f, 12.94f)
            lineTo(2.84f, 14.52f)
            curveTo(2.66f, 14.66f, 2.61f, 14.93f, 2.72f, 15.13f)
            lineTo(4.64f, 18.45f)
            curveTo(4.76f, 18.67f, 5.01f, 18.74f, 5.23f, 18.67f)
            lineTo(7.62f, 17.71f)
            curveTo(8.12f, 18.09f, 8.65f, 18.41f, 9.24f, 18.65f)
            lineTo(9.6f, 21.19f)
            curveTo(9.65f, 21.43f, 9.84f, 21.6f, 10.08f, 21.6f)
            horizontalLineTo(13.92f)
            curveTo(14.16f, 21.6f, 14.36f, 21.43f, 14.39f, 21.19f)
            lineTo(14.75f, 18.65f)
            curveTo(15.34f, 18.41f, 15.88f, 18.09f, 16.37f, 17.71f)
            lineTo(18.76f, 18.67f)
            curveTo(18.98f, 18.75f, 19.23f, 18.67f, 19.35f, 18.45f)
            lineTo(21.27f, 15.13f)
            curveTo(21.39f, 14.91f, 21.34f, 14.66f, 21.15f, 14.52f); close()
            moveTo(12f, 15.6f)
            curveTo(10.02f, 15.6f, 8.4f, 13.98f, 8.4f, 12f)
            curveTo(8.4f, 10.02f, 10.02f, 8.4f, 12f, 8.4f)
            curveTo(13.98f, 8.4f, 15.6f, 10.02f, 15.6f, 12f)
            curveTo(15.6f, 13.98f, 13.98f, 15.6f, 12f, 15.6f); close()
        }
    }

    val Archive: ImageVector by lazy {
        vec("Archive") {
            moveTo(20.54f, 5.23f); lineTo(19.15f, 3.55f)
            curveTo(18.88f, 3.21f, 18.47f, 3f, 18f, 3f); horizontalLineTo(6f)
            curveTo(5.53f, 3f, 5.12f, 3.21f, 4.84f, 3.55f); lineTo(3.46f, 5.23f)
            curveTo(3.17f, 5.57f, 3f, 6.02f, 3f, 6.5f); verticalLineTo(19f)
            curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f); horizontalLineTo(19f)
            curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(6.5f)
            curveTo(21f, 6.02f, 20.83f, 5.57f, 20.54f, 5.23f); close()
            moveTo(6.24f, 5f); horizontalLineTo(17.76f); lineTo(18.59f, 6f); horizontalLineTo(5.42f); close()
            moveTo(5f, 19f); verticalLineTo(8f); horizontalLineTo(19f); verticalLineTo(19f); close()
            moveTo(13.45f, 10f); horizontalLineTo(10.55f); verticalLineTo(13f); horizontalLineTo(8f); lineTo(12f, 17f); lineTo(16f, 13f); horizontalLineTo(13.45f); close()
        }
    }

    val Check: ImageVector by lazy {
        vec("Check") {
            moveTo(9f, 16.17f); lineTo(4.83f, 12f); lineTo(3.41f, 13.41f); lineTo(9f, 19f)
            lineTo(21f, 7f); lineTo(19.59f, 5.59f); close()
        }
    }

    val Close: ImageVector by lazy {
        vec("Close") {
            moveTo(19f, 6.41f); lineTo(17.59f, 5f); lineTo(12f, 10.59f); lineTo(6.41f, 5f)
            lineTo(5f, 6.41f); lineTo(10.59f, 12f); lineTo(5f, 17.59f); lineTo(6.41f, 19f)
            lineTo(12f, 13.41f); lineTo(17.59f, 19f); lineTo(19f, 17.59f); lineTo(13.41f, 12f); close()
        }
    }

    val ChevronDown: ImageVector by lazy {
        vec("ChevronDown") {
            moveTo(7.41f, 8.59f); lineTo(12f, 13.17f); lineTo(16.59f, 8.59f)
            lineTo(18f, 10f); lineTo(12f, 16f); lineTo(6f, 10f); close()
        }
    }

    val ChevronUp: ImageVector by lazy {
        vec("ChevronUp") {
            moveTo(7.41f, 15.41f); lineTo(12f, 10.83f); lineTo(16.59f, 15.41f)
            lineTo(18f, 14f); lineTo(12f, 8f); lineTo(6f, 14f); close()
        }
    }

    val WrapText: ImageVector by lazy {
        vec("WrapText") {
            moveTo(4f, 19f); horizontalLineTo(10f); verticalLineTo(17f); horizontalLineTo(4f); close()
            moveTo(20f, 5f); horizontalLineTo(4f); verticalLineTo(7f); horizontalLineTo(20f); close()
            moveTo(17f, 11f); horizontalLineTo(4f); verticalLineTo(13f); horizontalLineTo(17.25f)
            curveTo(18.35f, 13f, 19.25f, 13.9f, 19.25f, 15f)
            curveTo(19.25f, 16.1f, 18.35f, 17f, 17.25f, 17f)
            horizontalLineTo(15f); verticalLineTo(15f); lineTo(11f, 18f); lineTo(15f, 21f)
            verticalLineTo(19f); horizontalLineTo(17f)
            curveTo(19.21f, 19f, 21f, 17.21f, 21f, 15f)
            curveTo(21f, 12.79f, 19.21f, 11f, 17f, 11f); close()
        }
    }

    val FileCode: ImageVector by lazy {
        vec("FileCode") {
            moveTo(14f, 2f); horizontalLineTo(6f)
            curveTo(4.9f, 2f, 4f, 2.9f, 4f, 4f); verticalLineTo(20f)
            curveTo(4f, 21.1f, 4.89f, 22f, 5.99f, 22f); horizontalLineTo(18f)
            curveTo(19.1f, 22f, 20f, 21.1f, 20f, 20f); verticalLineTo(8f); close()
            moveTo(18f, 20f); horizontalLineTo(6f); verticalLineTo(4f); horizontalLineTo(13f)
            verticalLineTo(9f); horizontalLineTo(18f); close()
            moveTo(8f, 14f); horizontalLineTo(16f); verticalLineTo(15.5f); horizontalLineTo(8f); close()
            moveTo(8f, 11f); horizontalLineTo(12f); verticalLineTo(12.5f); horizontalLineTo(8f); close()
            moveTo(8f, 17f); horizontalLineTo(14f); verticalLineTo(18.5f); horizontalLineTo(8f); close()
        }
    }

    val Layers: ImageVector by lazy {
        vec("Layers") {
            moveTo(11.99f, 18.54f); lineTo(4.62f, 12.81f); lineTo(3f, 14.07f); lineTo(12f, 21.07f)
            lineTo(21f, 14.07f); lineTo(19.37f, 12.8f); close()
            moveTo(12f, 16f); lineTo(19.36f, 10.27f); lineTo(21f, 9f); lineTo(12f, 2f)
            lineTo(3f, 9f); lineTo(4.63f, 10.27f); close()
            moveTo(12f, 4.53f); lineTo(17.74f, 9f); lineTo(12f, 13.47f); lineTo(6.26f, 9f); close()
        }
    }

    val Warning: ImageVector by lazy {
        vec("Warning") {
            moveTo(1f, 21f); horizontalLineTo(23f); lineTo(12f, 2f); close()
            moveTo(13f, 18f); horizontalLineTo(11f); verticalLineTo(16f); horizontalLineTo(13f); close()
            moveTo(13f, 14f); horizontalLineTo(11f); verticalLineTo(10f); horizontalLineTo(13f); close()
        }
    }

    val Copy: ImageVector by lazy {
        vec("Copy") {
            moveTo(16f, 1f); horizontalLineTo(4f)
            curveTo(2.9f, 1f, 2f, 1.9f, 2f, 3f); verticalLineTo(17f); horizontalLineTo(4f)
            verticalLineTo(3f); horizontalLineTo(16f); close()
            moveTo(19f, 5f); horizontalLineTo(8f)
            curveTo(6.9f, 5f, 6f, 5.9f, 6f, 7f); verticalLineTo(21f)
            curveTo(6f, 22.1f, 6.9f, 23f, 8f, 23f); horizontalLineTo(19f)
            curveTo(20.1f, 23f, 21f, 22.1f, 21f, 21f); verticalLineTo(7f)
            curveTo(21f, 5.9f, 20.1f, 5f, 19f, 5f); close()
            moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineTo(19f); close()
        }
    }

    val Search: ImageVector by lazy {
        vec("Search") {
            moveTo(15.5f, 14f); horizontalLineTo(14.71f); lineTo(14.43f, 13.73f)
            curveTo(15.41f, 12.59f, 16f, 11.11f, 16f, 9.5f)
            curveTo(16f, 5.91f, 13.09f, 3f, 9.5f, 3f)
            curveTo(5.91f, 3f, 3f, 5.91f, 3f, 9.5f)
            curveTo(3f, 13.09f, 5.91f, 16f, 9.5f, 16f)
            curveTo(11.11f, 16f, 12.59f, 15.41f, 13.73f, 14.43f)
            lineTo(14f, 14.71f); verticalLineTo(15.5f); lineTo(19f, 20.49f); lineTo(20.49f, 19f); close()
            moveTo(9.5f, 14f)
            curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f)
            curveTo(5f, 7.01f, 7.01f, 5f, 9.5f, 5f)
            curveTo(11.99f, 5f, 14f, 7.01f, 14f, 9.5f)
            curveTo(14f, 11.99f, 11.99f, 14f, 9.5f, 14f); close()
        }
    }

    val SurroundSound: ImageVector by lazy {
        vec("SurroundSound") {
            moveTo(20f, 4f); horizontalLineTo(4f)
            curveTo(2.9f, 4f, 2f, 4.9f, 2f, 6f); verticalLineTo(18f)
            curveTo(2f, 19.1f, 2.9f, 20f, 4f, 20f); horizontalLineTo(20f)
            curveTo(21.1f, 20f, 22f, 19.1f, 22f, 18f); verticalLineTo(6f)
            curveTo(22f, 4.9f, 21.1f, 4f, 20f, 4f); close()
            moveTo(20f, 18f); horizontalLineTo(4f); verticalLineTo(6f); horizontalLineTo(20f); close()
            moveTo(8.5f, 8f); horizontalLineTo(6f); verticalLineTo(16f); horizontalLineTo(8.5f)
            curveTo(10.43f, 16f, 12f, 14.21f, 12f, 12f)
            curveTo(12f, 9.79f, 10.43f, 8f, 8.5f, 8f); close()
            moveTo(15.5f, 8f)
            curveTo(13.57f, 8f, 12f, 9.79f, 12f, 12f)
            curveTo(12f, 14.21f, 13.57f, 16f, 15.5f, 16f); horizontalLineTo(18f); verticalLineTo(8f); close()
        }
    }

    val GraphicEq: ImageVector by lazy {
        vec("GraphicEq") {
            moveTo(7f, 18f); horizontalLineTo(9f); verticalLineTo(6f); horizontalLineTo(7f); close()
            moveTo(11f, 22f); horizontalLineTo(13f); verticalLineTo(2f); horizontalLineTo(11f); close()
            moveTo(3f, 14f); horizontalLineTo(5f); verticalLineTo(10f); horizontalLineTo(3f); close()
            moveTo(15f, 18f); horizontalLineTo(17f); verticalLineTo(6f); horizontalLineTo(15f); close()
            moveTo(19f, 14f); horizontalLineTo(21f); verticalLineTo(10f); horizontalLineTo(19f); close()
        }
    }

    val Headphones: ImageVector by lazy {
        vec("Headphones") {
            moveTo(12f, 3f)
            curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f); verticalLineTo(19f)
            curveTo(3f, 20.1f, 3.9f, 21f, 5f, 21f); horizontalLineTo(9f); verticalLineTo(13f); horizontalLineTo(5f); verticalLineTo(12f)
            curveTo(5f, 8.13f, 8.13f, 5f, 12f, 5f)
            curveTo(15.87f, 5f, 19f, 8.13f, 19f, 12f); verticalLineTo(13f); horizontalLineTo(15f); verticalLineTo(21f)
            horizontalLineTo(19f); curveTo(20.1f, 21f, 21f, 20.1f, 21f, 19f); verticalLineTo(12f)
            curveTo(21f, 7.03f, 16.97f, 3f, 12f, 3f); close()
        }
    }

    val Speaker: ImageVector by lazy {
        vec("Speaker") {
            moveTo(17f, 2f); horizontalLineTo(7f)
            curveTo(5.9f, 2f, 5f, 2.9f, 5f, 4f); verticalLineTo(20f)
            curveTo(5f, 21.1f, 5.9f, 22f, 7f, 22f); horizontalLineTo(17f)
            curveTo(18.1f, 22f, 19f, 21.1f, 19f, 20f); verticalLineTo(4f)
            curveTo(19f, 2.9f, 18.1f, 2f, 17f, 2f); close()
            moveTo(12f, 5f); curveTo(13.1f, 5f, 14f, 5.9f, 14f, 7f)
            curveTo(14f, 8.1f, 13.1f, 9f, 12f, 9f); curveTo(10.9f, 9f, 10f, 8.1f, 10f, 7f)
            curveTo(10f, 5.9f, 10.9f, 5f, 12f, 5f); close()
            moveTo(12f, 19f); curveTo(9.79f, 19f, 8f, 17.21f, 8f, 15f)
            curveTo(8f, 12.79f, 9.79f, 11f, 12f, 11f); curveTo(14.21f, 11f, 16f, 12.79f, 16f, 15f)
            curveTo(16f, 17.21f, 14.21f, 19f, 12f, 19f); close()
        }
    }

    val Bluetooth: ImageVector by lazy {
        vec("Bluetooth") {
            moveTo(17.71f, 7.71f); lineTo(12f, 2f); horizontalLineTo(11f); verticalLineTo(9.59f)
            lineTo(6.41f, 5f); lineTo(5f, 6.41f); lineTo(10.59f, 12f); lineTo(5f, 17.59f)
            lineTo(6.41f, 19f); lineTo(11f, 14.41f); verticalLineTo(22f); horizontalLineTo(12f)
            lineTo(17.71f, 16.29f); lineTo(13.41f, 12f); close()
            moveTo(13f, 5.83f); lineTo(14.88f, 7.71f); lineTo(13f, 9.59f); close()
            moveTo(14.88f, 16.29f); lineTo(13f, 18.17f); verticalLineTo(14.41f); close()
        }
    }

    val Memory: ImageVector by lazy {
        vec("Memory") {
            moveTo(15f, 9f); horizontalLineTo(9f); verticalLineTo(15f); horizontalLineTo(15f); close()
            moveTo(13f, 13f); horizontalLineTo(11f); verticalLineTo(11f); horizontalLineTo(13f); close()
            moveTo(21f, 11f); verticalLineTo(9f); horizontalLineTo(19f); verticalLineTo(7f)
            curveTo(19f, 5.9f, 18.1f, 5f, 17f, 5f); horizontalLineTo(15f); verticalLineTo(3f); horizontalLineTo(13f)
            verticalLineTo(5f); horizontalLineTo(11f); verticalLineTo(3f); horizontalLineTo(9f); verticalLineTo(5f)
            horizontalLineTo(7f); curveTo(5.9f, 5f, 5f, 5.9f, 5f, 7f); verticalLineTo(9f); horizontalLineTo(3f)
            verticalLineTo(11f); horizontalLineTo(5f); verticalLineTo(13f); horizontalLineTo(3f); verticalLineTo(15f)
            horizontalLineTo(5f); verticalLineTo(17f); curveTo(5f, 18.1f, 5.9f, 19f, 7f, 19f); horizontalLineTo(9f)
            verticalLineTo(21f); horizontalLineTo(11f); verticalLineTo(19f); horizontalLineTo(13f); verticalLineTo(21f)
            horizontalLineTo(15f); verticalLineTo(19f); horizontalLineTo(17f); curveTo(18.1f, 19f, 19f, 18.1f, 19f, 17f)
            verticalLineTo(15f); horizontalLineTo(21f); verticalLineTo(13f); horizontalLineTo(19f); verticalLineTo(11f); close()
            moveTo(17f, 17f); horizontalLineTo(7f); verticalLineTo(7f); horizontalLineTo(17f); close()
        }
    }

    val Restore: ImageVector by lazy {
        vec("Restore") {
            moveTo(13f, 3f); curveTo(8.03f, 3f, 4f, 7.03f, 4f, 12f); horizontalLineTo(1f)
            lineTo(4.89f, 15.89f); lineTo(9f, 12f); horizontalLineTo(6f)
            curveTo(6f, 8.13f, 9.13f, 5f, 13f, 5f); curveTo(16.87f, 5f, 20f, 8.13f, 20f, 12f)
            curveTo(20f, 15.87f, 16.87f, 19f, 13f, 19f); curveTo(11.07f, 19f, 9.32f, 18.21f, 8.06f, 16.94f)
            lineTo(6.64f, 18.36f); curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
            curveTo(17.97f, 21f, 22f, 16.97f, 22f, 12f); curveTo(22f, 7.03f, 17.97f, 3f, 13f, 3f); close()
        }
    }

    val Add: ImageVector by lazy {
        vec("Add") {
            moveTo(19f, 13f); horizontalLineTo(13f); verticalLineTo(19f); horizontalLineTo(11f)
            verticalLineTo(13f); horizontalLineTo(5f); verticalLineTo(11f); horizontalLineTo(11f)
            verticalLineTo(5f); horizontalLineTo(13f); verticalLineTo(11f); horizontalLineTo(19f); close()
        }
    }

    val Delete: ImageVector by lazy {
        vec("Delete") {
            moveTo(6f, 19f); curveTo(6f, 20.1f, 6.9f, 21f, 8f, 21f); horizontalLineTo(16f)
            curveTo(17.1f, 21f, 18f, 20.1f, 18f, 19f); verticalLineTo(7f); horizontalLineTo(6f); close()
            moveTo(19f, 4f); horizontalLineTo(15.5f); lineTo(14.5f, 3f); horizontalLineTo(9.5f)
            lineTo(8.5f, 4f); horizontalLineTo(5f); verticalLineTo(6f); horizontalLineTo(19f); close()
        }
    }

    val Sparkle: ImageVector by lazy {
        vec("Sparkle") {
            moveTo(12f, 2f); lineTo(14.4f, 9.6f); lineTo(22f, 12f); lineTo(14.4f, 14.4f)
            lineTo(12f, 22f); lineTo(9.6f, 14.4f); lineTo(2f, 12f); lineTo(9.6f, 9.6f); close()
        }
    }

    val Palette: ImageVector by lazy {
        vec("Palette") {
            moveTo(12f, 3f)
            curveTo(7.03f, 3f, 3f, 7.03f, 3f, 12f)
            curveTo(3f, 16.97f, 7.03f, 21f, 12f, 21f)
            curveTo(13.1f, 21f, 14f, 20.1f, 14f, 19f)
            curveTo(14f, 18.48f, 13.8f, 18.01f, 13.48f, 17.65f)
            curveTo(13.17f, 17.31f, 12.99f, 16.86f, 12.99f, 16.36f)
            curveTo(12.99f, 15.26f, 13.89f, 14.36f, 14.99f, 14.36f)
            horizontalLineTo(17f)
            curveTo(19.76f, 14.36f, 22f, 12.12f, 22f, 9.36f)
            curveTo(22f, 5.85f, 17.52f, 3f, 12f, 3f); close()
            moveTo(6.5f, 12f); curveTo(5.67f, 12f, 5f, 11.33f, 5f, 10.5f); curveTo(5f, 9.67f, 5.67f, 9f, 6.5f, 9f); curveTo(7.33f, 9f, 8f, 9.67f, 8f, 10.5f); curveTo(8f, 11.33f, 7.33f, 12f, 6.5f, 12f); close()
            moveTo(9.5f, 8f); curveTo(8.67f, 8f, 8f, 7.33f, 8f, 6.5f); curveTo(8f, 5.67f, 8.67f, 5f, 9.5f, 5f); curveTo(10.33f, 5f, 11f, 5.67f, 11f, 6.5f); curveTo(11f, 7.33f, 10.33f, 8f, 9.5f, 8f); close()
            moveTo(14.5f, 8f); curveTo(13.67f, 8f, 13f, 7.33f, 13f, 6.5f); curveTo(13f, 5.67f, 13.67f, 5f, 14.5f, 5f); curveTo(15.33f, 5f, 16f, 5.67f, 16f, 6.5f); curveTo(16f, 7.33f, 15.33f, 8f, 14.5f, 8f); close()
            moveTo(17.5f, 12f); curveTo(16.67f, 12f, 16f, 11.33f, 16f, 10.5f); curveTo(16f, 9.67f, 16.67f, 9f, 17.5f, 9f); curveTo(18.33f, 9f, 19f, 9.67f, 19f, 10.5f); curveTo(19f, 11.33f, 18.33f, 12f, 17.5f, 12f); close()
        }
    }

    val Language: ImageVector by lazy {
        vec("Language") {
            moveTo(11.99f, 2f)
            curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
            curveTo(2f, 17.52f, 6.47f, 22f, 11.99f, 22f)
            curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f)
            curveTo(22f, 6.48f, 17.52f, 2f, 11.99f, 2f); close()
            moveTo(18.92f, 8f); horizontalLineTo(15.97f); curveTo(15.65f, 6.75f, 15.19f, 5.55f, 14.59f, 4.44f)
            curveTo(16.43f, 5.07f, 17.96f, 6.35f, 18.92f, 8f); close()
            moveTo(12f, 4.04f); curveTo(12.83f, 5.24f, 13.48f, 6.57f, 13.91f, 8f); horizontalLineTo(10.09f)
            curveTo(10.52f, 6.57f, 11.17f, 5.24f, 12f, 4.04f); close()
            moveTo(4.26f, 14f); curveTo(4.1f, 13.36f, 4f, 12.69f, 4f, 12f); curveTo(4f, 11.31f, 4.1f, 10.64f, 4.26f, 10f)
            horizontalLineTo(7.64f); curveTo(7.56f, 10.66f, 7.5f, 11.32f, 7.5f, 12f); curveTo(7.5f, 12.68f, 7.56f, 13.34f, 7.64f, 14f); close()
            moveTo(5.08f, 16f); horizontalLineTo(8.03f); curveTo(8.35f, 17.25f, 8.81f, 18.45f, 9.41f, 19.56f)
            curveTo(7.57f, 18.93f, 6.04f, 17.66f, 5.08f, 16f); close()
            moveTo(8.03f, 8f); horizontalLineTo(5.08f); curveTo(6.04f, 6.34f, 7.57f, 5.07f, 9.41f, 4.44f)
            curveTo(8.81f, 5.55f, 8.35f, 6.75f, 8.03f, 8f); close()
            moveTo(12f, 19.96f); curveTo(11.17f, 18.76f, 10.52f, 17.43f, 10.09f, 16f); horizontalLineTo(13.91f)
            curveTo(13.48f, 17.43f, 12.83f, 18.76f, 12f, 19.96f); close()
            moveTo(14.34f, 14f); horizontalLineTo(9.66f); curveTo(9.57f, 13.34f, 9.5f, 12.68f, 9.5f, 12f)
            curveTo(9.5f, 11.32f, 9.57f, 10.65f, 9.66f, 10f); horizontalLineTo(14.34f)
            curveTo(14.43f, 10.65f, 14.5f, 11.32f, 14.5f, 12f); curveTo(14.5f, 12.68f, 14.43f, 13.34f, 14.34f, 14f); close()
            moveTo(14.59f, 19.56f); curveTo(15.19f, 18.45f, 15.65f, 17.25f, 15.97f, 16f); horizontalLineTo(18.92f)
            curveTo(17.96f, 17.65f, 16.43f, 18.93f, 14.59f, 19.56f); close()
            moveTo(16.36f, 14f); curveTo(16.44f, 13.34f, 16.5f, 12.68f, 16.5f, 12f); curveTo(16.5f, 11.32f, 16.44f, 10.66f, 16.36f, 10f)
            horizontalLineTo(19.74f); curveTo(19.9f, 10.64f, 20f, 11.31f, 20f, 12f); curveTo(20f, 12.69f, 19.9f, 13.36f, 19.74f, 14f); close()
        }
    }

    private fun vec(
        name: String,
        build: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit,
    ): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black), pathBuilder = build)
        }.build()
    }
}
