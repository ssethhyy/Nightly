package com.nightly.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Draws the launcher icon and the splash icon the way Android loads them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class, qualifiers = "w360dp-h780dp-xxhdpi")
class IconTest {
    @Test fun `the launcher icon has every layer`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
        assertNotNull(icon.monochrome)
        val picture = Bitmap.createBitmap(1000, 500, Bitmap.Config.ARGB_8888)
        Canvas(picture).apply {
            drawColor(0xFF777777.toInt())
            drawBitmap(icon.toBitmap(500, 500), 0f, 0f, null)
            drawBitmap(context.getDrawable(R.drawable.splash_icon)!!.toBitmap(500, 500), 500f, 0f, null)
        }
        File("build/screenshots").mkdirs()
        File("build/screenshots/icon.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
