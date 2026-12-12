package com.arc.launcher

import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.arc.launcher.data.Appearance
import com.arc.launcher.data.IconShape
import com.arc.launcher.data.PackageIconProvider
import com.arc.launcher.ui.toShape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IconShapeTest {
    @Test fun shapeIsSavedAndDefaultsToSystem() {
        val a = Appearance(iconShape = IconShape.SQUIRCLE)
        assertEquals(a, Appearance.decode(a.encode()))
        assertEquals(IconShape.SYSTEM, Appearance.decode(emptyMap()).iconShape)
        assertEquals(IconShape.SYSTEM, Appearance.decode(mapOf("shape" to "BLOB")).iconShape)
    }

    @Test fun everyShapeButSystemClips() {
        assertNull(IconShape.SYSTEM.toShape())
        IconShape.entries.filter { it != IconShape.SYSTEM }.forEach { assertNotNull(it.toShape()) }
    }

    @Test fun adaptiveIconsFillTheWholeSquare() {
        val icon = AdaptiveIconDrawable(ColorDrawable(Color.RED), ColorDrawable(Color.TRANSPARENT))
        val bmp = PackageIconProvider.fullBleed(icon, 96)
        assertEquals(96, bmp.width)
        assertEquals(Color.RED, bmp.getPixel(0, 0))
        assertEquals(Color.RED, bmp.getPixel(95, 95))
    }

    @Test fun legacyIconsSitOnAWhiteTile() {
        val bmp = PackageIconProvider.fullBleed(ColorDrawable(Color.BLUE), 100)
        // The legacy icon is inset, so the corners are tile, not icon.
        org.junit.Assert.assertNotEquals(Color.BLUE, bmp.getPixel(2, 2))
        assertEquals(Color.BLUE, bmp.getPixel(50, 50))
    }
}
