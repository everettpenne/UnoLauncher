package com.jake.duolauncher

import com.jake.duolauncher.island.*
import com.jake.duolauncher.appearance.*
import com.jake.duolauncher.folders.*

import android.app.Application
import android.content.ComponentName
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asImageBitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.Collator

data class AppEntry(
    val id: String,
    val label: String,
    val icon: Bitmap,
    val component: ComponentName = ComponentName.unflattenFromString(parseProfileAppId(id)?.component ?: id)
        ?: ComponentName("", ""),
    val user: UserHandle = Process.myUserHandle(),
    val userSerial: Long = 0,
    val profileLabel: String = "Personal",
    val isWork: Boolean = false,
    val available: Boolean = true,
    /** The app's own `android:description`, when it has one: a plain-language line under the Dune name, and search words. */
    val description: String? = null,
) {
    /** The icon as a Compose image, wrapped once. Wrapping it at every use made a new image object each recomposition, which defeats
     * skipping and makes Compose rebuild each icon's painter. Not part of the entry's equality. */
    val image: androidx.compose.ui.graphics.ImageBitmap by lazy(LazyThreadSafetyMode.PUBLICATION) {
        icon.asImageBitmap()
    }
    val packageName: String get() = component.packageName
}

data class LauncherState(
    val apps: List<AppEntry> = emptyList(),
    val profiles: List<AppProfile> = emptyList(),
    val folders: List<FolderEntry> = emptyList(),
    val homeSlots: List<String?> = emptyList(),
    val leadingSlots: List<String?> = List(HOME_CELLS) { null },
    val editRevision: Int = 0,
    val canUndoEdit: Boolean = false,
    val dock: List<String?> = List(4) { null },
    val widgetPlacements: List<WidgetPlacement> = DEFAULT_WIDGET_PLACEMENTS,
    val widgetRestores: List<WidgetRestore> = emptyList(),
    val minPages: Int = 1,
    /** Apps the user hid: out of All apps and search (an exact name still finds them) and off Home. */
    val hiddenApps: Set<String> = emptySet(),
    val googleSearch: Boolean = true,
    val compact: LayoutPreset = LayoutPreset(),
    val expanded: LayoutPreset = LayoutPreset(),
    val labels: Boolean = true,
    val verticalStatus: Boolean = true,
    val loading: Boolean = true,
    val error: String? = null,
) {
    val order: List<String> get() = homeSlots.filterNotNull()
    val widgets: List<Int> get() = layout.widgets
    val layout: HomeLayout get() = HomeLayout(homeSlots, dock, widgetPlacements, folders, widgetRestores, leadingSlots, minPages)
    val homePages get() = layout.pageCount
    /** The apps shown in All apps, pickers and search suggestions. */
    val visibleApps: List<AppEntry> get() = if (hiddenApps.isEmpty()) apps else apps.filter { it.id !in hiddenApps }
}

/**
 * The launcher's one model. Home owns it, and the assistant's own activity reads it, so it is created once per process rather than once per
 * activity: [LauncherModel]'s init scans every app and its icons, which is not work to do twice while a person waits for search to appear.
 */
internal object LauncherModels {
    @Volatile private var model: LauncherModel? = null

    fun of(app: Application): LauncherModel =
        model ?: synchronized(this) { model ?: LauncherModel(app).also { model = it } }
}

