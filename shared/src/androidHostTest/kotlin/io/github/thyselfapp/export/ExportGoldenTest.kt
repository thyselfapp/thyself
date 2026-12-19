package io.github.thyselfapp.export

import kotlinx.datetime.UtcOffset
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class ExportGoldenTest {
    private val text = exportText()

    @Test fun full() = checkGolden("full", renderSession(fullSession, text))

    @Test fun short() = checkGolden("short", renderSession(shortSession, text))

    @Test fun draft() = checkGolden("draft", renderSession(draftSession, text))

    @Test fun nothingWritten() = checkGolden("nothing_written", renderSession(emptySession, text))

    @Test fun commasInFragments() = checkGolden("commas", renderSession(commaSession, text))

    @Test fun unknownPromptId() = checkGolden("unknown_prompt", renderSession(unknownPromptSession, text))

    @Test
    fun promptTextThatDiffersFromToday() = checkGolden("changed_prompt_text", renderSession(changedPromptSession, text))

    @Test
    fun theDevicesZoneDoesNotMatter() {
        val session = session("nz", "2026-12-07T11:30:00Z", offset = UtcOffset(hours = 13))
        val saved = TimeZone.getDefault()
        try {
            val outputs = listOf("UTC", "America/Los_Angeles", "Pacific/Honolulu").map {
                TimeZone.setDefault(TimeZone.getTimeZone(it))
                renderSession(session, text)
            }
            checkGolden("zone_utc_plus_13", outputs[0])
            assertEquals(outputs[0], outputs[1])
            assertEquals(outputs[0], outputs[2])
        } finally {
            TimeZone.setDefault(saved)
        }
    }
}
