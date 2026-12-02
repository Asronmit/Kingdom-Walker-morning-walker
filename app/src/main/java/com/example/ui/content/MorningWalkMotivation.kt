package com.example.ui.content

import java.util.Calendar

data class MorningQuote(
    val quote: String,
    val subtitle: String,
    val tag: String,
    val author: String = "Step Kingdom Herald"
)

data class MorningWalkGoalPreset(
    val id: String,
    val label: String,
    val targetSteps: Long,
    val targetDistanceMeters: Double,
    val targetDurationMinutes: Long,
    val badge: String
)

data class MorningBenefit(
    val title: String,
    val detail: String,
    val metric: String
)

data class MorningRitualItem(
    val id: String,
    val title: String,
    val subtitle: String
)

object MorningWalkMotivation {

    const val MORNING_STEP_GOAL = 3000L

    val goalPresets: List<MorningWalkGoalPreset> = listOf(
        MorningWalkGoalPreset(
            id = "quick_dawn",
            label = "Quick Dawn",
            targetSteps = 1500L,
            targetDistanceMeters = 1100.0,
            targetDurationMinutes = 12L,
            badge = "12 min"
        ),
        MorningWalkGoalPreset(
            id = "sunrise_kickstart",
            label = "Sunrise Kickstart",
            targetSteps = 3000L,
            targetDistanceMeters = 2200.0,
            targetDurationMinutes = 25L,
            badge = "25 min"
        ),
        MorningWalkGoalPreset(
            id = "royal_march",
            label = "Royal Dawn March",
            targetSteps = 5000L,
            targetDistanceMeters = 3800.0,
            targetDurationMinutes = 40L,
            badge = "40 min"
        )
    )

    val quotes: List<MorningQuote> = listOf(
        MorningQuote(
            quote = "Win the morning, and the whole day belongs to your kingdom.",
            subtitle = "Just 15 minutes of sunrise walking clears brain fog and boosts focus for hours.",
            tag = "DAWN MINDSET",
            author = "Royal Dawn Proverb"
        ),
        MorningQuote(
            quote = "The hardest step is out the front door — every stride after that builds your crown.",
            subtitle = "Morning sunlight resets your body clock for deeper sleep and higher energy.",
            tag = "FIRST STRIDE",
            author = "Early Risers Guild"
        ),
        MorningQuote(
            quote = "While the world sleeps, champions claim new ground one calm breath at a time.",
            subtitle = "A brisk morning loop fires up your metabolism before breakfast.",
            tag = "EARLY RISER",
            author = "Step Kingdom Chronicles"
        ),
        MorningQuote(
            quote = "Fresh air, steady footsteps, clear mind — your best ideas arrive on a morning walk.",
            subtitle = "Walking outdoors naturally lifts mood and lowers stress hormones.",
            tag = "MORNING CLARITY",
            author = "Dawn Watch"
        ),
        MorningQuote(
            quote = "You never regret a morning walk — only the ones you skipped.",
            subtitle = "Show up for 10 minutes today and let momentum carry your streak.",
            tag = "DAILY STREAK",
            author = "Sovereign Code"
        ),
        MorningQuote(
            quote = "Small sunrise habits forge unstoppable empires.",
            subtitle = "3,000 morning steps put you ahead of your fitness goal before the workday begins.",
            tag = "KINGDOM HABIT",
            author = "Citadel Fitness"
        ),
        MorningQuote(
            quote = "An early walk is a gift of calm strength you give your future self.",
            subtitle = "Morning movement releases endorphins that carry steady energy through the afternoon.",
            tag = "SUNRISE ENERGY",
            author = "Golden Trail"
        ),
        MorningQuote(
            quote = "Rise before excuses wake up — lace your shoes and own the sunrise.",
            subtitle = "Consistent early walks build discipline faster than any intense rare workout.",
            tag = "DISCIPLINE",
            author = "Order of the Dawn"
        )
    )

    val benefits: List<MorningBenefit> = listOf(
        MorningBenefit(
            title = "Sunrise Focus",
            detail = "Boosts dopamine & sharpens decision-making all morning",
            metric = "+40% Clarity"
        ),
        MorningBenefit(
            title = "Metabolism Spark",
            detail = "Ignites steady fat burn & natural energy without crash",
            metric = "20 min Walk"
        ),
        MorningBenefit(
            title = "Deep Sleep Reset",
            detail = "Early daylight anchors your circadian rhythm",
            metric = "6–9 AM Best"
        ),
        MorningBenefit(
            title = "Heart & Mood Shield",
            detail = "Lowers morning cortisol and strengthens cardiovascular health",
            metric = "3,000 Steps"
        )
    )

    val rituals: List<MorningRitualItem> = listOf(
        MorningRitualItem("hydrate", "Drink Water", "1 glass before stepping out"),
        MorningRitualItem("stretch", "2-Min Stretch", "Wake up ankles & calves"),
        MorningRitualItem("sunlight", "Catch Daylight", "Step outside for fresh air"),
        MorningRitualItem("loop", "Claim Dawn Loop", "Close 1 morning walk loop")
    )

    fun greetingForCurrentHour(firstName: String): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 4..6 -> "Early Dawn, $firstName"
            in 7..11 -> "Good Morning, $firstName"
            in 12..16 -> "Keep Striding, $firstName"
            in 17..20 -> "Evening March, $firstName"
            else -> "Ready for Dawn, $firstName"
        }
    }

    fun heroHeadlineForCurrentHour(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 4..11 -> "Own the Morning,\nRule Your Kingdom!"
            in 12..16 -> "Every Step Today\nBuilds Tomorrow's Crown!"
            else -> "Prep Your Boots for\nTomorrow's Dawn Walk!"
        }
    }

    fun morningWindowBadge(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 4..9 -> "EARLY BIRD WINDOW • LIVE"
            in 10..11 -> "LATE MORNING BOOST"
            else -> "TOMORROW'S DAWN PREP"
        }
    }

    fun morningProgressMessage(todaySteps: Long, targetSteps: Long = MORNING_STEP_GOAL): String {
        val ratio = if (targetSteps <= 0L) 1f else todaySteps.toFloat() / targetSteps.toFloat()
        return when {
            todaySteps == 0L -> "Lace up! Even a 10-minute early walk unlocks fresh energy and momentum."
            ratio < 0.35f -> "Great start! Keep moving — your circulation and mood are waking up."
            ratio < 0.70f -> "Strong morning rhythm! Just a little farther to ignite peak focus."
            ratio < 1.0f -> "Almost there! Finish your remaining %,d steps to claim your morning goal.".format((targetSteps - todaySteps).coerceAtLeast(0L))
            else -> "Morning Champion! You crushed your %,d-step early walk goal!".format(targetSteps)
        }
    }

    fun defaultDailyQuoteIndex(): Int {
        val dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        return dayOfYear % quotes.size
    }
}
