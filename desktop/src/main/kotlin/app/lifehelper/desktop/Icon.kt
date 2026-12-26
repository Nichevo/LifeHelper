package app.lifehelper.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's sprout icon, the same drawing as the phone's launcher icon, on a rounded square. */
val AppIcon: ImageVector = ImageVector.Builder("LifeHelper", 108.dp, 108.dp, 108f, 108f).apply {
    addPath(
        addPathNodes("M24,0H84A24,24 0 0 1 108,24V84A24,24 0 0 1 84,108H24A24,24 0 0 1 0,84V24A24,24 0 0 1 24,0Z"),
        fill = SolidColor(Color(0xFF2A2F33)),
    )
    // The phone draws the sprout inside the launcher's safe zone; a PC icon has no mask, so it is drawn larger.
    addGroup(scaleX = 1.5f, scaleY = 1.5f)
    addPath(addPathNodes("M22,54H50"), stroke = SolidColor(Color(0xFFF2C66D)), strokeLineWidth = 3.5f, strokeLineCap = StrokeCap.Round)
    addPath(addPathNodes("M36,54V30"), stroke = SolidColor(Color.White), strokeLineWidth = 3.5f, strokeLineCap = StrokeCap.Round)
    addPath(addPathNodes("M36,42C25,42 19,34 20,24C31,24 36,31 36,42Z"), fill = SolidColor(Color(0xFF9FD3CC)))
    addPath(addPathNodes("M36,33C46,33 53,26 52,16C41,16 36,22 36,33Z"), fill = SolidColor(Color(0xFF2F9A93)))
    clearGroup()
}.build()
