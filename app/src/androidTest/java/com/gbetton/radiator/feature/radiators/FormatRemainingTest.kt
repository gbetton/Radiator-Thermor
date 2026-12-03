package com.gbetton.radiator.feature.radiators

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.gbetton.radiator.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Duration

/** The time left before a stop, as shown in "Chambre restera allumé encore 2 h 30.". */
@RunWith(AndroidJUnit4::class)
class FormatRemainingTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun remainingTimeReadsInHoursAndMinutesRoundedToTheMinute() {
        assertEquals("2 h 30", formatRemaining(resources, Duration.ofMinutes(150)))
        assertEquals("3 h", formatRemaining(resources, Duration.ofHours(3)))
        assertEquals("45 min", formatRemaining(resources, Duration.ofMinutes(45)))
        assertEquals("2 h 05", formatRemaining(resources, Duration.ofMinutes(125)))
        assertEquals("2 h 30", formatRemaining(resources, Duration.ofSeconds(150 * 60 - 20)))
    }

    @Test
    fun theNoticeNamesTheRoomAndTheRemainingTime() {
        assertEquals(
            "Chambre restera allumé encore 2 h 30.",
            resources.getString(R.string.radiators_end_time_notice, "Chambre", "2 h 30"),
        )
    }
}
