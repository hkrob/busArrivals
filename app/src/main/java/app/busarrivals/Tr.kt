package app.busarrivals

import java.util.Locale

/** The language of the app's own words. Stop names have their own setting ([app.busarrivals.data.Lang]). */
enum class UiLang(val label: String) { Auto("Auto 自動"), En("English"), Zh("中文") }

/**
 * Which language the app speaks right now. Set from the "App language" setting at start and whenever it changes;
 * Auto follows the phone. Plain state rather than Android resources, so the view model, notifications and the widget
 * can all say things in the right language without a Context, and each phrase sits next to its translation.
 */
object Tr {
    @Volatile var zh: Boolean = phoneIsChinese()
        private set

    fun apply(l: UiLang) { zh = when (l) { UiLang.Auto -> phoneIsChinese(); UiLang.En -> false; UiLang.Zh -> true } }

    private fun phoneIsChinese() = Locale.getDefault().language == "zh"
}

/** [en] or [zh], whichever the app is speaking. */
fun tr(en: String, zh: String): String = if (Tr.zh) zh else en
