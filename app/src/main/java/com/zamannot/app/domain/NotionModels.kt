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
    val matchReason: String,
    val isPriority: Boolean = matchType != "ALL"
)

object NotionRelevanceMatcher {
    private val PRIORITY_MATCH_TYPES = setOf("ASSIGNED", "MENTIONED", "KEYWORD", "AI_SEMANTIC")

    fun isPriorityMatchType(matchType: String): Boolean {
        return matchType.trim().uppercase(TurkishTextUtils.TR_LOCALE) in PRIORITY_MATCH_TYPES
    }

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
            return NotionMatchResult(matchType = "ASSIGNED", matchReason = "Sana atandı", isPriority = true)
        }
        if (trimmedEmail.isNotEmpty() && task.assigneeEmails.any { it.lowercase(TurkishTextUtils.TR_LOCALE) == trimmedEmail }) {
            return NotionMatchResult(matchType = "ASSIGNED", matchReason = "Sana atandı", isPriority = true)
        }
        if (trimmedUserName.isNotEmpty()) {
            val foldedTargetName = TurkishTextUtils.asciiFoldTr(trimmedUserName)
            val assignedByName = task.assigneeNames.any { rawName ->
                val foldedName = TurkishTextUtils.asciiFoldTr(rawName.trim())
                foldedName.isNotEmpty() && (foldedName == foldedTargetName || foldedName.contains(foldedTargetName) || foldedTargetName.contains(foldedName))
            }
            if (assignedByName) {
                return NotionMatchResult(matchType = "ASSIGNED", matchReason = "Sana atandı", isPriority = true)
            }
        }

        // 2. Direct mention match (by user mention ID or @name / full name in title/snippet)
        if (trimmedUserId.isNotEmpty() && task.mentionUserIds.any { it == trimmedUserId }) {
            return NotionMatchResult(matchType = "MENTIONED", matchReason = "Senden bahsedildi", isPriority = true)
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
                return NotionMatchResult(matchType = "MENTIONED", matchReason = "Senden bahsedildi", isPriority = true)
            }
        }

        // 3. Turkish suffix-tolerant interest keyword match (e.g. "bilgisayarcılar" <-> "bilgisayar ekibi")
        for (keyword in interestKeywords) {
            val kw = keyword.trim()
            if (kw.isEmpty()) continue
            if (TurkishTextUtils.matchesKeywordSmart(combinedText, kw)) {
                return NotionMatchResult(matchType = "KEYWORD", matchReason = "İlgi alanı: $kw", isPriority = true)
            }
        }

        // 4. Optional general workspace notification fallback
        if (notifyAll) {
            return NotionMatchResult(
                matchType = "ALL",
                matchReason = "Genel Notion bildirimi",
                isPriority = false
            )
        }

        return null
    }
}
