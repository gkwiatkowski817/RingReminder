package dev.persistentrings

import org.junit.Assert.*
import org.junit.Test

class ClassifierTest {
    private fun f(category: String? = null, channel: String? = null, callType: Int = 0, fsi: Boolean = false, chrono: Boolean = false,
                  ongoing: Boolean = false, summary: Boolean = false, title: String? = null, text: String? = null) =
        NoticeFacts("p", category, channel, callType, fsi, chrono, ongoing, summary, title, text)

    @Test fun incomingCallsOnly() {
        assertEquals(EventKind.INCOMING_CALL, classify(f(category = "call", callType = 1, ongoing = true)))
        assertEquals(EventKind.INCOMING_CALL, classify(f(category = "call", fsi = true, ongoing = true)))   // no CallStyle, full-screen ringing
        assertNull(classify(f(category = "call", callType = 2, ongoing = true)))                          // ongoing / outgoing
        assertNull(classify(f(category = "call", fsi = false, chrono = true, ongoing = true)))            // outgoing with timer
    }

    @Test fun missedCalls() {
        assertEquals(EventKind.MISSED_CALL, classify(f(category = "missed_call")))
        assertEquals(EventKind.MISSED_CALL, classify(f(channel = "TelecomMissedCalls")))
        assertEquals(EventKind.MISSED_CALL, classify(f(category = "msg", title = "Anna", text = "Missed voice call")))
        assertEquals(EventKind.MISSED_CALL, classify(f(title = "2 missed calls")))
        assertEquals(EventKind.MISSED_CALL, classify(f(text = "Nieodebrane połączenie głosowe")))
        assertEquals(EventKind.MESSAGE, classify(f(text = "I missed you so much, call me when you can please")))
    }

    @Test fun messagesAndIgnored() {
        assertEquals(EventKind.MESSAGE, classify(f(category = "msg", text = "hi")))
        assertNull(classify(f(ongoing = true)))
        assertNull(classify(f(summary = true, category = "missed_call")))
    }

    @Test fun dialerPackagesBelongToPhone() {
        assertEquals(PHONE_PKG, appFor("com.android.incallui"))
        assertEquals("com.whatsapp", appFor("com.whatsapp"))
    }
}
