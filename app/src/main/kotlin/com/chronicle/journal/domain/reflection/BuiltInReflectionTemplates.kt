package com.chronicle.journal.domain.reflection

import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.ReflectionKind
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

data class ReflectionPeriod(
    val kind: ReflectionKind,
    val startDate: LocalDate,
    val endDate: LocalDate,
) {
    fun formatLabel(): String = when (kind) {
        ReflectionKind.DAILY -> startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
        ReflectionKind.WEEKLY -> "${startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)} – ${endDate.format(DateTimeFormatter.ISO_LOCAL_DATE)}"
        ReflectionKind.MONTHLY -> YearMonth.from(startDate).format(DateTimeFormatter.ofPattern("MMMM yyyy"))
        ReflectionKind.ANNUAL -> startDate.year.toString()
        ReflectionKind.PROFESSIONAL -> startDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
    }
}

/**
 * Pure local-calendar period calculator.
 * Never uses fixed 30-day months, fixed 365-day years, or UTC epoch-duration shortcuts.
 */
object ReflectionPeriodCalculator {
    fun periodFor(kind: ReflectionKind, anchorDate: LocalDate): ReflectionPeriod = when (kind) {
        ReflectionKind.DAILY, ReflectionKind.PROFESSIONAL ->
            ReflectionPeriod(kind, anchorDate, anchorDate)
        ReflectionKind.WEEKLY -> {
            val monday = anchorDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val sunday = monday.plusDays(6)
            ReflectionPeriod(kind, monday, sunday)
        }
        ReflectionKind.MONTHLY -> {
            val ym = YearMonth.from(anchorDate)
            ReflectionPeriod(kind, ym.atDay(1), ym.atEndOfMonth())
        }
        ReflectionKind.ANNUAL -> {
            val start = LocalDate.of(anchorDate.year, 1, 1)
            val end = LocalDate.of(anchorDate.year, 12, 31)
            ReflectionPeriod(kind, start, end)
        }
    }

    fun shiftPeriod(current: ReflectionPeriod, delta: Int): ReflectionPeriod {
        val anchor = when (current.kind) {
            ReflectionKind.DAILY, ReflectionKind.PROFESSIONAL -> current.startDate.plusDays(delta.toLong())
            ReflectionKind.WEEKLY -> current.startDate.plusWeeks(delta.toLong())
            ReflectionKind.MONTHLY -> current.startDate.plusMonths(delta.toLong())
            ReflectionKind.ANNUAL -> current.startDate.plusYears(delta.toLong())
        }
        return periodFor(current.kind, anchor)
    }
}

data class SystemReflectionTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val kind: ReflectionKind,
    val defaultEntryType: EntryType,
    val defaultSpaceId: String,
    val prompts: List<String>,
) {
    val isSystemTemplate: Boolean = true

    fun toStarterMarkdown(): String = buildString {
        prompts.forEachIndexed { index, prompt ->
            if (index > 0) append("\n\n")
            append("## ").append(prompt).append("\n")
        }
    }
}

object BuiltInReflectionTemplates {
    val DAILY = SystemReflectionTemplate(
        id = "sys_daily_reflection",
        title = "Daily Reflection",
        subtitle = "System Template · Daily review & gratitude",
        kind = ReflectionKind.DAILY,
        defaultEntryType = EntryType.DAILY_JOURNAL,
        defaultSpaceId = "personal",
        prompts = listOf(
            "What happened today?",
            "What went well?",
            "What could have gone better?",
            "What did I learn?",
            "What am I grateful for?",
            "What should I improve tomorrow?",
        ),
    )

    val WEEKLY = SystemReflectionTemplate(
        id = "sys_weekly_reflection",
        title = "Weekly Reflection",
        subtitle = "System Template · Monday–Sunday review",
        kind = ReflectionKind.WEEKLY,
        defaultEntryType = EntryType.DAILY_JOURNAL,
        defaultSpaceId = "personal",
        prompts = listOf(
            "What were the important events this week?",
            "What progress did I make?",
            "What challenges did I face?",
            "What lessons emerged?",
            "What decisions require reconsideration?",
            "What relationships or conversations mattered?",
            "What should I focus on next week?",
        ),
    )

    val MONTHLY = SystemReflectionTemplate(
        id = "sys_monthly_reflection",
        title = "Monthly Reflection",
        subtitle = "System Template · Calendar-month review",
        kind = ReflectionKind.MONTHLY,
        defaultEntryType = EntryType.DAILY_JOURNAL,
        defaultSpaceId = "personal",
        prompts = listOf(
            "What were the most important experiences this month?",
            "What did I accomplish?",
            "What did I struggle with?",
            "What habits improved or declined?",
            "What important lessons did I learn?",
            "Which decisions had significant consequences?",
            "What should I change next month?",
        ),
    )