class LauncherModel(application: Application) : AndroidViewModel(application) {
    private data class RefreshedApps(val entries: List<AppEntry>, val profiles: List<AppProfile>,
        val authoritativeProfiles: Set<Long>, val removedProfiles: Set<Long>)
    private data class UndoImportSettings(val compact: LayoutPreset, val expanded: LayoutPreset, val labels: Boolean,
        val googleSearch: Boolean, val verticalStatus: Boolean, val hiddenApps: Set<String> = emptySet())
    private val prefs = application.getSharedPreferences("launcher", 0)
    private val launcherApps = application.getSystemService(LauncherApps::class.java)
    private val userManager = application.getSystemService(UserManager::class.java)
    private val appCatalogPrefs = application.getSharedPreferences("app_catalog", 0)
    private val legacyRaw = prefs.getString("state", null)
    private val sourceSchema = runCatching { JSONObject(legacyRaw ?: "{}").optInt("schema", 1) }.getOrDefault(1)
    private var needsMigration = sourceSchema < 2
    private var statePayloadInvalid = false
    private val mutable = MutableStateFlow(load())
    val state = mutable.asStateFlow()
    private var undoLayout: Pair<HomeLayout, HomeLayout>? = null
    private var undoImportSettings: UndoImportSettings? = null
    private var refreshing = false
    private var refreshPending = false
    private val invalidatedPackages = mutableSetOf<Pair<Long, String>>()
    private val removedPackages = mutableSetOf<Pair<Long, String>>()
    private val unavailablePackages = mutableSetOf<Pair<Long, String>>()
    // Accessed only in the serialized IO refresh. Returning Home reuses existing bitmaps.
    private val iconCache = mutableMapOf<String, AppEntry>()
    private var iconConfiguration = ""
    internal var completedRefreshes = 0
        private set
    private val callback = object : LauncherApps.Callback() {
        override fun onPackageAdded(packageName: String, user: UserHandle) = refresh(packageName, user)
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            removedPackages += userManager.getSerialNumberForUser(user) to packageName
            refresh(packageName, user)
        }
        override fun onPackageChanged(packageName: String, user: UserHandle) = refresh(packageName, user)
        override fun onPackagesAvailable(packages: Array<out String>, user: android.os.UserHandle, replacing: Boolean) {
            packages.forEach {
                val key = userManager.getSerialNumberForUser(user) to it
                invalidatedPackages += key; unavailablePackages -= key
            }; refresh()
        }
        override fun onPackagesUnavailable(packages: Array<out String>, user: android.os.UserHandle, replacing: Boolean) {
            // A package update temporarily hides activities; don't erase its pins or dock slot.
            packages.forEach {
                val key = userManager.getSerialNumberForUser(user) to it
                invalidatedPackages += key; unavailablePackages += key
            }; refresh()
        }
    }

    // App changes are delivered on the main thread, said outright: with no handler given Android delivers them on the thread that
    // registered, and fails if that thread has no looper, which is every device test that builds the model from the test's own thread.
    init { launcherApps.registerCallback(callback, android.os.Handler(android.os.Looper.getMainLooper())); refresh() }

    fun refresh(invalidatedPackage: String? = null, user: UserHandle = Process.myUserHandle()) {
        invalidatedPackage?.let { invalidatedPackages += userManager.getSerialNumberForUser(user) to it }
        if (refreshing) { refreshPending = true; return }
        refreshing = true
        val invalidated = invalidatedPackages.toSet()
        val removed = removedPackages.toSet()
        val temporarilyUnavailable = unavailablePackages.toSet()
        invalidatedPackages.clear()
        removedPackages.clear()
        val resources = getApplication<Application>().resources
        val themedDark = DuoAppearanceRuntime.dark
        val iconStyle = IconStyle.fromPreference(getApplication<Application>().getSharedPreferences("extras", 0).getString("iconStyle", null)).resolve(themedDark)
        val iconLighting = getApplication<Application>().getSharedPreferences("extras", 0).getBoolean("iconLighting", true)
        val iconShape = AppIconShape.fromPreference(getApplication<Application>().getSharedPreferences("extras", 0).getString("iconShape", null))
        val iconPackName = getApplication<Application>().getSharedPreferences("extras", 0).getString("iconPack", "").orEmpty()
        val iconPackVersion = if (iconPackName.isEmpty()) 0L else IconPacks.version(getApplication(), iconPackName)
        // A colour chosen for the icons (Icon Colour) comes before the wallpaper's and the launcher's own.
        val iconAccent = runCatching { getApplication<Application>().getSharedPreferences("extras", 0).getInt("iconAccent", 0) }.getOrDefault(0)
        val themedAccent = if (iconAccent != com.jake.duolauncher.appearance.IconAccentRules.AUTOMATIC && com.jake.duolauncher.appearance.IconAccentRules.applies(iconStyle))
            com.jake.duolauncher.appearance.IconAccentRules.accent(iconAccent, themedDark)
        else if (iconStyle.usesWallpaper(getApplication<Application>().getSharedPreferences("appearance", 0).getBoolean("wallpaperColor", false)))
            runCatching { WallpaperAccents.compute(getApplication(), themedDark) }.getOrNull() else null
        // The icon style and, only while themed, the light/dark palette are part of what an icon looks
        // like, so changing either rebuilds every cached icon.
        val configuration = resources.configuration.let {
            "${it.densityDpi}|${it.locales.toLanguageTags()}|${it.uiMode}|$iconStyle|$iconLighting|$iconShape|$iconPackName:$iconPackVersion|${if (iconStyle.recolours) themedDark else ""}|${themedAccent?.accent?.toArgb() ?: ""}|${themedAccent?.glass?.toArgb() ?: ""}"
        }
        viewModelScope.launch {
            try {
                val apps = withContext(Dispatchers.IO) {
                    if (configuration != iconConfiguration) { iconCache.clear(); iconConfiguration = configuration }
                    // The chosen icon pack, read once per refresh (a pack that was uninstalled simply gives no icons).
                    val iconPack = if (iconPackName.isEmpty()) null else IconPacks.load(getApplication(), iconPackName)
                    iconCache.keys.removeAll { key -> parseProfileAppId(key)?.let { identity ->
                        val serial = identity.userSerial ?: userManager.getSerialNumberForUser(Process.myUserHandle())
                        serial to (ComponentName.unflattenFromString(identity.component)?.packageName ?: "") in invalidated
                    } == true }
                    val collator = Collator.getInstance()
                    val application = getApplication<Application>()
                    val personal = Process.myUserHandle()
                    val personalSerial = userManager.getSerialNumberForUser(personal)
                    val associatedSerials = userManager.userProfiles.mapTo(mutableSetOf(), userManager::getSerialNumberForUser)
                    val handles = launcherApps.profiles
                        .filter { profile ->
                            val serial = userManager.getSerialNumberForUser(profile)
                            serial in associatedSerials && (serial == personalSerial || isSupportedWorkProfile(launcherApps, profile))
                        }
                        .distinctBy(userManager::getSerialNumberForUser)
                    val profiles = handles.map { profile ->
                        val serial = userManager.getSerialNumberForUser(profile)
                        val isPersonal = serial == personalSerial
                        val quiet = !isPersonal && runCatching { userManager.isQuietModeEnabled(profile) }.getOrDefault(false)
                        val unlocked = runCatching { userManager.isUserUnlocked(profile) }.getOrDefault(isPersonal)
                        AppProfile(serial, if (isPersonal) "Personal" else "Work", isPersonal, !isPersonal,
                            quiet, unlocked, !quiet && unlocked)
                    }
                    val cachedBeforeProfiles = loadCachedApps().filterNot { entry -> entry.userSerial to entry.packageName in removed }
                    val removedProfileSerials = removedAssociatedProfileSerials(
                        cachedBeforeProfiles.filter(AppEntry::isWork).mapTo(mutableSetOf(), AppEntry::userSerial), associatedSerials)
                    val cached = cachedBeforeProfiles.filterNot { it.isWork && it.userSerial in removedProfileSerials }
                    val authoritativeProfiles = mutableSetOf<Long>()
                    authoritativeProfiles += removedProfileSerials
                    val live = handles.flatMap { profile ->
                        val serial = userManager.getSerialNumberForUser(profile)
                        val descriptor = profiles.first { it.userSerial == serial }
                        val activityList = if (descriptor.available) runCatching { launcherApps.getActivityList(null, profile) }.getOrNull() else null
                        if (activityList == null) emptyList() else {
                            authoritativeProfiles += serial
                            // Gathered in order here (icon packs and the cache are not for several threads at once); new hyper glass icons
                            // are then drawn side by side, one per core, since each takes a moment and there are dozens.
                            val wanted = activityList.mapNotNull { info ->
                                if (info.componentName.packageName == application.packageName) return@mapNotNull null
                                val component = info.componentName
                                val id = profileAppId(component.flattenToString(), serial, personalSerial)
                                val label = info.label.toString()
                                iconCache[id]?.takeIf { it.label == label && it.available }?.let { return@mapNotNull { it } }
                                // A pack's icon is used as drawn (with the work badge added); the icon style applies to apps it does not cover.
                                val packIcon = iconPack?.drawableFor(component)?.let { packed ->
                                    runCatching { application.packageManager.getUserBadgedIcon(packed, profile) }.getOrDefault(packed) }
                                val icon = packIcon ?: runCatching { info.getBadgedIcon(0) }.getOrElse { application.packageManager.defaultActivityIcon }
                                val description = runCatching {
                                    info.applicationInfo.loadDescription(application.packageManager)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                                }.getOrNull()
                                val make: () -> AppEntry = {
                                    AppEntry(id, label, launcherIcon(icon, if (packIcon != null) IconStyle.ORIGINAL else iconStyle, themedDark, themedAccent, lit = iconLighting && packIcon == null,
                                        // An icon pack's icons are drawn in their own outlines and are left in them.
                                        shape = if (packIcon != null) null else iconShape.forApp(id)), component, profile, serial, descriptor.label,
                                        descriptor.isWork, available = true, description = description)
                                }
                                make
                            }
                            // Only hyper glass is drawn side by side; every other style is quick and keeps its one-at-a-time drawing.
                            (if (iconStyle.hyper && iconPack == null) kotlinx.coroutines.coroutineScope {
                                wanted.map { make -> async(kotlinx.coroutines.Dispatchers.Default) { make() } }.awaitAll()
                            } else wanted.map { it() }).onEach { iconCache[it.id] = it }
                        }
                    }
                    val liveIds = live.mapTo(mutableSetOf(), AppEntry::id)
                    val profileBySerial = profiles.associateBy(AppProfile::userSerial)
                    val unavailable = cached.filter { it.id !in liveIds }.mapNotNull { cachedEntry ->
                        val profile = profileBySerial[cachedEntry.userSerial]
                        val key = cachedEntry.userSerial to cachedEntry.packageName
                        // A successful profile query is authoritative except while Android explicitly
                        // reports a package unavailable (for example during an update).
                        if (cachedEntry.userSerial in authoritativeProfiles && key !in temporarilyUnavailable) null
                        else cachedEntry.copy(user = profile?.let { p -> handles.firstOrNull { userManager.getSerialNumberForUser(it) == p.userSerial } } ?: personal,
                            profileLabel = profile?.label ?: cachedEntry.profileLabel, available = false)
                    }
                    val entries = (live + unavailable).distinctBy(AppEntry::id)
                        .sortedWith { a, b -> collator.compare(a.label, b.label) }
                    saveCachedApps(entries)
                    iconCache.keys.retainAll(entries.map { it.id }.toSet())
                    RefreshedApps(entries, (profiles + unavailable.map { AppProfile(it.userSerial, it.profileLabel, false, true,
                        quiet = true, unlocked = false, available = false) }).distinctBy(AppProfile::userSerial),
                        authoritativeProfiles.toSet(), removedProfileSerials)
                }
                mutable.update { old ->
                    val entries = apps.entries
                    val profiles = apps.profiles
                    val dock = if (!prefs.getBoolean("initialized", false)) initialDock(entries) else old.dock
                    val installed = entries.map { it.id }
                    val legacyPins = if (needsMigration) migrateHomePins(old.order, installed, suggestedPins(entries, dock))
                        else old.homeSlots
                    val pins = if (sourceSchema < 6 && needsMigration) migrateSchema5Apps(legacyPins) else legacyPins
                    val availableIds = entries.mapTo(mutableSetOf(), AppEntry::id)
                    // An app that changed its launcher icon (its own choice of activity-alias) is the same app under a new id: it keeps its place.
                    val personalSerialNow = userManager.getSerialNumberForUser(Process.myUserHandle())
                    val moves = launcherAliasSuccessors(
                        old.homeSlots.filterNotNull() + old.leadingSlots.filterNotNull() + old.dock.filterNotNull() + old.folders.flatMap { it.appIds },
                        availableIds, entries.map { Triple(it.id, it.packageName, it.userSerial) }, personalSerialNow)
                    fun moved(id: String?) = id?.let { moves[it] ?: it }
                    val movedOld = if (moves.isEmpty()) old else old.copy(homeSlots = old.homeSlots.map(::moved), leadingSlots = old.leadingSlots.map(::moved),
                        dock = old.dock.map(::moved), folders = old.folders.map { it.copy(appIds = it.appIds.map { id -> moves[id] ?: id }) })
                    val authoritative = apps.authoritativeProfiles
                    val removedIds = removedAppIds(movedOld.homeSlots.filterNotNull() + movedOld.leadingSlots.filterNotNull() +
                        movedOld.dock.filterNotNull() + movedOld.folders.flatMap { it.appIds }, availableIds,
                        authoritative, temporarilyUnavailable, removed, userManager.getSerialNumberForUser(Process.myUserHandle()),
                        apps.removedProfiles)
                    val validPins = pins.map { moved(it)?.takeUnless(removedIds::contains) }
                    val validDock = dock.map { moved(it)?.takeUnless(removedIds::contains) }
                    val reconciled = reconcileFolders(HomeLayout(validPins, validDock, old.widgetPlacements, movedOld.folders,
                        old.widgetRestores, movedOld.leadingSlots, old.minPages), removedIds)
                    old.copy(apps = entries, profiles = profiles, homeSlots = reconciled.slots, leadingSlots = reconciled.leadingSlots,
                        dock = reconciled.dock, folders = reconciled.folders,
                        canUndoEdit = old.canUndoEdit && old.layout == reconciled, loading = false,
                        error = if (statePayloadInvalid) old.error else null)
                }
                if (needsMigration && legacyRaw != null && !prefs.contains("state_v1_backup"))
                    prefs.edit().putString("state_v1_backup", legacyRaw).apply()
                needsMigration = false
                persist()
                completedRefreshes++
            } catch (_: Exception) {
                mutable.update { it.copy(loading = false, error = "Apps could not be loaded. Tap to retry.") }
            } finally {
                refreshing = false
                if (refreshPending) { refreshPending = false; refresh() }
            }
        }
    }

    private fun loadCachedApps(): List<AppEntry> = runCatching {
        val application = getApplication<Application>()
        val personal = Process.myUserHandle()
        val array = JSONArray(appCatalogPrefs.getString("apps", "[]"))
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val id = item.getString("id")
            val identity = parseProfileAppId(id) ?: error("Invalid cached app identity")
            val component = ComponentName.unflattenFromString(identity.component) ?: error("Invalid cached component")
            val serial = item.getLong("serial").takeIf { it >= 0 } ?: error("Invalid cached profile")
            val user = userManager.getUserForSerialNumber(serial) ?: personal
            val isWork = item.optBoolean("work", identity.userSerial != null)
            val baseIcon = application.packageManager.defaultActivityIcon
            val icon = runCatching { application.packageManager.getUserBadgedIcon(baseIcon, user) }.getOrDefault(baseIcon)
            AppEntry(id, item.getString("label"), launcherIcon(icon), component, user, serial,
                item.optString("profile", if (isWork) "Work" else "Personal"), isWork, available = false,
                description = item.optString("description").takeIf { it.isNotEmpty() })
        }
    }.getOrDefault(emptyList())

    private fun saveCachedApps(apps: List<AppEntry>) {
        val array = JSONArray().also { result -> apps.forEach { app -> result.put(JSONObject()
            .put("id", app.id).put("label", app.label).put("serial", app.userSerial)
            .put("profile", app.profileLabel).put("work", app.isWork)
            .put("description", app.description ?: "")) } }
        appCatalogPrefs.edit().putString("apps", array.toString()).apply()
    }

    private fun initialDock(apps: List<AppEntry>): List<String?> {
        val packages = listOf(
            listOf("com.samsung.android.dialer", "com.google.android.dialer"),
            listOf("com.android.chrome", "com.sec.android.app.sbrowser"),
            listOf("com.google.android.apps.messaging", "com.samsung.android.messaging"),
            listOf("com.spotify.music", "com.google.android.apps.youtube.music"),
        )
        return packages.map { choices -> choices.firstNotNullOfOrNull { pkg -> apps.firstOrNull { !it.isWork && it.packageName == pkg }?.id } }
    }

    private fun suggestedPins(apps: List<AppEntry>, dock: List<String?>): List<String> {
        val groups = listOf(
            listOf("com.samsung.android.calendar", "com.google.android.calendar"),
            listOf("com.sec.android.app.camera", "com.android.camera2", "com.google.android.GoogleCamera"),
            listOf("com.sec.android.gallery3d", "com.google.android.apps.photos"),
            listOf("com.sec.android.app.clockpackage", "com.google.android.deskclock"),
            listOf("com.google.android.gm", "com.samsung.android.email.provider"),
            listOf("com.google.android.apps.maps"),
            listOf("com.samsung.android.app.notes", "com.google.android.keep"),
            listOf("com.sec.android.app.myfiles", "com.google.android.documentsui"),
            listOf("com.android.settings"),
            listOf("com.sec.android.app.popupcalculator", "com.google.android.calculator"),
            listOf("com.android.vending"), listOf("com.google.android.youtube"),
            listOf("com.samsung.android.app.contacts", "com.google.android.contacts"),
            listOf("com.google.android.apps.docs"), listOf("com.google.android.apps.walletnfcrel"),
            listOf("com.sec.android.app.shealth"),
        )
        return groups.mapNotNull { choices -> choices.firstNotNullOfOrNull { pkg ->
            apps.firstOrNull { !it.isWork && it.packageName == pkg && it.id !in dock }?.id
        } }.distinct()
    }

    fun setPinned(id: String, pinned: Boolean) {
        if (statePayloadInvalid) return
        if (mutable.value.folders.any { id in it.appIds }) return
        mutable.update { old ->
            val enable = pinned && old.apps.any { it.id == id }
            old.copy(homeSlots = if (enable && id in old.leadingSlots) old.homeSlots else pinHomeApp(old.homeSlots, id,
                enable, old.widgetPlacements.flatMapTo(mutableSetOf()) { it.coveredIndices() }.filterTo(mutableSetOf()) { it >= 0 }),
                leadingSlots = if (enable) old.leadingSlots else old.leadingSlots.map { it?.takeUnless(id::equals) },
                canUndoEdit = false)
        }
        persist()
    }

    fun turnOnWork(userSerial: Long): Boolean = runCatching {
        val user = userManager.getUserForSerialNumber(userSerial) ?: return false
        if (userManager.getSerialNumberForUser(Process.myUserHandle()) == userSerial || user !in launcherApps.profiles) return false
        userManager.requestQuietModeEnabled(false, user).also { refresh() }
    }.getOrDefault(false)

    fun setDock(slot: Int, id: String?) {
        if (statePayloadInvalid) return
        if (slot !in mutable.value.dock.indices) return
        if (id != null && (isReservedFolderId(id) || mutable.value.folders.any { id in it.appIds })) return
        mutable.update { old -> old.copy(canUndoEdit = false,
            homeSlots = if (id == null) old.homeSlots else old.homeSlots.map { it?.takeUnless(id::equals) }.dropLastWhile { it == null },
            leadingSlots = if (id == null) old.leadingSlots else old.leadingSlots.map { it?.takeUnless(id::equals) },
            dock = old.dock.mapIndexed { index, value ->
                when { index == slot -> id; value == id && id != null -> null; else -> value }
            }) }
        persist()
    }

    fun move(id: String, offset: Int) {
        val old = mutable.value
        val from = old.layout.indexOfShortcut(id) ?: return
        val page = homeCellPage(from)
        val target = if (page == -1) homeCellIndex(-1,
            (homeCellLocal(from) + offset).coerceIn(0, HOME_CELLS - 1))
        else (from + offset).coerceIn(0, old.homeSlots.lastIndex)
        applyDrop(id, DropTarget.Home(target))
    }

    fun applyDrop(id: String, target: DropTarget): Boolean {
        val old = mutable.value
        val folder = old.layout.folder(id)
        if (old.apps.none { it.id == id } && folder == null) return false
        if (target is DropTarget.Folder) return folder == null && addAppToFolder(target.id, id)
        if (folder != null && target !is DropTarget.Home) return false
        return commitLayout(dropApp(old.layout, id, target))
    }

    fun createFolder(firstAppId: String, secondAppId: String, targetIndex: Int, title: String = "Folder"): String? {
        val installed = mutable.value.apps.mapTo(mutableSetOf(), AppEntry::id)
        if (firstAppId !in installed || secondAppId !in installed) return null
        val id = newFolderId()
        return id.takeIf { commitLayout(com.jake.duolauncher.folders.createFolder(mutable.value.layout, FolderEntry(id, title, emptyList()),
            firstAppId, secondAppId, targetIndex)) }
    }
    fun renameFolder(folderId: String, title: String) = commitLayout(com.jake.duolauncher.folders.renameFolder(mutable.value.layout, folderId, title))
    fun addAppToFolder(folderId: String, appId: String, index: Int? = null): Boolean {
        if (mutable.value.apps.none { it.id == appId }) return false
        return commitLayout(com.jake.duolauncher.folders.addAppToFolder(mutable.value.layout, folderId, appId, index))
    }
    fun removeAppFromFolder(folderId: String, appId: String, target: DropTarget) =
        commitLayout(com.jake.duolauncher.folders.removeAppFromFolder(mutable.value.layout, folderId, appId, target))
    fun moveFolderApp(folderId: String, appId: String, index: Int) =
        commitLayout(com.jake.duolauncher.folders.moveFolderApp(mutable.value.layout, folderId, appId, index))
    fun folder(id: String) = mutable.value.layout.folder(id)

    fun applyImportedLayout(preview: LayoutImportPreview): Boolean {
        if (statePayloadInvalid) return false
        val old = mutable.value
        if (old.layout == preview.layout && old.compact == preview.compact && old.expanded == preview.expanded &&
            old.labels == preview.labels && old.googleSearch == preview.googleSearch && old.verticalStatus == preview.verticalStatus &&
            (preview.hiddenApps == null || old.hiddenApps == preview.hiddenApps)) return false
        undoLayout = old.layout to preview.layout
        undoImportSettings = UndoImportSettings(old.compact, old.expanded, old.labels, old.googleSearch, old.verticalStatus, old.hiddenApps)
        mutable.value = old.copy(homeSlots = preview.layout.slots, leadingSlots = preview.layout.leadingSlots, dock = preview.layout.dock,
            widgetPlacements = preview.layout.widgetPlacements, folders = preview.layout.folders,
            widgetRestores = preview.layout.widgetRestores, minPages = preview.layout.minPages, compact = preview.compact, expanded = preview.expanded,
            labels = preview.labels, googleSearch = preview.googleSearch, verticalStatus = preview.verticalStatus,
            hiddenApps = preview.hiddenApps ?: old.hiddenApps,
            editRevision = old.editRevision + 1, canUndoEdit = true)
        persist()
        return true
    }

    fun moveWidget(from: Int, to: Int): Boolean {
        val target = mutable.value.layout.placement(to) ?: return false
        return moveWidgetTo(from, target.page * HOME_CELLS + target.row * GRID_COLUMNS + target.column)
    }
    /** Hides an app: gone from All apps and search, and taken off Home. An app inside a folder is left alone (take it out first). */
    fun hideApp(id: String): Boolean {
        if (statePayloadInvalid || mutable.value.folders.any { id in it.appIds }) return false
        mutable.update { old ->
            old.copy(hiddenApps = old.hiddenApps + id,
                homeSlots = pinHomeApp(old.homeSlots, id, false, emptySet()),
                leadingSlots = old.leadingSlots.map { it?.takeUnless(id::equals) },
                dock = old.dock.map { it?.takeUnless(id::equals) },
                canUndoEdit = false)
        }
        undoLayout = null; undoImportSettings = null
        persist()
        return true
    }
    fun unhideApp(id: String) {
        if (statePayloadInvalid) return
        mutable.update { it.copy(hiddenApps = it.hiddenApps - id) }
        persist()
    }
    fun moveHomePage(page: Int, delta: Int): Boolean = commitLayout(mutable.value.layout.withPageMoved(page, delta))
    fun addHomePage(): Boolean = commitLayout(mutable.value.layout.withAddedPage())
    fun removeHomePage(page: Int): Boolean = commitLayout(mutable.value.layout.withoutPage(page))
    fun moveWidgetTo(slot: Int, index: Int) = commitLayout(moveWidget(mutable.value.layout, slot, index))
    fun resizeWidget(slot: Int, spanX: Int, spanY: Int) = commitLayout(resizeWidget(mutable.value.layout, slot, spanX, spanY))
    fun reframeWidget(slot: Int, column: Int, row: Int, spanX: Int, spanY: Int) = commitLayout(reframeWidget(mutable.value.layout, slot, column, row, spanX, spanY))
    fun placeWidget(placement: WidgetPlacement): Boolean {
        val before = placement(placement.slot)?.id
        return commitLayout(placeWidget(mutable.value.layout, placement)).also { placed ->
            if (placed && WidgetStyleRules.replaced(before, placement.id)) forgetReplacedWidget(placement.slot)
        }
    }
    /**
     * Switches the widget in [slot] to [newId], another face of its family (Customize › Look › Face). Not a replacement: only the placement's
     * id changes, so its saved data, persona, tile, shape, look, place and size all stay (forgetReplacedWidget is not called). Refused for
     * an id outside its family (WidgetFamilies.retype). One Undo step, as any layout edit is.
     */
    fun retypeWidget(slot: Int, newId: Int): Boolean =
        com.jake.duolauncher.widgets.WidgetFamilies.retype(mutable.value.layout, slot, newId)?.let(::commitLayout) ?: false
    /**
     * A widget replaced by another (Customize › Replace) keeps its slot's tile and shape (a shape the new widget cannot take is simply not drawn,
     * WidgetShapeRules.eligible), but not the old widget's look or its saved data (a clock's typeface, a counter's count), which belong to it.
     * Done here, not on Home: an app's widget lands after its setup screen returns, which may be before Home is drawn again.
     */
    private fun forgetReplacedWidget(slot: Int) {
        val app = getApplication<Application>()
        com.jake.duolauncher.widgets.WidgetLooks.clear(app, slot)
        com.jake.duolauncher.widgets.WidgetData.init(app)
        com.jake.duolauncher.widgets.WidgetData.clear(slot)
    }
    /** Resizes the widget in [slot] from its corner to [spanX] by [spanY], pushing widgets in the way aside (HomeResizeRules.reframeNearest). */
    fun resizeFromCorner(slot: Int, spanX: Int, spanY: Int) =
        HomeResizeRules.reframeNearest(mutable.value.layout, slot, spanX, spanY, spanX, spanY)?.let { commitLayout(it.first) } ?: false
    /** Grows the folder [folderId] into a large folder of [spanX] by [spanY] cells from its own cell, keeping its name and its apps in order
     *  ([apps], when given, are the ones shown while it was being grown). The widget's slot, or null when there was no room. */
    fun enlargeFolder(folderId: String, spanX: Int, spanY: Int, apps: List<String>? = null): Int? {
        val folder = folder(folderId) ?: return null
        val slot = nextWidgetSlot()
        if (!commitLayout(HomeResizeRules.enlargeFolder(mutable.value.layout, folderId, slot, spanX, spanY))) return null
        // After the widget is placed, so the large folders' tidy-up (which drops contents with no widget) never sees the contents alone.
        // Its apps are the folder's own as the model has them now (installed ones, in order): never an empty or stale list from elsewhere.
        val installed = mutable.value.apps.mapTo(HashSet()) { it.id }
        com.jake.duolauncher.folders.LargeFolders.put(slot, HomeResizeRules.asLarge(folder.copy(appIds = (apps ?: folder.appIds).filter { it in installed }
            .ifEmpty { folder.appIds })))
        return slot
    }
    fun ungroupFolder(folderId: String) = commitLayout(HomeResizeRules.ungroupFolder(mutable.value.layout, folderId))
    fun removeFolder(folderId: String) = commitLayout(HomeResizeRules.removeFolder(mutable.value.layout, folderId))
    fun ungroupLargeFolder(slot: Int, apps: List<String>) = commitLayout(HomeResizeRules.ungroupLargeFolder(mutable.value.layout, slot, apps))
    /** Makes the large folder in [slot] a one-cell folder again, with [apps] (its installed apps, in order). The new folder's id, or null. */
    fun shrinkLargeFolder(slot: Int, apps: List<String>): String? {
        val large = com.jake.duolauncher.folders.LargeFolders.of(slot)
        val id = newFolderId()
        return id.takeIf { commitLayout(HomeResizeRules.shrinkLargeFolder(mutable.value.layout, slot,
            HomeResizeRules.asFolder(id, large.copy(appIds = apps)))) }
    }
    fun placement(slot: Int) = mutable.value.layout.placement(slot)
    /** A slot nobody uses: past every placed widget and every Uno widget stacked behind one (it still owns that slot's saved data). */
    fun nextWidgetSlot(): Int {
        val placed = mutable.value.widgetPlacements.map { it.slot }
        return (placed + WidgetStacks.unoMemberSlots(placed.toSet())).maxOrNull()?.plus(1) ?: 0
    }
    fun removePlacement(source: DropTarget) = commitLayout(removePlacement(mutable.value.layout, source))
    private fun commitLayout(next: HomeLayout): Boolean {
        if (statePayloadInvalid) return false
        val old = mutable.value
        if (old.layout == next) return false
        undoLayout = old.layout to next
        undoImportSettings = null
        mutable.value = old.copy(homeSlots = next.slots, leadingSlots = next.leadingSlots, dock = next.dock,
            widgetPlacements = next.widgetPlacements, folders = next.folders,
            widgetRestores = next.widgetRestores, minPages = next.minPages,
            editRevision = old.editRevision + 1, canUndoEdit = true)
        persist()
        return true
    }

    fun undoEdit(): Boolean {
        val (before, after) = undoLayout ?: return false
        val old = mutable.value
        if (!old.canUndoEdit || old.layout != after) return false
        val installed = (old.apps.map { it.id } + before.folders.map { it.id }).toSet()
        val settings = undoImportSettings
        mutable.value = old.copy(homeSlots = reconcileHomeSlots(before.slots, installed),
            leadingSlots = before.leadingSlots.map { it?.takeIf(installed::contains) },
            dock = before.dock.map { it?.takeIf(installed::contains) }, widgetPlacements = before.widgetPlacements, folders = before.folders,
            widgetRestores = before.widgetRestores, minPages = before.minPages, compact = settings?.compact ?: old.compact,
            expanded = settings?.expanded ?: old.expanded, labels = settings?.labels ?: old.labels,
            hiddenApps = settings?.hiddenApps ?: old.hiddenApps,
            googleSearch = settings?.googleSearch ?: old.googleSearch, verticalStatus = settings?.verticalStatus ?: old.verticalStatus,
            canUndoEdit = false,
            editRevision = old.editRevision + 1)
        undoLayout = null
        undoImportSettings = null
        persist()
        return true
    }
    fun setLabels(value: Boolean) { if (statePayloadInvalid) return; undoLayout = null; undoImportSettings = null; mutable.update { it.copy(labels = value, canUndoEdit = false) }; persist() }
    fun setVerticalStatus(value: Boolean) { if (statePayloadInvalid) return; undoLayout = null; undoImportSettings = null; mutable.update { it.copy(verticalStatus = value, canUndoEdit = false) }; persist() }
    fun setGoogleSearch(value: Boolean) { if (statePayloadInvalid) return; undoLayout = null; undoImportSettings = null; mutable.update { it.copy(googleSearch = value, canUndoEdit = false) }; persist() }
    fun setPreset(expanded: Boolean, value: LayoutPreset) {
        if (statePayloadInvalid) return
        undoLayout = null; undoImportSettings = null
        mutable.update { if (expanded) it.copy(expanded = value.sanitized(), canUndoEdit = false) else it.copy(compact = value.sanitized(), canUndoEdit = false) }
        persist()
    }
    val retainedWidgetIds get() = (mutable.value.widgetPlacements.map { it.id } +
        (if (mutable.value.canUndoEdit) undoLayout?.first?.widgetPlacements.orEmpty().map { it.id } else emptyList())).filter { it >= 0 }.toSet() +
        // Widgets merged into a stack are no longer placed on the grid but must stay bound.
        WidgetStacks.retainedIds(mutable.value.widgetPlacements.map { it.slot }.toSet())
    val canPruneWidgetIds get() = !statePayloadInvalid
    fun setWidget(slot: Int, id: Int) {
        if (statePayloadInvalid) return
        val old = mutable.value
        val existing = old.layout.placement(slot)
        if (WidgetStyleRules.replaced(existing?.id, id)) forgetReplacedWidget(slot)
        val next = when {
            id == EMPTY_WIDGET -> removePlacement(old.layout, DropTarget.Widget(slot))
            existing != null -> old.layout.copy(widgetPlacements = old.widgetPlacements.map { if (it.slot == slot) it.copy(id = id) else it },
                widgetRestores = old.widgetRestores.filterNot { it.slot == slot })
            else -> placeWidget(old.layout, migrateSchema5Widgets(List(slot) { EMPTY_WIDGET } + id).single())
        }
        mutable.update { it.copy(widgetPlacements = next.widgetPlacements, widgetRestores = next.widgetRestores,
            canUndoEdit = false, editRevision = it.editRevision + 1) }
        undoLayout = null
        undoImportSettings = null
        persist()
    }

    internal fun restoreLayout(layout: HomeLayout) {
        if (statePayloadInvalid) return
        val installed = (mutable.value.apps.map { it.id } + layout.folders.map { it.id }).toSet()
        mutable.update { it.copy(homeSlots = reconcileHomeSlots(layout.slots, installed),
            leadingSlots = layout.slotsForPage(-1).map { id -> id?.takeIf { it in installed || isFolderId(it) } },
            dock = layout.dock.map { id -> id?.takeIf { it in installed || isFolderId(it) } }, widgetPlacements = layout.widgetPlacements,
            folders = layout.folders, widgetRestores = layout.widgetRestores, minPages = layout.minPages,
            canUndoEdit = false, editRevision = it.editRevision + 1) }
        undoLayout = null
        undoImportSettings = null
        persist()
    }

    private fun persist() {
        if (needsMigration || statePayloadInvalid) return
        val s = mutable.value
        fun preset(p: LayoutPreset) = JSONObject().put("iconSize", p.iconSize).put("rowGap", p.rowGap)
            .put("dockWidth", p.dockWidth).put("dockPosition", p.dockPosition).put("dockAlignToGrid", p.dockAlignToGrid)
        val widgets = JSONArray().also { array -> s.widgetPlacements.forEach { w -> array.put(JSONObject()
            .put("slot", w.slot).put("id", w.id).put("page", w.page).put("column", w.column).put("row", w.row)
            .put("spanX", w.spanX).put("spanY", w.spanY)) } }
        val folders = JSONArray().also { array -> s.folders.forEach { folder -> array.put(JSONObject()
            .put("id", folder.id).put("title", folder.title).put("apps", JSONArray(folder.appIds))) } }
        val restores = JSONArray().also { array -> s.widgetRestores.forEach { restore -> array.put(JSONObject()
            .put("slot", restore.slot).put("provider", restore.providerComponent).put("userSerial", restore.userSerial)
            .put("title", restore.title).put("profileLabel", restore.profileLabel).put("work", restore.isWork)
            .put("sourceScope", restore.sourceScope)) } }
        val data = JSONObject().put("schema", 9).put("pinned", JSONArray(s.order)).put("homeSlots", JSONArray(s.homeSlots))
            .put("leadingSlots", JSONArray(s.leadingSlots)).put("dock", JSONArray(s.dock))
            .put("widgets", widgets).put("labels", s.labels)
            .put("folders", folders)
            .put("restores", restores)
            .put("minPages", s.minPages)
            .put("hidden", JSONArray(s.hiddenApps.sorted()))
            .put("googleSearch", s.googleSearch)
            .put("verticalStatus", s.verticalStatus)
            .put("compact", preset(s.compact)).put("expanded", preset(s.expanded))
        val editor = prefs.edit()
        if (legacyRaw != null && sourceSchema == 2 && !prefs.contains("state_v2_backup"))
            editor.putString("state_v2_backup", legacyRaw)
        if (legacyRaw != null && sourceSchema < 4 && !prefs.contains("state_v3_backup"))
            editor.putString("state_v3_backup", legacyRaw)
        if (legacyRaw != null && sourceSchema < 5 && !prefs.contains("state_v4_backup"))
            editor.putString("state_v4_backup", legacyRaw)
        if (legacyRaw != null && sourceSchema < 6 && !prefs.contains("state_v5_backup"))
            editor.putString("state_v5_backup", legacyRaw)
        if (legacyRaw != null && sourceSchema < 7 && !prefs.contains("state_v6_backup"))
            editor.putString("state_v6_backup", legacyRaw)
        if (legacyRaw != null && sourceSchema < 8 && !prefs.contains("state_v7_backup"))
            editor.putString("state_v7_backup", legacyRaw)
        // Schema 9 is the seven-row grid; the six-row payload is kept once, as each earlier schema's was.
        if (legacyRaw != null && sourceSchema < 9 && !prefs.contains("state_v8_backup"))
            editor.putString("state_v8_backup", legacyRaw)
        editor.putString("state", data.toString()).putBoolean("initialized", true).apply()
    }

    private fun load(): LauncherState = runCatching {
        val j = JSONObject(prefs.getString("state", "{}") ?: "{}")
        fun preset(key: String, default: LayoutPreset): LayoutPreset {
            val p = j.optJSONObject(key) ?: return default
            val loaded = LayoutPreset(p.optDouble("iconSize", default.iconSize.toDouble()).toFloat(),
                p.optDouble("rowGap", default.rowGap.toDouble()).toFloat(),
                p.optDouble("dockWidth", default.dockWidth.toDouble()).toFloat(),
                p.optDouble("dockPosition", default.dockPosition.toDouble()).toFloat(),
                p.optBoolean("dockAlignToGrid", true)).sanitized()
            return upgradePreset(loaded, j.optInt("schema", 1), key == "expanded")
        }
        val order = j.optJSONArray(if (j.optInt("schema", 1) >= 2) "pinned" else "order") ?: JSONArray()
        val cells = j.optJSONArray("homeSlots").takeIf { j.optInt("schema", 1) >= 4 } ?: order
        val schema = j.optInt("schema", 1)
        require(schema <= 9) { "Unsupported saved-state schema $schema" }
        val rawSlots = List(cells.length()) { cells.optString(it).takeIf { id -> id.isNotBlank() && id != "null" } }
        val legacySlots = normalizeHomeSlots(rawSlots)
        val rawLeadingSlots = if (schema >= 8) {
            val leading = j.optJSONArray("leadingSlots") ?: error("Schema 8 requires a leading slot array")
            // Schema 8 saved the wide-screen page as 24 cells (six rows); schema 9 saves 28 (seven).
            val cellsSaved = if (schema >= 9) HOME_CELLS else HOME_CELLS_BEFORE_SEVEN
            require(leading.length() == cellsSaved)
            List(cellsSaved) { leading.optString(it).takeIf { id -> id.isNotBlank() && id != "null" } }
                .let { if (schema >= 9) it else restrideLeadingFromSixRows(it) }
        } else List(HOME_CELLS) { null }
        val loadedDock = List(4) { j.optJSONArray("dock")?.optString(it)?.takeIf { it.isNotBlank() && it != "null" } }
        val widgetArray = j.optJSONArray("widgets")
        val placements = if (schema >= 6) {
            require(widgetArray != null) { "Schema $schema requires a widget placement array" }
            fun strictInt(objectValue: JSONObject, key: String): Int {
                val number = objectValue.get(key) as? Number ?: error("$key must be an integer")
                val value = number.toDouble()
                require(value.isFinite() && value % 1.0 == 0.0 && value >= Int.MIN_VALUE && value <= Int.MAX_VALUE) {
                    "$key must be a finite integer"
                }
                return value.toInt()
            }
            List(widgetArray.length()) { index ->
                val w = widgetArray.getJSONObject(index)
                WidgetPlacement(strictInt(w, "slot"), strictInt(w, "id"), strictInt(w, "page"), strictInt(w, "column"), strictInt(w, "row"),
                    strictInt(w, "spanX"), strictInt(w, "spanY")).let { if (schema >= 9) it else placementFromSixRows(it) }
            }.also { loaded ->
                require(loaded.map { it.slot }.distinct().size == loaded.size) { "Widget placement slots must be unique" }
                loaded.forEach { placement ->
                    val baseGeometry = placement.slot >= 0 && placement.id != EMPTY_WIDGET && placement.page >= -1 &&
                        placement.column >= 0 && placement.row >= 0 && placement.spanX in 1..GRID_COLUMNS &&
                        placement.spanY in 1..GRID_ROWS && placement.column + placement.spanX <= GRID_COLUMNS
                    val insideGrid = placement.row + placement.spanY <= GRID_ROWS
                    val migratedOverflow = placement.page > 0 && placement.slot / 3 == placement.page && placement.slot % 3 == 2 &&
                        placement.column == 0 && placement.row == GRID_ROWS && placement.spanX == GRID_COLUMNS && placement.spanY == 4
                    require(baseGeometry && (insideGrid || migratedOverflow)) { "Invalid widget placement" }
                }
            }
        } else {
            val ids = if (schema < 5) List(3) { index ->
                (widgetArray?.optInt(index, -1) ?: -1).let {
                    if (it < 0) listOf(CLOCK_WIDGET, DATE_WIDGET, INFO_WIDGET)[index] else it
                }
            } else List(widgetArray?.length() ?: 0) { widgetArray!!.optInt(it, EMPTY_WIDGET) }
            migrateSchema5Widgets(ids)
        }.filterNot { placement -> schema < 8 && placement == WidgetPlacement(2, INFO_WIDGET, -1, 0, 0, 4, 6) }
        val folders = if (schema >= 7) {
            val array = j.optJSONArray("folders") ?: error("Schema 7 requires a folder array")
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                val apps = item.getJSONArray("apps")
                FolderEntry(item.getString("id"), item.getString("title"), List(apps.length()) { apps.getString(it) })
            }.also { loaded ->
                require(loaded.map(FolderEntry::id).distinct().size == loaded.size)
                require(loaded.flatMap(FolderEntry::appIds).distinct().size == loaded.sumOf { it.appIds.size })
                loaded.forEach { folder ->
                    require(isFolderId(folder.id) && folder.title.isNotBlank() && folder.appIds.size >= 2)
                    require(folder.appIds.none { it.isBlank() || isReservedFolderId(it) })
                }
                val children = loaded.flatMapTo(mutableSetOf(), FolderEntry::appIds)
                val folderIds = loaded.mapTo(mutableSetOf(), FolderEntry::id)
                val rawFolderRefs = (rawSlots + rawLeadingSlots).filterNotNull().filter(::isReservedFolderId)
                require(rawFolderRefs.all(::isFolderId))
                require(rawFolderRefs.size == folderIds.size && rawFolderRefs.toSet() == folderIds)
                require((rawSlots + rawLeadingSlots).none { it in children } &&
                    loadedDock.none { it in children || (it != null && isReservedFolderId(it)) })
            }
        } else emptyList()
        if (schema >= 8) {
            val leadingIds = rawLeadingSlots.filterNotNull()
            require(leadingIds.distinct().size == leadingIds.size) {
                "An wide-screen shortcut appears more than once"
            }
            val leadingApps = leadingIds.filterNot(::isReservedFolderId)
            val otherApps = rawSlots.filterNotNull().filterNot(::isReservedFolderId) +
                loadedDock.filterNotNull() + folders.flatMap(FolderEntry::appIds)
            require(leadingApps.none { it in otherApps }) {
                "An wide-screen app shortcut appears on another surface"
            }
            val occupiedLeadingCells = rawLeadingSlots.indices
                .filterTo(mutableSetOf()) { rawLeadingSlots[it] != null }
                .mapTo(mutableSetOf()) { homeCellIndex(-1, it) }
            require(placements.filter { it.page == -1 }.none { placement ->
                placement.coveredIndices().any { it in occupiedLeadingCells }
            }) { "An wide-screen shortcut overlaps a widget" }
        }
        val restores = if (schema >= 7) {
            val array = j.optJSONArray("restores") ?: JSONArray()
            List(array.length()) { index ->
                val item = array.getJSONObject(index)
                WidgetRestore(item.getInt("slot"), item.getString("provider"), item.getLong("userSerial"),
                    item.getString("title"), item.getString("profileLabel"), item.optBoolean("work", false),
                    item.optString("sourceScope").takeIf { it.isNotBlank() && it != "null" })
            }.also { loaded ->
                require(loaded.map(WidgetRestore::slot).distinct().size == loaded.size)
                loaded.forEach { restore ->
                    require(restore.slot >= 0 && restore.userSerial >= 0 && restore.title.isNotBlank() &&
                        restore.profileLabel.isNotBlank() && ComponentName.unflattenFromString(restore.providerComponent) != null)
                }
                require(placements.filter { it.id == NEEDS_BINDING_WIDGET }.map { it.slot }.toSet() == loaded.map { it.slot }.toSet())
            }
        } else emptyList()
        LauncherState(homeSlots = when {
                schema in 2..5 -> migrateSchema5Apps(legacySlots)
                schema < 9 -> restrideFromSixRows(legacySlots)
                else -> legacySlots
            },
            leadingSlots = rawLeadingSlots,
            dock = loadedDock,
            widgetPlacements = placements, folders = folders, widgetRestores = restores,
            minPages = j.optInt("minPages", 1).coerceIn(1, MAX_HOME_PAGES),
            hiddenApps = j.optJSONArray("hidden")?.let { array -> (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }.toSet() }.orEmpty(),
            googleSearch = j.optBoolean("googleSearch", true),
            labels = j.optBoolean("labels", true), compact = preset("compact", LayoutPreset()),
            expanded = preset("expanded", LayoutPreset()), verticalStatus = j.optBoolean("verticalStatus", true))
    }.getOrElse {
        statePayloadInvalid = legacyRaw != null
        LauncherState(loading = false, error = "Saved Home layout could not be read; it was left unchanged.")
    }

    override fun onCleared() { launcherApps.unregisterCallback(callback) }
}

