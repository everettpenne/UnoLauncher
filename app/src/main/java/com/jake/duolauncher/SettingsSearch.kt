package com.jake.duolauncher

/** One thing Launcher settings can change, as search finds it: the words on the page, other words people might type, and the page it is on. */
internal data class SettingEntry(val title: String, val page: CustomizationPage, val keywords: String = "")

/**
 * Search for Launcher settings: every setting (and the choices worth finding by name), with the page it lives on. Pure, so the matching is
 * unit-tested. When a setting is added to a page, add it here too (the test checks the pages' own labels are all findable).
 */
internal object SettingsSearch {
    val entries: List<SettingEntry> = listOf(
        // Appearance
        SettingEntry("Wallpaper", CustomizationPage.APPEARANCE, "background photo image choose edit styles duotone black white blur crop"),
        SettingEntry("Edit Photo", CustomizationPage.APPEARANCE, "wallpaper adjust crop zoom brightness warmth style"),
        SettingEntry("Lock Screen Too", CustomizationPage.APPEARANCE, "wallpaper system lock screen home also set"),
        SettingEntry("Wallpaper Folders", CustomizationPage.APPEARANCE, "add folder directory pictures images gallery memory card downloads"),
        SettingEntry("Light & Dark", CustomizationPage.APPEARANCE, "dark mode night theme sunset sunrise appearance automatic"),
        SettingEntry("Look: Standard, Frosted Glass or Hyper Glass", CustomizationPage.APPEARANCE, "aesthetic theme style material liquid glass blur frosted hyper cards grain ios android dock panels"),
        SettingEntry("Reduce Transparency", CustomizationPage.APPEARANCE, "glass off blur performance battery opaque solid cards accessibility"),
        SettingEntry("Text Replacement", CustomizationPage.KEYBOARD, "keyboard shortcut phrase expand abbreviation omw snippet"),
        SettingEntry("Edge Highlight", CustomizationPage.APPEARANCE, "glass rim edge light outline shine border"),
        SettingEntry("Tilt Highlight", CustomizationPage.APPEARANCE, "glass shine light gyroscope motion sensor"),
        SettingEntry("Style: Calm, Balanced or Expressive", CustomizationPage.APPEARANCE, "personality pixel ios material expressive look shapes tonal"),
        SettingEntry("Font: Inter or System", CustomizationPage.APPEARANCE, "text typeface roboto system font inter"),
        SettingEntry("Accent: Uno Orange or From Wallpaper", CustomizationPage.APPEARANCE, "theme colour color material you dynamic orange"),
        SettingEntry("Wallpaper Depth", CustomizationPage.APPEARANCE, "parallax 3d"),
        SettingEntry("App Icons", CustomizationPage.APP_ICONS, "icon style original themed tinted dark"),
        SettingEntry("Icon Lighting", CustomizationPage.APP_ICONS, "icons lit flat glass shine"),
        SettingEntry("Wallpapers", CustomizationPage.WALLPAPERS, "wallpaper change background photo gallery featured graphical film glass collage glitch dunes folders collection"),
        SettingEntry("Icon Colour", CustomizationPage.APP_ICONS, "app icons accent color colour palette background card tint hue wallpaper custom picker themed tinted"),
        SettingEntry("Hyper Glass Look", CustomizationPage.APP_ICONS, "app icons hyper glass color colour app colors coloured logo clear transparent white black accent experimental"),
        SettingEntry("Icon Style: Hyper Glass (experimental)", CustomizationPage.APP_ICONS, "app icons hyper glass refraction distortion liquid experimental"),
        SettingEntry("Icon Shape: Default, Circle, Cookie, Clover, Flower, Sunny, Pentagon or Mixed", CustomizationPage.APP_ICONS, "app icons shape material expressive pixel circle round cookie clover mask"),
        SettingEntry("Icon Pack", CustomizationPage.APP_ICONS, "icons adw nova lawnchair"),
        // Home Screen
        SettingEntry("Home Layout: Side Dock or iPhone", CustomizationPage.HOME, "ios iphone dock bottom side grid foldable"),
        SettingEntry("Pinned Apps", CustomizationPage.HOME, "dock favourites favorites home apps"),
        SettingEntry("Show App Names", CustomizationPage.HOME, "labels icons"),
        SettingEntry("Learn from How You Use Home", CustomizationPage.HOME, "smarter home suggested apps widget smart rotate stack time of day habits learn forget"),
        SettingEntry("Icon Size", CustomizationPage.HOME, "bigger smaller grid app"),
        SettingEntry("Row Spacing", CustomizationPage.HOME, "grid spacing gap rows"),
        SettingEntry("Dock Width", CustomizationPage.HOME, "rail side"),
        SettingEntry("Align Dock with Rows", CustomizationPage.HOME, "rail grid"),
        SettingEntry("Dock Position", CustomizationPage.HOME, "rail height"),
        SettingEntry("Widgets", CustomizationPage.HOME, "add widget weather calendar photos"),
        // Island
        SettingEntry("Island", CustomizationPage.ISLAND, "dynamic island pill camera notch"),
        SettingEntry("Over Other Apps", CustomizationPage.ISLAND, "island everywhere overlay accessibility"),
        SettingEntry("Pill at Rest", CustomizationPage.ISLAND, "island wide camera only ring idle hide pill cutout"),
        SettingEntry("Height", CustomizationPage.ISLAND, "island size tall thin camera pill"),
        SettingEntry("Island Style", CustomizationPage.ISLAND_STYLE, "theme colours colors spring motion panel shape"),
        SettingEntry("Island Headline: Font and Greeting", CustomizationPage.ISLAND_STYLE, "font typeface greeting hello time day date script bagel chunky clock"),
        SettingEntry("Playful", CustomizationPage.ISLAND_STYLE, "island calm morph bursts rolling digits"),
        SettingEntry("Each App's Own Colour", CustomizationPage.ISLAND_STYLE, "island app colours colors highlight"),
        SettingEntry("Show Percentage", CustomizationPage.ISLAND_STYLE, "island progress percent bar"),
        SettingEntry("Live Updates", CustomizationPage.ISLAND_SHOWS, "island ride delivery timer status android 16"),
        SettingEntry("Favourite Teams", CustomizationPage.ISLAND_SHOWS, "sports score follow team favorite lead first game island live scores"),
        SettingEntry("Live Scores", CustomizationPage.ISLAND_SHOWS, "sports score scoreboard game match football basketball soccer island live activity"),
        SettingEntry("Downloads & Progress", CustomizationPage.ISLAND_SHOWS, "island upload install"),
        SettingEntry("Navigation", CustomizationPage.ISLAND_SHOWS, "island maps directions driving turn"),
        SettingEntry("Calls", CustomizationPage.ISLAND_SHOWS, "island phone call"),
        SettingEntry("Camera & Mic Indicators", CustomizationPage.ISLAND_SHOWS, "island privacy dots recording microphone"),
        SettingEntry("System Alerts", CustomizationPage.ISLAND_SHOWS, "island vpn usb headphones bluetooth earbuds connect"),
        SettingEntry("App Shortcuts", CustomizationPage.ISLAND_SHOWS, "island quick apps"),
        SettingEntry("Show Notifications", CustomizationPage.ISLAND_NOTIFICATIONS, "island card peek"),
        SettingEntry("Action Buttons", CustomizationPage.ISLAND_NOTIFICATIONS, "island reply notification"),
        SettingEntry("Pop-ups to Hand to the Island", CustomizationPage.ISLAND_NOTIFICATIONS, "heads up pop up popups pop on screen do not disturb dnd double notifications"),
        SettingEntry("What a Notification Card Shows", CustomizationPage.ISLAND_NOTIFICATIONS, "island app name title text privacy"),
        SettingEntry("Hide Words", CustomizationPage.ISLAND_NOTIFICATIONS, "island block filter peek notifications containing"),
        SettingEntry("Paused Media", CustomizationPage.ISLAND_SHOWS, "island resume minutes music podcasts"),
        SettingEntry("Island Widget", CustomizationPage.ISLAND_EXTRAS, "widget in the island"),
        SettingEntry("Island Apps", CustomizationPage.ISLAND_NOTIFICATIONS, "apps allowed linked timeout per app notifications turn off mute quiet"),
        SettingEntry("Island Status", CustomizationPage.ISLAND, "diagnose fault broken not working media artwork controls copy report"),
        SettingEntry("Island Preview", CustomizationPage.ISLAND, "demo try see watch example"),
        SettingEntry("Line Up with Status Bar", CustomizationPage.STATUS_GRID, "island icons clipped cut calibrate align gaps"),
        SettingEntry("Tidy the Status Bar", CustomizationPage.STATUS_GRID, "hide icons adb icon_blacklist alarm bluetooth nfc rotate"),
        // Notifications & Privacy
        SettingEntry("Notification Access", CustomizationPage.PRIVACY, "notifications listener permission"),
        SettingEntry("Badges", CustomizationPage.PRIVACY, "notification dot count number"),
        SettingEntry("Media Details", CustomizationPage.PRIVACY, "music song title artwork track"),
        SettingEntry("Focus", CustomizationPage.PRIVACY, "do not disturb dnd quiet hide apps"),
        SettingEntry("Vibrate Only", CustomizationPage.PRIVACY, "focus silent ringer"),
        SettingEntry("With Do Not Disturb", CustomizationPage.PRIVACY, "focus dnd schedule automatic"),
        SettingEntry("Hide Over Chosen Apps", CustomizationPage.ISLAND_NOTIFICATIONS, "hide island apps banking games"),
        SettingEntry("Widget Tiles", CustomizationPage.APPEARANCE, "widgets card glass frosted hyper ios look smooth swipe style"),
        SettingEntry("Keep a Camera & Mic Log", CustomizationPage.PRIVACY_DATA, "privacy camera microphone history log recent use"),
        SettingEntry("People Only", CustomizationPage.ISLAND_NOTIFICATIONS, "notifications messages people conversations drop down"),
        SettingEntry("Step Aside in Its App", CustomizationPage.ISLAND_NOTIFICATIONS, "hide music player activity own app"),
        SettingEntry("Hidden Apps", CustomizationPage.PRIVACY_DATA, "hide unhide"),
        SettingEntry("Permission Ledger", CustomizationPage.PRIVACY_DATA, "permissions privacy access log"),
        // Gestures
        SettingEntry("Status at Upper Right", CustomizationPage.GESTURES, "battery clock rail status"),
        SettingEntry("Haptics", CustomizationPage.GESTURES, "vibration feedback"),
        SettingEntry("Sounds", CustomizationPage.GESTURES, "clicks audio"),
        SettingEntry("Pull Down on Home", CustomizationPage.GESTURES, "swipe like ios notifications search control panel left"),
        SettingEntry("Android Mode", CustomizationPage.GESTURES, "swipe down shade quick settings right"),
        SettingEntry("Double-Tap to Lock", CustomizationPage.GESTURES, "screen off sleep"),
        SettingEntry("Control Panel Tiles", CustomizationPage.GESTURES, "wifi bluetooth torch order"),
        // Search
        SettingEntry("Search Button Opens Google", CustomizationPage.SEARCH, "web google"),
        SettingEntry("App & Web Suggestions", CustomizationPage.SEARCH, "spotlight suggestions stores browser"),
        SettingEntry("Contacts", CustomizationPage.SEARCH, "people phone all apps app library"),
        SettingEntry("Local assistant (Uno Lab)", CustomizationPage.ASSISTANT, "ask qwen ai model on device offline uno lab question answer"),
        SettingEntry("Keep an assistant log", CustomizationPage.ASSISTANT, "qwen log responses thumbs up down rate feedback tool use export save file improve training"),
        SettingEntry("Let Qwen do tasks", CustomizationPage.ASSISTANT, "assistant agent actions timer note open app reply do it for me"),
        SettingEntry("Remote model", CustomizationPage.ASSISTANT, "assistant own model server computer address api key llm openai endpoint self hosted"),
        SettingEntry("Send without asking", CustomizationPage.ASSISTANT, "remote model consent ask before sending off the phone privacy popup share information"),
        SettingEntry("Memories", CustomizationPage.ASSISTANT, "assistant remember forget memory facts about me saved on phone"),
        SettingEntry("Ask before every action", CustomizationPage.ASSISTANT, "assistant agent confirm tap first permission"),
        // My Feed (once called News Feed: "news" still finds it)
        SettingEntry("My Feed", CustomizationPage.FEED, "news feed rss headlines articles opml"),
        // Keyboard
        SettingEntry("Uno Keyboard", CustomizationPage.KEYBOARD, "typing ime turn on"),
        SettingEntry("Predictive", CustomizationPage.KEYBOARD, "keyboard suggestions words predictions"),
        SettingEntry("Autocorrect", CustomizationPage.KEYBOARD, "keyboard typo spelling"),
        SettingEntry("Slide to Type", CustomizationPage.KEYBOARD, "keyboard swipe gesture glide typing"),
        SettingEntry("Auto-Capitalization", CustomizationPage.KEYBOARD, "keyboard auto caps shift sentences"),
        SettingEntry("“.” Shortcut", CustomizationPage.KEYBOARD, "keyboard double space period full stop"),
        SettingEntry("Emoji Suggestions", CustomizationPage.KEYBOARD, "keyboard emoji predictions"),
        SettingEntry("Clipboard History", CustomizationPage.KEYBOARD, "keyboard clips pin copy paste"),
        SettingEntry("Learn From Your Typing", CustomizationPage.KEYBOARD, "keyboard learned personal dictionary predictions learning your words forget habits taps touch layout per app emoji autocorrect"),
        SettingEntry("Number Row", CustomizationPage.KEYBOARD, "keyboard digits"),
        SettingEntry("Keyboard Look: Liquid Glass or Classic", CustomizationPage.KEYBOARD, "keyboard style key old 0.97 flat theme"),
        SettingEntry("Height", CustomizationPage.KEYBOARD, "keyboard size taller shorter"),
        SettingEntry("Key Sounds", CustomizationPage.KEYBOARD, "keyboard click audio"),
        SettingEntry("Key Haptics: Off, Soft, Crisp or Firm", CustomizationPage.KEYBOARD, "keyboard vibration feel feedback"),
        SettingEntry("One-Handed", CustomizationPage.KEYBOARD, "keyboard one hand left right"),
        SettingEntry("Keyboard Layouts", CustomizationPage.KEYBOARD, "keyboard language qwertz azerty dvorak colemak workman russian greek"),
        // General
        SettingEntry("Backup", CustomizationPage.BACKUP, "save restore layout export import"),
        SettingEntry("Updates", CustomizationPage.BACKUP, "version new release"),
        SettingEntry("Automatic Updates", CustomizationPage.BACKUP, "updates auto"),
        SettingEntry("Help", CustomizationPage.BACKUP, "tour guide first run setup"),
    )

