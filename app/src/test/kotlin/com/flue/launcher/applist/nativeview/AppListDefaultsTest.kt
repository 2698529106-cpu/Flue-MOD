package com.flue.launcher.applist.nativeview

import org.junit.Assert.assertTrue
import org.junit.Test

class AppListDefaultsTest {
    @Test
    fun `staggered entry animation defaults to on`() {
        assertTrue(DEFAULT_APP_LIST_STAGGER_ENABLED)
        assertTrue(NativeAppListConfig().entryMotionEnabled)
    }
}