/** Render adaptive layers through the launcher's icon silhouette, preserving original app
 * artwork. The silhouette is the iOS app-icon shape (22.37% continuous corners, [Corner.icon]).
 * Layers are drawn in full and the outside is then cleared through an antialiased mask, rather
 * than hard-clipping, so the curved edge is smooth at every size.
 */
private fun launcherIcon(drawable: Drawable, style: IconStyle = IconStyle.ORIGINAL, dark: Boolean = false,
    accent: WallpaperAccent? = null, lit: Boolean = false, shape: AppIconShape? = null): Bitmap {
    // Cut to a Material shape instead of the rounded square (Icon Shape): the same layers, the same smooth mask, another outline.
    if (style.hyper) return hyperGlassIcon(drawable, style, accent, shape)
    val cut = com.jake.duolauncher.appearance.IconOutlines.of(shape, 144f)
    val bitmap = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    if (drawable !is AdaptiveIconDrawable) drawLegacyIcon(canvas, drawable, style == IconStyle.DARK)
    else {
    drawable.setBounds(0, 0, 144, 144)
    if (style.recolours) drawThemed(canvas, drawable, dark, accent)
    else {
        // The artwork as iOS shows an app's: a logo drawn small in the middle of its tile is enlarged to fill it (within Android's safe zone),
        // and on the Dark style it sits on a near-black tile, lifted if it was drawn dark for a light one.
        val foreground = drawable.foreground?.let { fg -> Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).also { fg.draw(Canvas(it)) } }
        val stats = foreground?.let { IconArt.stats(it) }
        // The Dark style keeps the app's colour: a neutral glyph (white, or black) sits on the dark tile in the colour its own background had, lifted to
        // a vivid version, so the icons still pop; an already coloured glyph is left as it is.
        val fgHue = if (style == IconStyle.DARK && foreground != null) IconArt.hue(IntArray(144 * 144).also { foreground.getPixels(it, 0, 144, 0, 0, 144, 144) }) else null
        val darkTint = if (style == IconStyle.DARK && foreground != null && fgHue != null) {
            val bg = drawable.background?.let { b -> Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).also { b.setBounds(0, 0, 144, 144); b.draw(Canvas(it)) } }
            val bgHue = bg?.let { IconArt.hue(IntArray(144 * 144).also { px -> it.getPixels(px, 0, 144, 0, 0, 144, 144) }) }
            if (fgHue.saturation < IconArt.NEUTRAL && bgHue?.colour != null && bgHue.saturation >= IconArt.NEUTRAL) IconArt.lifted(bgHue.colour) else null
        } else null
        if (style == IconStyle.DARK) drawDarkTile(canvas) else drawable.background?.draw(canvas)
        canvas.save()
        // In a scalloped outline the art is drawn a little smaller, so a logo that reached the rounded square's edge clears the dips.
        val grow = IconArt.fillScale(stats?.extent ?: 1f) * (if (cut != null) IconArt.SHAPED_ART else 1f)
        canvas.scale(grow, grow, 72f, 72f)
        val monochrome = if (android.os.Build.VERSION.SDK_INT >= 33) drawable.monochrome else null
        // Dark art is lifted only when it is neutral: dark but coloured art (a red button) keeps its colour.
        val darkArt = (stats?.luminance ?: 1f) < IconArt.DARK_ART && (fgHue?.saturation ?: 0f) < IconArt.NEUTRAL
        if (darkTint != null && foreground != null) {
            // Light glyphs are multiplied by the colour (white becomes it, shading stays shading); dark glyphs are filled with it.
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
            paint.colorFilter = if (darkArt) android.graphics.PorterDuffColorFilter(darkTint, android.graphics.PorterDuff.Mode.SRC_IN)
                else android.graphics.LightingColorFilter(darkTint, 0)
            canvas.drawBitmap(foreground, 0f, 0f, paint)
        }
        else if (style == IconStyle.DARK && darkArt && monochrome != null)
            monochrome.mutate().apply { setBounds(0, 0, 144, 144); setTint(0xFFE5E5EA.toInt()) }.draw(canvas)
        else if (foreground != null) canvas.drawBitmap(foreground, 0f, 0f, if (style == IconStyle.DARK && darkArt)
            android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { colorFilter = android.graphics.LightingColorFilter(0x888888, 0x777777) }
            else android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
    }
    }
    val outside = if (cut != null) Path(cut) else Path().also { Squircle.build(144f, 144f, 144f * Corner.ICON_FRACTION, AndroidPathSink(it)) }
    outside.fillType = Path.FillType.INVERSE_WINDING
    canvas.drawPath(outside, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
    })
    // Themed icons are painted as glass with their own light; original icons get the raised look here, inside the same silhouette.
    if (lit && !style.recolours) drawIconLighting(canvas, 144f, cut)
    return bitmap
}

