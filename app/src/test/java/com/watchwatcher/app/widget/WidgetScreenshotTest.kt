package com.watchwatcher.app.widget

import android.app.Activity
import android.content.Context
import android.os.Looper
import android.view.ViewGroup
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import com.watchwatcher.app.data.settings.AppPalette
import com.watchwatcher.app.ui.NativeGraphicsWarmUp
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pictures of each widget at the sizes it supports, drawn the way the launcher draws them (the
 * widget's RemoteViews applied to a view), for the README and to check the layouts by eye.
 * Run with -Proborazzi.test.record=true; images go to build/outputs/roborazzi/widget-*.png.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], qualifiers = "w411dp-h891dp-xhdpi")
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class WidgetScreenshotTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun widgets() {
        NativeGraphicsWarmUp.ensure()
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        val sample = WidgetData.sample
        // A drawn stand-in for a brand photo, so the photo layouts can be seen too.
        val photo = sampleDial()
        val withPhotos = sample.copy(
            content = sample.content.copy(
                suggestion = sample.content.suggestion?.copy(imageUrl = "photo:bb58"),
                prices = sample.content.prices.mapIndexed { i, d -> if (i == 1) d.copy(imageUrl = "photo:explorer") else d },
            ),
            images = mapOf("photo:bb58" to photo, "photo:explorer" to photo),
        )
        val green = withPhotos.copy(palette = AppPalette.RACING_GREEN)
        val logged = withPhotos.copy(
            content = withPhotos.content.copy(wearing = withPhotos.content.suggestion, suggestion = null, suggestionReason = null),
            palette = AppPalette.BURGUNDY,
        )

        shot("widget-main-strip", DpSize(320.dp, 72.dp), withPhotos) { WatchWidgetBody(it) }
        shot("widget-main-small", DpSize(150.dp, 160.dp), withPhotos) { WatchWidgetBody(it) }
        shot("widget-main-standard", DpSize(320.dp, 130.dp), withPhotos) { WatchWidgetBody(it) }
        shot("widget-main-4x2", DpSize(330.dp, 190.dp), withPhotos) { WatchWidgetBody(it) }
        shot("widget-main-large", DpSize(330.dp, 390.dp), withPhotos) { WatchWidgetBody(it) }
        shot("widget-main-logged", DpSize(330.dp, 190.dp), logged) { WatchWidgetBody(it) }
        shot("widget-today-tile", DpSize(90.dp, 90.dp), withPhotos) { TodayWidgetBody(it) }
        shot("widget-today-square", DpSize(160.dp, 170.dp), withPhotos) { TodayWidgetBody(it) }
        shot("widget-today-wide", DpSize(330.dp, 150.dp), green) { TodayWidgetBody(it) }
        shot("widget-today-large", DpSize(240.dp, 290.dp), green) { TodayWidgetBody(it) }
        shot("widget-today-logged", DpSize(160.dp, 170.dp), logged) { TodayWidgetBody(it) }
        shot("widget-deals-small", DpSize(160.dp, 160.dp), withPhotos) { DealsWidgetBody(it) }
        shot("widget-deals-tall", DpSize(330.dp, 250.dp), withPhotos) { DealsWidgetBody(it) }
        shot("widget-deals-dark-green", DpSize(330.dp, 250.dp), green, dark = true) { DealsWidgetBody(it) }
        shot("widget-main-dark", DpSize(330.dp, 190.dp), withPhotos, dark = true) { WatchWidgetBody(it) }
        shot("widget-main-empty", DpSize(330.dp, 190.dp), WidgetState(WidgetContent())) { WatchWidgetBody(it) }
    }

    private fun shot(name: String, size: DpSize, state: WidgetState, dark: Boolean = false, body: @Composable (WidgetState) -> Unit) {
        val context = if (!dark) context else context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
            },
        )
        val views = runBlocking {
            GlanceRemoteViews().compose(context, size) { WidgetTheme(state) { body(state) } }.remoteViews
        }
        val density = context.resources.displayMetrics.density
        val w = (size.width.value * density).roundToInt()
        val h = (size.height.value * density).roundToInt()
        val pad = (12 * density).roundToInt()
        // A plain "wallpaper" around the widget, like a home screen.
        val frame = FrameLayout(context).apply { setBackgroundColor(Color.rgb(0x3A, 0x40, 0x4A)); setPadding(pad, pad, pad, pad) }
        val widget = views.apply(context, frame)
        frame.addView(widget, FrameLayout.LayoutParams(w, h))
        // Drawn in a window with the hardware renderer, so rounded corners clip as on a phone.
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setContentView(frame, ViewGroup.LayoutParams(w + 2 * pad, h + 2 * pad))
        shadowOf(Looper.getMainLooper()).idle()
        frame.captureRoboImage("build/outputs/roborazzi/$name.png")
        activity.finish()
    }

    /** A simple watch face: a dial, indices and hands. */
    private fun sampleDial(): Bitmap {
        val s = 288
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawColor(Color.WHITE)
        p.color = Color.rgb(0xB8, 0xBC, 0xC2); c.drawCircle(s / 2f, s / 2f, s * 0.42f, p)
        p.color = Color.rgb(0x1B, 0x23, 0x33); c.drawCircle(s / 2f, s / 2f, s * 0.36f, p)
        p.color = Color.rgb(0xE8, 0xD9, 0xB0); p.strokeWidth = 6f
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0)
            val r1 = s * 0.28f; val r2 = s * 0.33f
            c.drawLine(s / 2f + (r1 * sin(a)).toFloat(), s / 2f - (r1 * cos(a)).toFloat(), s / 2f + (r2 * sin(a)).toFloat(), s / 2f - (r2 * cos(a)).toFloat(), p)
        }
        p.strokeWidth = 8f
        c.drawLine(s / 2f, s / 2f, s / 2f + s * 0.12f, s / 2f - s * 0.12f, p)
        p.strokeWidth = 5f
        c.drawLine(s / 2f, s / 2f, s / 2f - s * 0.05f, s / 2f - s * 0.26f, p)
        return bmp
    }
}
