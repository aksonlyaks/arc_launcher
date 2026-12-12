package com.arc.launcher

import android.content.Intent
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

@RunWith(AndroidJUnit4::class)
class ActivityResultRegressionTest {
    /**
     * Activity-result launchers (Set default, widget permission, contacts) use request codes above 16 bits.
     * Old FragmentActivity versions threw "Can only use lower 16 bits for requestCode" — the v0.10 crash.
     */
    @Test fun largeRequestCodesAreAccepted() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        activity.startActivityForResult(Intent("com.arc.test.NOTHING"), 0x7A3B_1C2D)
    }
}
