package io.github.fedeonline.fridged.data.firestore

import io.github.fedeonline.fridged.data.firestore.IncrementalFetch.OVERLAP
import io.github.fedeonline.fridged.data.firestore.IncrementalFetch.coverageAfter
import io.github.fedeonline.fridged.data.firestore.IncrementalFetch.serverStart
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant

class IncrementalFetchTest {
    private val now = Instant.parse("2026-10-21T12:00:00Z")
    private val dayAgo = now.minus(Duration.ofDays(1))
    private val weekAgo = now.minus(Duration.ofDays(7))
    private val latest = now.minus(Duration.ofHours(2))

    @Test
    fun `first open reads the whole range from the server`() {
        assertEquals(dayAgo, serverStart(dayAgo, coveredSince = null, latestCached = null))
        assertEquals(dayAgo, coverageAfter(dayAgo, dayAgo, coveredSince = null))
    }

    @Test
    fun `reopening a covered range reads only after the latest cached sample`() {
        assertEquals(latest.minus(OVERLAP), serverStart(dayAgo, coveredSince = weekAgo, latestCached = latest))
        assertEquals(weekAgo, coverageAfter(dayAgo, latest.minus(OVERLAP), weekAgo))
    }

    @Test
    fun `a wider range than the cache covers is read whole, then covered`() {
        assertEquals(weekAgo, serverStart(weekAgo, coveredSince = dayAgo, latestCached = latest))
        assertEquals(weekAgo, coverageAfter(weekAgo, weekAgo, dayAgo))
    }

    @Test
    fun `an empty cache is read whole even if marked covered`() {
        assertEquals(dayAgo, serverStart(dayAgo, coveredSince = weekAgo, latestCached = null))
    }

    @Test
    fun `a shorter range read whole after a pause does not extend the old coverage`() {
        // Yesterday at 16:00: History 24 h read whole, then the app stayed closed all night.
        val yesterday = Instant.parse("2026-12-16T15:00:00Z")
        val yesterdaySince = yesterday.minus(Duration.ofDays(1))
        val dayCoverage = coverageAfter(yesterdaySince, yesterdaySince, coveredSince = null)

        // This morning at 11:00: Status reads the last 6 h, from 05:00. Nothing of it is
        // cached, so it is read whole; the coverage must start at 05:00, not yesterday.
        val morning = Instant.parse("2026-12-17T10:00:00Z")
        val sixHoursAgo = morning.minus(Duration.ofHours(6))
        assertEquals(sixHoursAgo, serverStart(sixHoursAgo, dayCoverage, latestCached = null))
        val afterStatus = coverageAfter(sixHoursAgo, sixHoursAgo, dayCoverage)
        assertEquals(sixHoursAgo, afterStatus)

        // Then History 24 h: the cache holds yesterday until 16:00 and today from 05:00, with
        // the night missing in between, so the whole range must come from the server.
        val dayAgo = morning.minus(Duration.ofDays(1))
        assertEquals(dayAgo, serverStart(dayAgo, afterStatus, latestCached = morning))
    }

    @Test
    fun `the overlap never starts before the range`() {
        val justAfter = dayAgo.plus(Duration.ofMinutes(5))
        assertEquals(dayAgo, serverStart(dayAgo, coveredSince = weekAgo, latestCached = justAfter))
    }
}
