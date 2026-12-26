package com.zamannot.app.service

import com.zamannot.app.data.db.MeetingNoteEntity

/** What the user is told when a plan in a chat changes. */
interface PlanNotifier {
    fun showPlanConfirmed(plan: MeetingNoteEntity, isReschedule: Boolean)
    fun showPossiblePlan(plan: MeetingNoteEntity, candidates: List<String>)
    fun showPlanCancelled(plan: MeetingNoteEntity)
}
