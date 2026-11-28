package app.busarrivals

import app.busarrivals.ui.FeedbackDetails
import app.busarrivals.ui.feedbackBody
import app.busarrivals.ui.feedbackSubject
import org.junit.Assert.assertEquals
import org.junit.Test

class FeedbackTest {
    @Test fun deviceNameAddsTheMakerOnlyWhenTheModelLacksIt() {
        assertEquals("Samsung SM-S948B", FeedbackDetails.device("samsung", "SM-S948B"))
        assertEquals("Google Pixel 6", FeedbackDetails.device("Google", "Google Pixel 6"))
        assertEquals("Pixel 6", FeedbackDetails.device("", "Pixel 6"))
        assertEquals("Unknown", FeedbackDetails.device(null, null))
    }

    @Test fun bodyIsTheMessageThenTheDetails() {
        val d = FeedbackDetails("2.0.3", "Samsung SM-S948B", "16 (API 36)", "Auto (Chinese), stop names Tc")
        assertEquals(
            "Route 1A is missing\n\n---\nApp: Bus Arrivals 2.0.3\nPhone: Samsung SM-S948B\nAndroid: 16 (API 36)\nLanguage: Auto (Chinese), stop names Tc\n",
            feedbackBody("  Route 1A is missing\n", d),
        )
        assertEquals("Bus Arrivals 2.0.3 feedback", feedbackSubject("2.0.3"))
    }
}