/**
 * An app's icon as hyper glass (appearance/HyperGlassIcon.kt), made once as a picture like every other icon style: the app's own
 * picture with its plate taken off, inside glass cut to [shape], on the card [style] names. The picture is made by the same sums the
 * live shader repeats, at the strength the glass has at rest, so it is the same on every Android version and costs nothing to show.
 */
private fun hyperGlassIcon(drawable: Drawable, style: IconStyle, accent: WallpaperAccent?, shape: AppIconShape?): Bitmap {
    val glass = com.jake.duolauncher.appearance.HyperGlass
    val card = when (style) {
        IconStyle.HYPER_LIGHT, IconStyle.HYPER_LIGHT_COLOR -> 0xFFFFFFFF.toInt()
        // The launcher's accent: the wallpaper's when "Color from wallpaper" is on, otherwise Uno's orange.
        IconStyle.HYPER_ACCENT -> (accent?.accent ?: com.jake.duolauncher.panel.IosOrange).toArgb()
        // No card: the glass's own faint tint, and see-through. On Home the wallpaper behind it is drawn live (HyperGlassHome).
        IconStyle.HYPER_CLEAR, IconStyle.HYPER_CLEAR_COLOR -> glass.clear.toArgb()
        else -> 0xFF000000.toInt()
    }
    val mono = when (style) {
        IconStyle.HYPER_COLOR, IconStyle.HYPER_CLEAR_COLOR, IconStyle.HYPER_LIGHT_COLOR -> null
        IconStyle.HYPER_LIGHT -> 0xFF111114.toInt()
        else -> 0xFFFFFFFF.toInt()
    }
    val size = com.jake.duolauncher.appearance.HyperGlassHome.ICON_PX
    // Made at twice the size and shrunk with filtering: the folded edge squeezes the picture, and one sample a pixel showed it as stair-steps.
    val big = size * 2
    val textures = com.jake.duolauncher.appearance.HyperGlassTextures(
        com.jake.duolauncher.appearance.HyperGlassTextures.unplated(drawable, big, mono, com.jake.duolauncher.appearance.HyperGlassShapes.fit(shape)))
    val field = com.jake.duolauncher.appearance.HyperGlassShapes.of(shape, big, big * Corner.ICON_FRACTION).field
    val pixels = glass.render(textures.texture, textures.frost, field, glass.REST, card)
    // The sums give premultiplied colour, which is what a bitmap keeps.
    val buffer = java.nio.ByteBuffer.allocate(pixels.size * 4)
    for (c in pixels) { buffer.put((c shr 16).toByte()); buffer.put((c shr 8).toByte()); buffer.put(c.toByte()); buffer.put((c ushr 24).toByte()) }
    buffer.rewind()
    val made = Bitmap.createBitmap(big, big, Bitmap.Config.ARGB_8888).also { it.copyPixelsFromBuffer(buffer) }
    return Bitmap.createScaledBitmap(made, size, size, true).also { if (it !== made) made.recycle() }
}