    /** The settings matching [query], best first: a title that starts with it, then one that contains it, then a keyword that does. Every
     * word typed must appear somewhere in the title or keywords. An empty query matches nothing. */
    fun search(query: String, all: List<SettingEntry> = entries): List<SettingEntry> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val words = q.split(Regex("\\s+"))
        return all.filter { e -> val hay = "${e.title} ${e.keywords} ${pageName(e.page)}".lowercase(); words.all { it in hay } }
            .sortedBy { e ->
                val t = e.title.lowercase()
                when { t.startsWith(q) -> 0; t.contains(q) -> 1; words.all { it in t } -> 2; else -> 3 }
            }
    }

    /** The page's name as Launcher settings shows it. */
    fun pageName(page: CustomizationPage): String = when (page) {
        CustomizationPage.OVERVIEW -> "Settings"
        CustomizationPage.APPEARANCE -> "Appearance"
        CustomizationPage.HOME -> "Home Screen"
        CustomizationPage.GESTURES -> "Gestures"
        CustomizationPage.SEARCH -> "Search"
        CustomizationPage.ISLAND -> "Island"
        CustomizationPage.KEYBOARD -> "Keyboard"
        CustomizationPage.PRIVACY -> "Notifications & Focus"
        CustomizationPage.FEED -> "My Feed"
        CustomizationPage.BACKUP -> "General"
        CustomizationPage.DEBUG -> "Island Debug"
        CustomizationPage.STATUS_GRID -> "Line Up with Status Bar"
        CustomizationPage.ISLAND_STYLE -> "Island Style"
        CustomizationPage.APP_ICONS -> "App Icons"
        CustomizationPage.WALLPAPERS -> "Wallpapers"
        CustomizationPage.ASSISTANT -> "Assistant"
        CustomizationPage.PRIVACY_DATA -> "Privacy"
        CustomizationPage.ISLAND_SHOWS -> "What It Shows"
        CustomizationPage.ISLAND_NOTIFICATIONS -> "Island Notifications"
        CustomizationPage.ISLAND_EXTRAS -> "Widget"
    }
}
