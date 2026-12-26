package com.zamannot.app.domain

class HybridMeetingAnalyzer(
    private val isNetworkAvailable: () -> Boolean,
    private val aiAnalyzer: AiMeetingAnalyzer = GeminiMeetingAnalyzer(),
    private val offlineAnalyzer: OfflineTurkishMeetingAnalyzer = OfflineTurkishMeetingAnalyzer()
) {
    suspend fun analyze(
        aiEnabled: Boolean,
        geminiApiKey: String,
        geminiModel: String,
        groupDisplayName: String,
        messages: List<AnalyzerMessage>,
        activeMeeting: ActiveMeetingContext?,
        nowMillis: Long = System.currentTimeMillis(),
        customKeywords: Set<String> = emptySet()
    ): MeetingAnalysisResult? {
        // Offline-first: skip network checks and AI calls entirely when AI is disabled or key is blank
        val canUseAi = aiEnabled && geminiApiKey.isNotBlank() && isNetworkAvailable()
        if (canUseAi) {
            try {
                val aiResult = aiAnalyzer.analyze(
                    apiKey = geminiApiKey,
                    model = geminiModel,
                    groupDisplayName = groupDisplayName,
                    messages = messages,
                    activeMeeting = activeMeeting,
                    nowMillis = nowMillis,
                    customKeywords = customKeywords
                )
                // The AI schema needs a clock time, so day-only plans always come from the offline engine
                return aiResult ?: offlineAnalyzer.analyze(
                    groupDisplayName, messages, activeMeeting, nowMillis, customKeywords
                )?.takeIf { it.isAllDay }
            } catch (_: Exception) {
                // Seamless fallback to offline Turkish NLP engine
            }
        }
        return offlineAnalyzer.analyze(
            groupDisplayName = groupDisplayName,
            messages = messages,
            activeMeeting = activeMeeting,
            nowMillis = nowMillis,
            customKeywords = customKeywords
        )
    }
}
