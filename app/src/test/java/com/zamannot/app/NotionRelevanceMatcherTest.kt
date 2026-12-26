package com.zamannot.app

import com.zamannot.app.domain.NotionCandidateTask
import com.zamannot.app.domain.NotionMatchResult
import com.zamannot.app.domain.NotionRelevanceMatcher
import com.zamannot.app.domain.TurkishTextUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `matches directly assigned user by id as priority`() {
        val task = sampleTask(assigneeIds = listOf("user-42"))
        val match = NotionRelevanceMatcher.match(task, "user-42", "Kerem", "kerem@example.com", emptySet(), true)
        assertNotNull(match)
        assertEquals("ASSIGNED", match!!.matchType)
        assertEquals("Sana atandı", match.matchReason)
        assertTrue(match.isPriority)
    }

    @Test
    fun `matches directly assigned user by name or email as priority`() {
        val taskByEmail = sampleTask(assigneeEmails = listOf("KEREM@example.com"))
        val emailMatch = NotionRelevanceMatcher.match(taskByEmail, "", "Kerem", "kerem@example.com", emptySet(), false)
        assertNotNull(emailMatch)
        assertEquals("ASSIGNED", emailMatch!!.matchType)
        assertTrue(emailMatch.isPriority)

        val taskByName = sampleTask(assigneeNames = listOf("Kerem Berk"))
        val nameMatch = NotionRelevanceMatcher.match(taskByName, "", "kerem berk", "", emptySet(), false)
        assertNotNull(nameMatch)
        assertEquals("ASSIGNED", nameMatch!!.matchType)
        assertTrue(nameMatch.isPriority)
    }

    @Test
    fun `matches turkish suffix variant bilgisayarcilar and bilgisayar ekibi as priority`() {
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Bilgisayar ekibi sunum hazırlayacak", "bilgisayarcılar"))
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Bu görev bilgisayarcılar için", "bilgisayar"))
        assertTrue(TurkishTextUtils.matchesKeywordSmart("Bilgisayarcı arkadaşlar baksın", "bilgisayarcılar"))

        val task = sampleTask(title = "Sunucu kurulumu", description = "Bilgisayar ekibi ilgilensin")
        val match = NotionRelevanceMatcher.match(task, "u1", "Kerem", "", setOf("bilgisayarcılar"), true)
        assertNotNull(match)
        assertEquals("KEYWORD", match!!.matchType)
        assertEquals("İlgi alanı: bilgisayarcılar", match.matchReason)
        assertTrue(match.isPriority)
    }

    @Test
    fun `matches mention user id and name mention as priority`() {
        val task = sampleTask(title = "Rapor kontrolü", mentionUserIds = listOf("u99"))
        val match = NotionRelevanceMatcher.match(task, "u99", "Kerem", "", emptySet(), false)
        assertNotNull(match)
        assertEquals("MENTIONED", match!!.matchType)
        assertEquals("Senden bahsedildi", match.matchReason)
        assertTrue(match.isPriority)

        val nameMentionTask = sampleTask(title = "Kerem raporu gözden geçirsin")
        val nameMatch = NotionRelevanceMatcher.match(nameMentionTask, "u1", "Kerem", "", emptySet(), false)
        assertNotNull(nameMatch)
        assertEquals("MENTIONED", nameMatch!!.matchType)
        assertEquals("Senden bahsedildi", nameMatch.matchReason)
        assertTrue(nameMatch.isPriority)
    }

    @Test
    fun `unrelated task returns general non-priority match when notifyAll is true and null when false`() {
        val task = sampleTask(title = "Muhasebe faturaları", description = "Finans ekibi kontrol edecek", tags = listOf("Finans"))

        val ignored = NotionRelevanceMatcher.match(task, "u1", "Kerem", "k@ex.com", setOf("bilgisayarcılar", "yazılım"), false)
        assertNull(ignored)

        val general = NotionRelevanceMatcher.match(task, "u1", "Kerem", "k@ex.com", setOf("bilgisayarcılar", "yazılım"), true)
        assertNotNull(general)
        assertEquals("ALL", general!!.matchType)
        assertEquals("Genel Notion bildirimi", general.matchReason)
        assertFalse(general.isPriority)
        assertFalse(NotionRelevanceMatcher.isPriorityMatchType(general.matchType))
    }

    @Test
    fun `AI_SEMANTIC match defaults to priority`() {
        val aiMatch = NotionMatchResult("AI_SEMANTIC", "AI: yazılım ekibini ilgilendiriyor")
        assertTrue(aiMatch.isPriority)
        assertTrue(NotionRelevanceMatcher.isPriorityMatchType("AI_SEMANTIC"))
    }
}