/** Themed icons, painted as liquid glass. The icon is a translucent tinted tile (lighter at the top, so the
 * wallpaper reads through it), with a soft glow under the glyph for depth, a specular sheen over the upper
 * left, and a rim that is bright at the lit corner and fades to the opposite one, matching the directional rim
 * light on every live glass surface. The glyph is the app's own monochrome layer (Android 13+) in the palette's
 * ink; apps without one are greyscaled and washed toward the glass color instead.
 *
 * It all happens in a bitmap, because icons are drawn as images: there is no per-icon backdrop sampling here,
 * so this is the look of glass, not live refraction.
 */
private fun drawThemed(canvas: Canvas, drawable: AdaptiveIconDrawable, dark: Boolean, accent: WallpaperAccent? = null) {
    val size = 144f
    val palette = if (dark) DarkDuoPalette else LightDuoPalette
    // With "Color from wallpaper" on, icons take the wallpaper's hue; the colors are chosen for contrast.
    val ink = (accent?.ink ?: palette.ink).toArgb()
    val glass = (accent?.glass ?: palette.glass).toArgb()
    fun mix(a: Int, b: Int, t: Float) = android.graphics.Color.argb(255,
        (android.graphics.Color.red(a) + (android.graphics.Color.red(b) - android.graphics.Color.red(a)) * t).toInt(),
        (android.graphics.Color.green(a) + (android.graphics.Color.green(b) - android.graphics.Color.green(a)) * t).toInt(),
        (android.graphics.Color.blue(a) + (android.graphics.Color.blue(b) - android.graphics.Color.blue(a)) * t).toInt())
    val lit = mix(glass, android.graphics.Color.WHITE, if (dark) .16f else .55f)
    val deep = mix(glass, android.graphics.Color.BLACK, if (dark) .22f else .10f)
    val shape = Path().also { Squircle.build(size, size, size * Corner.ICON_FRACTION, AndroidPathSink(it)) }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    // 1. The tile: translucent glass, brighter toward the light.
    paint.shader = android.graphics.LinearGradient(0f, 0f, size * .35f, size,
        withAlpha(lit, 232), withAlpha(deep, 196), android.graphics.Shader.TileMode.CLAMP)
    canvas.drawPath(shape, paint)
    paint.shader = null

    // 2. The glyph, on its own layer so it can cast a soft shadow.
    val glyph = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
    val glyphCanvas = Canvas(glyph)
    val monochrome = if (android.os.Build.VERSION.SDK_INT >= 33) drawable.monochrome else null
    if (monochrome != null) {
        monochrome.mutate().apply { setBounds(0, 0, 144, 144); setTint(ink) }.draw(glyphCanvas)
    } else {
        // No monochrome layer: the foreground is almost always the glyph on a transparent field, so its
        // silhouette in the ink color gives the same look as a real monochrome layer.
        val layer = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888)
        drawable.foreground?.draw(Canvas(layer))
        glyphCanvas.drawBitmap(layer, 0f, 0f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = android.graphics.PorterDuffColorFilter(ink, android.graphics.PorterDuff.Mode.SRC_IN) })
    }
    // A blurred, darkened copy offset downward is the shadow (a tiny scale-down and back up is a cheap blur).
    val soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(glyph, 36, 36, true), 144, 144, true)
    val shadowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = android.graphics.PorterDuffColorFilter(withAlpha(deep, 255), android.graphics.PorterDuff.Mode.SRC_IN)
        alpha = if (dark) 150 else 110
    }
    canvas.save(); canvas.clipPath(shape)
    canvas.drawBitmap(soft, 0f, 4f, shadowPaint)
    canvas.drawBitmap(glyph, 0f, 0f, null)

    // 3. The sheen: a white wash over the upper left that fades out toward the middle.
    paint.shader = android.graphics.RadialGradient(size * .2f, size * .1f, size * .85f,
        intArrayOf(withAlpha(android.graphics.Color.WHITE, if (dark) 70 else 150), withAlpha(android.graphics.Color.WHITE, 0)),
        floatArrayOf(0f, 1f), android.graphics.Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, size, size, paint)
    paint.shader = null
    canvas.restore()

    // 4. The rim: bright where the light hits, nearly gone on the far side, plus a faint dark inner edge there.
    paint.style = android.graphics.Paint.Style.STROKE
    paint.strokeWidth = 3.2f
    canvas.save(); canvas.translate(0f, 0f)
    paint.shader = android.graphics.LinearGradient(0f, 0f, size, size,
        intArrayOf(withAlpha(android.graphics.Color.WHITE, 245), withAlpha(android.graphics.Color.WHITE, 60),
            withAlpha(android.graphics.Color.WHITE, 120)),
        floatArrayOf(0f, .55f, 1f), android.graphics.Shader.TileMode.CLAMP)
    val rim = Path(); val m = android.graphics.Matrix()
    m.setScale((size - 3.2f) / size, (size - 3.2f) / size, size / 2f, size / 2f)
    shape.transform(m, rim)
    canvas.drawPath(rim, paint)
    canvas.restore()
}