    val ANNUAL = SystemReflectionTemplate(
        id = "sys_annual_reflection",
        title = "Annual Reflection",
        subtitle = "System Template · Calendar-year review",
        kind = ReflectionKind.ANNUAL,
        defaultEntryType = EntryType.MILESTONE,
        defaultSpaceId = "personal",
        prompts = listOf(
            "What defined this year?",
            "What were the major achievements?",
            "What were the major setbacks?",
            "Which experiences changed my perspective?",
            "What were the most important professional lessons?",
            "Which relationships shaped the year?",
            "Which decisions proved particularly important?",
            "What should I carry forward into the next year?",
            "What would I tell my future self?",
        ),
    )

    val PROFESSIONAL_TEMPLATES: List<SystemReflectionTemplate> = listOf(
        SystemReflectionTemplate(
            id = "sys_prof_training_lecture",
            title = "Training and Lecture Reflection",
            subtitle = "System Template · Professional learning (non-confidential)",
            kind = ReflectionKind.PROFESSIONAL,
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            defaultSpaceId = "professional",
            prompts = listOf(
                "What was the subject?",
                "What were the principal insights?",
                "Which concepts were particularly useful?",
                "What questions remain unanswered?",
                "How can these insights be applied practically?",
            ),
        ),
        SystemReflectionTemplate(
            id = "sys_prof_field_visit",
            title = "Field Visit Reflection",
            subtitle = "System Template · Professional learning (non-confidential)",
            kind = ReflectionKind.PROFESSIONAL,
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            defaultSpaceId = "professional",
            prompts = listOf(
                "What was the purpose of the visit?",
                "What did I observe?",
                "What worked well?",
                "What challenges were visible?",
                "What lessons can be transferred elsewhere?",
            ),
        ),
        SystemReflectionTemplate(
            id = "sys_prof_meeting_conversation",
            title = "Meeting and Conversation Reflection",
            subtitle = "System Template · Professional learning (non-confidential)",
            kind = ReflectionKind.PROFESSIONAL,
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            defaultSpaceId = "professional",
            prompts = listOf(
                "What was the context?",
                "What perspectives were expressed?",
                "What did I learn?",
                "What deserves further consideration?",
                "What follow-up action is appropriate?",
            ),
        ),
        SystemReflectionTemplate(
            id = "sys_prof_leadership",
            title = "Leadership Reflection",
            subtitle = "System Template · Professional learning (non-confidential)",
            kind = ReflectionKind.PROFESSIONAL,
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            defaultSpaceId = "professional",
            prompts = listOf(
                "What situation required leadership?",
                "How did I respond?",
                "What alternatives were available?",
                "What worked or failed?",
                "What should I improve?",
            ),
        ),
        SystemReflectionTemplate(
            id = "sys_prof_ethical",
            title = "Ethical Reflection",
            subtitle = "System Template · Professional learning (non-confidential)",
            kind = ReflectionKind.PROFESSIONAL,
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            defaultSpaceId = "professional",
            prompts = listOf(
                "What ethical issue arose?",
                "Which values were involved?",
                "What alternatives were available?",
                "How did I reason through the issue?",
                "What did I learn?",
            ),
        ),
        SystemReflectionTemplate(
            id = "sys_prof_project",
            title = "Project or Assignment Reflection",
            subtitle = "System Template · Professional learning (non-confidential)",
            kind = ReflectionKind.PROFESSIONAL,
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            defaultSpaceId = "professional",
            prompts = listOf(
                "What was the objective?",
                "What approach was followed?",
                "What worked?",
                "What challenges emerged?",
                "What would I do differently?",
            ),
        ),
        SystemReflectionTemplate(
            id = "sys_prof_mistake",
            title = "Mistake and Failure Reflection",
            subtitle = "System Template · Professional learning (non-confidential)",
            kind = ReflectionKind.PROFESSIONAL,
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            defaultSpaceId = "professional",
            prompts = listOf(
                "What happened?",
                "What assumptions contributed to the outcome?",
                "What was within my control?",
                "What did I learn?",
                "What preventive action can I take?",
            ),
        ),
        SystemReflectionTemplate(
            id = "sys_prof_governance",
            title = "Governance and Public Service Reflection",
            subtitle = "System Template · Professional learning (non-confidential)",
            kind = ReflectionKind.PROFESSIONAL,
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            defaultSpaceId = "professional",
            prompts = listOf(
                "What governance issue was observed?",
                "What institutional constraints were relevant?",
                "What stakeholder perspectives mattered?",
                "What approaches appeared effective?",
                "What transferable lessons emerged?",
            ),
        ),
    )

    val ALL: List<SystemReflectionTemplate> = listOf(DAILY, WEEKLY, MONTHLY, ANNUAL) + PROFESSIONAL_TEMPLATES

    fun findById(id: String?): SystemReflectionTemplate? = ALL.firstOrNull { it.id == id }

    fun defaultForKind(kind: ReflectionKind): SystemReflectionTemplate = when (kind) {
        ReflectionKind.DAILY -> DAILY
        ReflectionKind.WEEKLY -> WEEKLY
        ReflectionKind.MONTHLY -> MONTHLY
        ReflectionKind.ANNUAL -> ANNUAL
        ReflectionKind.PROFESSIONAL -> PROFESSIONAL_TEMPLATES.first()
    }
}
