package com.zamannot.app.domain

data class NotionUserInfo(
    val id: String,
    val name: String,
    val email: String
)

data class NotionCandidateTask(
    val pageId: String,
    val databaseId: String,
    val databaseTitle: String,
    val title: String,
    val statusText: String,
    val assigneeIds: List<String>,
    val assigneeNames: List<String>,
    val assigneeEmails: List<String>,
    val mentionUserIds: List<String>,
    val tags: List<String>,
    val descriptionSnippet: String,
    val dueDateIso: String?,
    val dueTimeMillis: Long?,
    val notionUrl: String,
    val createdTimeMillis: Long,
    val lastEditedTimeMillis: Long
)

data class NotionMatchResult(
    val matchType: String,
    val matchReason: String
)

object NotionRelevanceMatcher {
    fun match(
        task: NotionCandidateTask,
        userId: String,
        userName: String,
        userEmail: String,
        interestKeywords: Set<String>,
        notifyAll: Boolean
    ): NotionMatchResult? {
        val trimmedUserId = userId.trim()
        val trimmedUserName = userName.trim()
        val trimmedEmail = userEmail.trim().lowercase(TurkishTextUtils.TR_LOCALE)

        // 1. Direct assignee match (by Notion user ID, email, or name)
        if (trimmedUserId.isNotEmpty() && task.assigneeIds.any { it == trimmedUserId }) {
            return NotionMatchResult("ASSIGNED", "Sana atandı")
        }
        if (trimmedEmail.isNotEmpty() && task.assigneeEmails.any { it.lowercase(TurkishTextUtils.TR_LOCALE) == trimmedEmail }) {
            return NotionMatchResult("ASSIGNED", "Sana atandı")
        }
        if (trimmedUserName.isNotEmpty()) {
            val foldedTargetName = TurkishTextUtils.asciiFoldTr(trimmedUserName)
            val assignedByName = task.assigneeNames.any { rawName ->
                val foldedName = TurkishTextUtils.asciiFoldTr(rawName.trim())
                foldedName.isNotEmpty() && (foldedName == foldedTargetName || foldedName.contains(foldedTargetName) || foldedTargetName.contains(foldedName))
            }
            if (assignedByName) {
                return NotionMatchResult("ASSIGNED", "Sana atandı")
            }
        }

        // 2. Direct mention match (by user mention ID or @name / full name in title/snippet)
        if (trimmedUserId.isNotEmpty() && task.mentionUserIds.any { it == trimmedUserId }) {
            return NotionMatchResult("MENTIONED", "Senden bahsedildi")
        }
        val combinedText = listOf(
            task.title,
            task.descriptionSnippet,
            task.tags.joinToString(" "),
            task.statusText,
            task.databaseTitle
        ).joinToString(" ")

        if (trimmedUserName.isNotEmpty() && trimmedUserName.length >= 3) {
            if (TurkishTextUtils.matchesKeywordSmart(task.title + " " + task.descriptionSnippet, trimmedUserName)) {
                return NotionMatchResult("MENTIONED", "Görevde adın geçiyor")
            }
        }

        // 3. Turkish suffix-tolerant interest keyword match (e.g. "bilgisayarcılar" <-> "bilgisayar ekibi")
        for (keyword in interestKeywords) {
            val kw = keyword.trim()
            if (kw.isEmpty()) continue
            if (TurkishTextUtils.matchesKeywordSmart(combinedText, kw)) {
                return NotionMatchResult("KEYWORD", "İlgi alanı: $kw")
            }
        }

        // 4. Optional notify-all fallback
        if (notifyAll) {
            return NotionMatchResult("ALL", "Yeni görev (${task.databaseTitle.ifBlank { "Notion" }})")
        }

        return null
    }
}