private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

/** iOS's dark icon tile: graphite at the top shading to black. */
private fun drawDarkTile(canvas: Canvas) {
    canvas.drawRect(0f, 0f, 144f, 144f, android.graphics.Paint().apply {
        shader = android.graphics.LinearGradient(0f, 0f, 0f, 144f, 0xFF2C2C2E.toInt(), 0xFF0A0A0B.toInt(), android.graphics.Shader.TileMode.CLAMP) })
}

/**
 * An app whose icon is not adaptive (an old or a round icon). Drawn as it came, it kept its own outline (a circle, a rounded square) among the
 * squircles. Now it sits in the squircle: full size if it is opaque to its corners, else at [IconArt.LEGACY_INSET] of the tile on a background in
 * its own edge colour (white if it has none), or the Dark style's tile.
 */
private fun drawLegacyIcon(canvas: Canvas, drawable: Drawable, darkStyle: Boolean) {
    val art = drawable.toBitmap(144, 144)
    val corners = listOf(art.getPixel(3, 3), art.getPixel(140, 3), art.getPixel(3, 140), art.getPixel(140, 140))
    if (corners.all { android.graphics.Color.alpha(it) > 220 }) { canvas.drawBitmap(art, 0f, 0f, null); return }
    if (darkStyle) drawDarkTile(canvas) else canvas.drawColor(IconArt.edgeColour(art) ?: android.graphics.Color.WHITE)
    val s = IconArt.LEGACY_INSET
    canvas.save(); canvas.scale(s, s, 72f, 72f)
    canvas.drawBitmap(art, 0f, 0f, android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG))
    canvas.restore()
}

