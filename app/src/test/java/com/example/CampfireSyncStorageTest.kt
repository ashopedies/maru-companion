package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.CampfireSync
import com.example.data.SharedPreferencesPersonalStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CampfireSyncStorageTest {
    @Test fun reopeningPreservesIndependentMarketBaselinesAndSummaries() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("sync-comparison-test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        val first = SharedPreferencesPersonalStore(prefs)
        val horde = CampfireSync(marketTime = 123, margins = mapOf("12:34" to -450L),
            lines = listOf("First snapshot saved"), checked = 125)
        val alliance = CampfireSync(marketTime = 300, margins = mapOf("12:34" to 100L),
            lines = listOf("Crafting beats selling"), checked = 302)
        first.saveCampfireSync("main|EU|Normal|HORDE", horde)
        first.saveCampfireSync("alt|EU|Normal|ALLIANCE", alliance)
        val restored = SharedPreferencesPersonalStore(prefs).state.value.syncs
        assertEquals(horde, restored["main|EU|Normal|HORDE"])
        assertEquals(alliance, restored["alt|EU|Normal|ALLIANCE"])
    }
}
