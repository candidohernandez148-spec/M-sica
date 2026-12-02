package com.musicaplayer.services.cache_manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalAudioCacheRulesTest {
    @Test fun automaticCachingIsDisabledByDefault() {
        val rules = LocalAudioCacheManager.Rules()
        assertEquals(0, rules.recentDays)
        assertTrue(rules.playlistIds.isEmpty())
    }

    @Test fun rulesRejectInvalidLimitsAndWindows() {
        assertTrue(runCatching { LocalAudioCacheManager.Rules(maxBytes = -1) }.isFailure)
        assertTrue(runCatching { LocalAudioCacheManager.Rules(recentDays = -1) }.isFailure)
        assertTrue(runCatching { LocalAudioCacheManager.Rules(recentDays = 3651) }.isFailure)
    }

    @Test fun playlistRuleCanBeConfiguredIndependently() {
        val rules = LocalAudioCacheManager.Rules(
            maxBytes = 256L * 1024L * 1024L,
            playlistIds = setOf("favorites")
        )
        assertEquals(setOf("favorites"), rules.playlistIds)
        assertEquals(0, rules.recentDays)
    }
}