/** The measurements behind the icon renderer's choices. Pure arithmetic over pixels, so it is unit-tested. */
internal object IconArt {
    /** How much of the tile (its larger side) the artwork should span at least; smaller artwork is enlarged up to [MAX_GROW]. */
    const val TARGET_EXTENT = .6f
    const val MAX_GROW = 1.2f
    /** How much smaller the artwork is drawn inside a Material shape than inside the rounded square, so it clears the outline's dips. */
    const val SHAPED_ART = .9f
    /** Artwork darker than this (mean luminance of its opaque pixels) would vanish on the Dark style's tile, so it is lifted. */
    const val DARK_ART = .28f
    /** How much of the tile a legacy icon with transparent corners takes. */
    const val LEGACY_INSET = .8f

    class Stats(val extent: Float, val luminance: Float)

    /** Below this mean saturation (of opaque pixels) artwork reads as neutral (white, grey or black), and the Dark style gives it the app's colour. */
    const val NEUTRAL = .25f

    /** What an icon layer's colour is: its mean saturation (0 for grey), and the vivid colour of its more saturated pixels (null when it has none). Over raw ARGB so it is unit-tested. */
    class Hue(val saturation: Float, val colour: Int?)

    fun hue(pixels: IntArray): Hue {
        var sat = 0.0; var n = 0; var wr = 0.0; var wg = 0.0; var wb = 0.0; var weight = 0.0
        for (c in pixels) {
            if ((c ushr 24) < 200) continue
            val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
            val hi = maxOf(r, g, b) / 255.0; val lo = minOf(r, g, b) / 255.0
            val sv = if (hi == 0.0) 0.0 else (hi - lo) / hi
            sat += sv; n++
            val w = sv * sv * hi
            wr += r * w; wg += g * w; wb += b * w; weight += w
        }
        if (n == 0) return Hue(0f, null)
        val colour = if (weight < 1e-6) null else (0xFF shl 24) or ((wr / weight).toInt() shl 16) or ((wg / weight).toInt() shl 8) or (wb / weight).toInt()
        return Hue((sat / n).toFloat(), colour)
    }

