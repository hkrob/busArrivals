package app.busarrivals

import android.content.Intent
import app.busarrivals.ui.FeedbackDetails
import app.busarrivals.ui.feedbackIntent
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class FeedbackIntentTest {
    @Test fun draftIsAddressedToUsWithTheMessageAndDetails() {
        val d = FeedbackDetails("2.0.3", "Samsung SM-S948B", "16 (API 36)", "Zh (Chinese), stop names Tc")
        val msg = "1A & 2? 到站時間錯 = wrong\nsecond line"
        val i = feedbackIntent(msg, d)
        val body = "$msg\n\n---\nApp: Bus Arrivals 2.0.3\nPhone: Samsung SM-S948B\nAndroid: 16 (API 36)\nLanguage: Zh (Chinese), stop names Tc\n"
        assertEquals(Intent.ACTION_SENDTO, i.action)
        assertEquals("mailto", i.data!!.scheme)
        // What a mail app reads from the URI: the address before '?', then decoded query parameters.
        assertEquals("busarrivals@robcloud.org", i.data!!.schemeSpecificPart.substringBefore('?'))
        val q = android.net.Uri.parse("x://y?" + i.data!!.encodedQuery)
        assertEquals("Bus Arrivals 2.0.3 feedback", q.getQueryParameter("subject"))
        assertEquals(body, q.getQueryParameter("body"))
        assertArrayEquals(arrayOf("busarrivals@robcloud.org"), i.getStringArrayExtra(Intent.EXTRA_EMAIL))
        assertEquals("Bus Arrivals 2.0.3 feedback", i.getStringExtra(Intent.EXTRA_SUBJECT))
        assertEquals(body, i.getStringExtra(Intent.EXTRA_TEXT))
    }
}
