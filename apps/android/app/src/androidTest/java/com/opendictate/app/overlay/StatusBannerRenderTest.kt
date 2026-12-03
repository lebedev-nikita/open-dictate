package com.opendictate.app.overlay

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.opendictate.app.model.StatusBanner
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class StatusBannerRenderTest {
    @Test fun everyStageFitsOnACard() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val capture = InstrumentationRegistry.getArguments().getString("captureOverlay") == "true"
        instrumentation.runOnMainSync {
            for (language in listOf("en", "ru")) {
                val configuration = Configuration(instrumentation.targetContext.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) }
                val context = instrumentation.targetContext.createConfigurationContext(configuration)
                val density = context.resources.displayMetrics.density
                val width = (412 * density).toInt()
                val contents = listOf(false, true).flatMap { voiceEdit ->
                    listOf(false to false, true to false, true to true).map { (processing, textStage) ->
                        StatusBanner.field(voiceEdit, processing, textStage)
                    }
                }
                for (content in contents) {
                    val view = StatusBannerView(context, {}, {})
                    view.content = content
                    view.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    view.layout(0, 0, width, view.measuredHeight)
                    val label = "$language ${content.kind} ${content.stage}"
                    assertTrue("$label must stay compact: ${view.measuredHeight / density} dp", view.measuredHeight <= 90 * density)
                    val bitmap = Bitmap.createBitmap(width, view.measuredHeight, Bitmap.Config.ARGB_8888)
                    Canvas(bitmap).apply { drawColor(Color.rgb(16, 17, 20)) }.also(view::draw)
                    // The white card reaches close to the window's side, past its text and controls.
                    val edgeX = width - ((StatusBannerView.SHADOW_SIDE_DP + 5) * density).toInt()
                    val middle = bitmap.getPixel(edgeX, bitmap.height / 2 - (4 * density).toInt())
                    assertTrue("$label must draw a white card", Color.red(middle) > 200 && Color.green(middle) > 200)
                    if (capture) {
                        val name = "banner-$language-${content.kind.name.lowercase()}-${content.stage.name.lowercase()}.png"
                        java.io.File(context.cacheDir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }
                    bitmap.recycle()
                }
            }
        }
    }
}