    /** [colour] pushed to a vivid, bright version of itself for a glyph on a dark tile: same hue, saturation at least .6, brightness full. */
    fun lifted(colour: Int): Int {
        val hsv = FloatArray(3); android.graphics.Color.colorToHSV(colour, hsv)
        hsv[1] = hsv[1].coerceAtLeast(.6f); hsv[2] = 1f
        return android.graphics.Color.HSVToColor(hsv)
    }

    /** The share of the tile the artwork's opaque pixels span (its larger side), and their mean luminance. */
    fun stats(bitmap: Bitmap): Stats {
        val w = bitmap.width; val h = bitmap.height
        val px = IntArray(w * h).also { bitmap.getPixels(it, 0, w, 0, 0, w, h) }
        var minX = w; var minY = h; var maxX = -1; var maxY = -1; var lum = 0.0; var n = 0
        for (y in 0 until h step 2) for (x in 0 until w step 2) {
            val c = px[y * w + x]
            if ((c ushr 24) < 40) continue
            if (x < minX) minX = x; if (x > maxX) maxX = x; if (y < minY) minY = y; if (y > maxY) maxY = y
            lum += (.2126 * ((c shr 16) and 255) + .7152 * ((c shr 8) and 255) + .0722 * (c and 255)) / 255.0; n++
        }
        if (n == 0) return Stats(1f, 1f)
        return Stats(maxOf(maxX - minX, maxY - minY).toFloat() / w, (lum / n).toFloat())
    }

    /** How much to enlarge artwork spanning [extent] of the tile: none at [TARGET_EXTENT] or more, at most [MAX_GROW]. */
    fun fillScale(extent: Float): Float = if (extent <= 0f || extent >= TARGET_EXTENT) 1f else (TARGET_EXTENT / extent).coerceAtMost(MAX_GROW)

    /** The colour along an icon's edge where it is opaque (its own background), or null when its edge is clear. */
    fun edgeColour(bitmap: Bitmap): Int? {
        val w = bitmap.width; val h = bitmap.height
        val samples = (0 until w step 6).flatMap { listOf(bitmap.getPixel(it, h / 2), bitmap.getPixel(w / 2, it)) }
            .filter { (it ushr 24) > 220 }
        if (samples.isEmpty()) return null
        fun avg(shift: Int) = samples.map { (it shr shift) and 255 }.average().toInt()
        return android.graphics.Color.rgb(avg(16), avg(8), avg(0))
    }
}
