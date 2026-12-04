package com.charlotte.luke.nativeapp

import com.charlotte.luke.nativeapp.data.siteJson
import com.charlotte.luke.nativeapp.logic.isUpdateAvailable
import com.charlotte.luke.nativeapp.logic.parseBranchHead
import com.charlotte.luke.nativeapp.logic.shortSha
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {

    @Test
    fun sameShaIsNotAnUpdate() {
        assertFalse(isUpdateAvailable("979ecd5", "979ecd58852e11e8b045e1ee0e110d511b692fb8"))
    }

    @Test
    fun differentShaIsAnUpdate() {
        assertTrue(isUpdateAvailable("979ecd5", "abc1234def567890"))
    }

    @Test
    fun comparisonIgnoresCase() {
        assertFalse(isUpdateAvailable("979ECD5", "979ecd58852e11e8b045e1ee0e110d511b692fb8"))
    }

    @Test
    fun unknownOrBlankBuildNeverCountsAsAnUpdate() {
        assertFalse(isUpdateAvailable("unknown", "abc1234"))
        assertFalse(isUpdateAvailable("", "abc1234"))
        assertFalse(isUpdateAvailable("979ecd5", ""))
    }

    @Test
    fun shortShaTakesSeven() {
        assertEquals("979ecd5", shortSha("979ecd58852e11e8b045e1ee0e110d511b692fb8"))
        assertEquals("abc", shortSha("abc"))
    }

    @Test
    fun parseBranchHeadReadsShaAndDate() {
        val json = siteJson.parseToJsonElement(
            """{"name":"feature/android-native","commit":{"sha":"979ecd58852e11e8b045e1ee0e110d511b692fb8","commit":{"committer":{"date":"2026-12-04T07:26:35Z"}}}}""",
        ) as JsonObject
        assertEquals(
            "979ecd58852e11e8b045e1ee0e110d511b692fb8" to "2026-12-04T07:26:35Z",
            parseBranchHead(json),
        )
    }

    @Test
    fun parseBranchHeadToleratesMissingDate() {
        val json = siteJson.parseToJsonElement(
            """{"commit":{"sha":"abc1234","commit":{}}}""",
        ) as JsonObject
        assertEquals("abc1234" to "", parseBranchHead(json))
    }

    @Test
    fun parseBranchHeadRejectsNonBranchShapes() {
        assertNull(parseBranchHead(siteJson.parseToJsonElement("""{"message":"Not Found"}""") as JsonObject))
        assertNull(parseBranchHead(siteJson.parseToJsonElement("""{"commit":{}}""") as JsonObject))
        assertNull(parseBranchHead(siteJson.parseToJsonElement("""{"commit":{"sha":""}}""") as JsonObject))
    }
}
