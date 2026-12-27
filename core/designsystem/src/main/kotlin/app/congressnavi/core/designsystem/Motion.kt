package app.congressnavi.core.designsystem

import android.content.Context
import android.provider.Settings

/** Whether the visitor turned off animations in the system. */
public val Context.isMotionReduced: Boolean
    get() = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
