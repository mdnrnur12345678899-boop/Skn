package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.IntegrityGuard
import com.example.data.NoticeItem
import com.example.data.NoticeManager
import com.example.data.Z
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SecurityAndNoticesTest {

    @Test
    fun obfuscatedLinksAndIntegrityGuardPass() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertTrue(Z.RC_BASE_URL.startsWith("https://"))
        assertTrue(Z.TELEGRAM_URL.contains("t.me/"))
        assertEquals("RCcreateFB", Z.APP_TITLE)
        assertEquals("RC IASIN HUB", Z.HUB_TITLE)
        assertTrue(Z.KEY_PREFIX.length == 8)
        assertTrue(IntegrityGuard.isIntact(context))
    }

    @Test
    fun noticeManagerPersistsAndDismissesStartupPopup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        NoticeManager.ensureLoaded(context)
        val n1 = NoticeItem(id = 101L, timeSec = 1767400000L, type = "text", text = "Notice 101")
        NoticeManager.mergeFetchedNotices(context, listOf(n1), 101L)

        val unseen = NoticeManager.getUnseenStartupNotice(context)
        assertNotNull(unseen)
        assertEquals(101L, unseen?.id)

        NoticeManager.dismissStartupPopup(context, 101L)
        assertNull(NoticeManager.getUnseenStartupNotice(context))

        val n2 = NoticeItem(id = 102L, timeSec = 1767400050L, type = "photo", text = "Notice 102")
        NoticeManager.mergeFetchedNotices(context, listOf(n2), 102L)
        val nextUnseen = NoticeManager.getUnseenStartupNotice(context)
        assertNotNull(nextUnseen)
        assertEquals(102L, nextUnseen?.id)
    }
}
