package com.zamannot.app

import com.zamannot.app.domain.NotionCandidateTask
import com.zamannot.app.domain.NotionRelevanceMatcher
import com.zamannot.app.domain.TurkishTextUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotionRelevanceMatcherTest {

    private fun sampleTask(
        title: String = "Yeni Görev",
        assigneeIds: List<String> = emptyList(),
        assigneeNames: List<String> = emptyList(),
        assigneeEmails: List<String> = emptyList(),
        mentionUserIds: List<String> = emptyList(),
        tags: List<String> = emptyList(),
        description: String = "",
        dbTitle: String = "Genel Görevler"
    ) = NotionCandidateTask(
        pageId = "page-1",
        databaseId = "db-1",
        databaseTitle = dbTitle,
        title = title,
        statusText = "Yapılacak",
        assigneeIds = assigneeIds,
        assigneeNames = assigneeNames,
        assigneeEmails = assigneeEmails,
        mentionUserIds = mentionUserIds,
        tags = tags,
        descriptionSnippet = description,
        dueDateIso = null,
        dueTimeMillis = null,
        notionUrl = "https://notion.so/page-1",
        createdTimeMillis = 1000L,
        lastEditedTimeMillis = 2000L
    )

    @Test
    fun `matches directly assigned user by id`() {
        val task = sampleTask(assigneeIds = listOf("user-42"))
        val match = NotionRelevanceMatcher.match(task, "user-42", "Kerem", "kerem@example.com", emptySet(), false)
        assertNotNull(match)
        assertEquals("ASSIGNED", match!!.matchType)
    }

    @Test
    fun `matches directly assigned user by name or email`() {
        val taskByEmail = sampleTask(assigneeEmails = listOf("KEREM@example.com"))
        assertEquals(
            "ASSIGNED",
            NotionRelevanceMatcher.match(taskByEmail, "", "Kerem", "kerem@example.com", emptySet(), false)?.matchType
        )
        val taskByName = sampleTask(assigneeNames = listOf("Kerem Berk"))
        assertEquals(
            "ASSIGNED",
            NotionRelevanceMatcher.match(taskByName, "", "kerem berk", "", emptySet(), false)?.matchType
        )
    }

    @Test
    fun `matches turkish suffix variant bilgisayarcilar and bilgisayar ekibi`() {
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Bilgisayar ekibi sunum hazırlayacak", "bilgisayarcılar"))
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Bu görev bilgisayarcılar için", "bilgisayar"))
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Bilgisayarcı arkadaşlar baksın", "bilgisayarcılar"))

        val task = sampleTask(title = "Sunucu kurulumu", description = "Bilgisayar ekibi ilgilensin")
        val match = NotionRelevanceMatcher.match(task, "u1", "Kerem", "", setOf("bilgisayarcılar"), false)
        assertNotNull(match)
        assertEquals("KEYWORD", match!!.matchType)
    }

    @Test
    fun `matches mention user id`() {
        val task = sampleTask(title = "Rapor kontrolü", mentionUserIds = listOf("u99"))
        val match = NotionRelevanceMatcher.match(task, "u99", "Kerem", "", emptySet(), false)
        assertNotNull(match)
        assertEquals("MENTIONED", match!!.matchType)
    }

    @Test
    fun `unrelated task is ignored when notifyAll is false`() {
        val task = sampleTask(title = "Muhasebe faturaları", description = "Finans ekibi kontrol edecek", tags = listOf("Finans"))
        val match = NotionRelevanceMatcher.match(task, "u1", "Kerem", "k@ex.com", setOf("bilgisayarcılar", "yazılım"), false)
        assertNull(match)
    }
}
