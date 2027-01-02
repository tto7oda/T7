/*
 * T7-owned settings surface.
 * ExteraGram is used as the application foundation; this screen owns its presentation.
 * Licensed under GPL-3.0-or-later; see repository ADDITIONAL_TERMS.md.
 */
package com.exteragram.messenger.preferences

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.CompoundButton
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.GridView
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.BaseAdapter
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import android.animation.ValueAnimator
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.view.animation.LinearInterpolator
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import com.exteragram.messenger.*
import com.radolyn.ayugram.AyuConfig
import com.radolyn.ayugram.messages.AyuMessagesController
import com.exteragram.messenger.plugins.ui.PluginsActivity
import com.exteragram.messenger.appicons.ui.AppIconsActivity
import com.exteragram.messenger.icons.ui.IconPacksActivity
import com.exteragram.messenger.utils.ui.predictiveback.PredictiveBackHandler
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.MessagesStorage
import org.telegram.messenger.UserConfig
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.LocaleController
import org.telegram.messenger.R
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable
import org.telegram.ui.Components.blur3.drawable.color.impl.BlurredBackgroundProviderImpl
import org.telegram.utils.glass.BaseFragmentSimpleGlass
import org.telegram.utils.glass.GlassEngine
import kotlin.jvm.JvmOverloads
import kotlin.math.abs

class T7PreferencesActivity @JvmOverloads constructor(
    private val initialPage: String = "home"
) : BaseFragment() {
    companion object {
        private const val REQUEST_CUSTOM_BANNER = 7307
        private const val REQUEST_INTERFACE_FONT = 7308
        private const val KEY_INTERFACE_FONT_PATH = "interface_font_path"
        private const val KEY_SELECTED_GRADIENT = "selected_gradient"
    }

    private val preferences by lazy {
        context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
    }

    private val cosmeticPreferences by lazy {
        context.getSharedPreferences("t7_profile_cosmetics", Context.MODE_PRIVATE)
    }

    private var cachedInterfaceTypefacePath: String? = null
    private var cachedInterfaceTypeface: Typeface? = null

    private fun profileCosmeticKey(name: String): String =
        "profile_${currentAccount}_${UserConfig.getInstance(currentAccount).clientUserId}_$name"

    private fun migrateProfileCosmetics() {
        val names = listOf("frame_asset", "banner_asset", "custom_banner_uri", "banner_scale", "banner_x", "banner_y")
        val editor = cosmeticPreferences.edit()
        var changed = false
        for (name in names) {
            val key = profileCosmeticKey(name)
            if (cosmeticPreferences.contains(key) || !preferences.contains(key)) continue
            when (val value = preferences.all[key]) {
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is Float -> editor.putFloat(key, value)
            }
            changed = true
        }
        if (changed) editor.commit()
    }

    private var previousStatusBarColor: Int? = null
    private var previousSystemUiVisibility: Int? = null
    private var screenRoot: LinearLayout? = null
    private var pageContainer: FrameLayout? = null
    private val glassEngine = GlassEngine()
    private var pageGlass: BaseFragmentSimpleGlass? = null
    private var toolbarGlassBackground: BlurredBackgroundDrawable? = null
    private val cardGlassEngine = GlassEngine()
    private var cardGlass: BaseFragmentSimpleGlass? = null
    private val cardGlassBackgrounds = mutableListOf<BlurredBackgroundDrawable>()
    private var swipeBackDetector: GestureDetector? = null
    private var currentPage = "home"
    private var pageEnterFromBack = false
    private var pageTransitionPending = false
    private var ghostOptionsExpanded = false
    private val pageStack = ArrayList<String>()
    private var remoteCosmetics: List<T7RemoteAsset>? = null
    private var historyEntries: List<AyuMessagesController.HistoryEntry>? = null
    private var selectedHistoryEntry: AyuMessagesController.HistoryEntry? = null
    private var historyLoadStarted = false
    private var lastCosmeticRefreshAt = 0L
    private var cosmeticsLoading = false
    private var nicknamePlusRefreshStarted = false
    private var lastFramesPlusRefreshAt = 0L
    private var framesPlusActiveOverride: Boolean? = null
    private var nicknamePlusActiveOverride: Boolean? = null
    private var cosmeticsError: String? = null
    private val cosmeticAnimationFilters = mutableMapOf<String, Int>()
    private val cosmeticTierFilters = mutableMapOf<String, Int>()
    private fun dp(value: Float): Int = AndroidUtilities.dp(value)

    private val themes = T7Theme.palettes

    override fun createView(context: Context): View {
        migrateProfileCosmetics()
        T7AssetsApi.initialize(context)
        T7Theme.apply(context)
        // This screen owns its glass toolbar. Detach the empty BaseFragment ActionBar,
        // otherwise its reserved 56dp slot becomes the persistent black gap above T7.
        actionBar?.setAddToContainer(false)
        actionBar?.setOccupyStatusBar(false)
        actionBar?.visibility = View.GONE
        getParentActivity()?.window?.let { window ->
            if (previousStatusBarColor == null) previousStatusBarColor = window.statusBarColor
            if (previousSystemUiVisibility == null) previousSystemUiVisibility = window.decorView.systemUiVisibility
            // Keep the system status bar outside the custom T7 toolbar.
            // Fullscreen layout made status icons overlap the glass capsule and
            // caused OEM-dependent inset handling on Android devices.
            window.statusBarColor = Color.rgb(13, 13, 15)
            window.decorView.systemUiVisibility =
                window.decorView.systemUiVisibility and
                    (View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE).inv() and
                    View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        }
        currentPage = if (initialPage == "history") "history" else "home"
        swipeBackDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                if (e1 != null) {
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    if (dx > dp(110f) && abs(dy) < dp(90f) && velocityX > 0f && pageStack.isNotEmpty()) {
                        goBack()
                        return true
                    }
                }
                return false
            }
        })
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = T7DesignSystem.pageBackground(context)
            // BaseFragment hides its own ActionBar. Reserve the real system-bar inset
            // here so the custom back button never sits beside the clock.
            setPadding(0, AndroidUtilities.statusBarHeight, 0, 0)
            clipToPadding = false
            setOnApplyWindowInsetsListener { view, insets ->
                val topInset = insets.systemWindowInsetTop.takeIf { it > 0 }
                    ?: AndroidUtilities.statusBarHeight
                view.setPadding(0, topInset, 0, 0)
                insets
            }
        }
        val container = FrameLayout(context)
        container.addView(root, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        screenRoot = root
        pageContainer = container
        setupPageGlass(context, container, root)
        buildScreen(context, root)
        if (currentPage == "history") showT7MessageHistory()
        fragmentView = container
        return container
    }

    private fun navigate(page: String) {
        pageStack.add(currentPage)
        currentPage = page
        pageTransitionPending = true
        pageEnterFromBack = false
        // Revalidate an already loaded catalog whenever the user re-enters Profile Studio
        // or one of its collections. loadCatalog() serves the cached list immediately and
        // then delivers the refreshed list when the background request completes.
        if (page == "studio" || page == "frames" || page == "banners") {
            if (remoteCosmetics != null && System.currentTimeMillis() - lastCosmeticRefreshAt > 120_000L) {
                cosmeticsError = null
                requestRemoteCosmetics()
            }
        }
        screenRoot?.let { buildScreen(context, it) }
    }

    private fun goBack() {
        if (pageStack.isNotEmpty()) {
            currentPage = pageStack.removeAt(pageStack.lastIndex)
            pageEnterFromBack = true
            pageTransitionPending = true
            screenRoot?.let { buildScreen(context, it) }
        } else {
            finishFragment()
        }
    }

    override fun onBackPressed(invoked: Boolean): Boolean {
        if (pageStack.isNotEmpty()) {
            if (invoked) {
                goBack()
            }
            // The T7 subpage handled this back press. Returning false lets
            // ActionBarLayout pop the entire settings fragment as well.
            return true
        }
        return super.onBackPressed(invoked)
    }

    override fun getPredictiveBackHandler(): PredictiveBackHandler? {
        if (pageStack.isEmpty()) return null
        return object : PredictiveBackHandler {
            override fun onBackProgress(progress: Float) {
                val p = progress.coerceIn(0f, 1f)
                screenRoot?.apply {
                    translationX = dp(64f) * p
                    scaleX = 1f - 0.035f * p
                    scaleY = 1f - 0.035f * p
                    alpha = 1f - 0.025f * p
                }
            }

            override fun onBackCancelled() {
                screenRoot?.animate()?.translationX(0f)?.scaleX(1f)?.scaleY(1f)?.alpha(1f)
                    ?.setDuration(T7DesignSystem.Motion.standard)?.start()
            }

            override fun onBackInvoked(): Boolean {
                screenRoot?.animate()?.cancel()
                goBack()
                return true
            }
        }
    }

    private fun buildScreen(context: Context, root: LinearLayout) {
        // Same-page updates (palette, segmented choices, expanded sections) keep the
        // current scroll position. Navigation starts the destination at the top.
        val savedScrollY = if (!pageTransitionPending) {
            ((root.getChildAt(0) as? FrameLayout)?.getChildAt(0) as? ScrollView)?.scrollY ?: 0
        } else 0
        toolbarGlassBackground?.let {
            glassEngine.unregisterDrawable(it)
            toolbarGlassBackground = null
        }
        cardGlassBackgrounds.forEach { cardGlassEngine.unregisterDrawable(it) }
        cardGlassBackgrounds.clear()
        root.removeAllViews()
        root.background = T7DesignSystem.pageBackground(context)
        root.setPadding(0, AndroidUtilities.statusBarHeight, 0, 0)
        val titles = mapOf(
            "home" to "Настройки T7",
            "plus" to "T7 Plus",
            "privacy" to "Приватность",
            "ghost" to "Режим призрака",
            "history" to "История сообщений",
            "appearance" to "Внешний вид",
            "design" to "Дизайн",
            "themes" to "Темы T7",
            "deleted" to "Кастомизация удалённых",
            "studio" to "T7 Profile Studio",
            "frames" to "Рамки профиля",
            "banners" to "Баннеры профиля",
            "general" to "Основные",
            "font" to "Шрифт интерфейса",
            "nickname" to "Дизайн ника"
        )
        val toolbar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(T7DesignSystem.Space.lg), 0, dp(T7DesignSystem.Space.lg), 0)
            background = T7DesignSystem.glassCard(context, elevated = true)
        }
        val back = text(context, "‹", 32f, T7Theme.primaryTextColor(context), true).apply {
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            setOnClickListener { T7DesignSystem.animatePress(this) { goBack() } }
        }
        toolbar.addView(back, LinearLayout.LayoutParams(dp(42f), dp(42f)))
        val titleColumn = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        titleColumn.addView(text(context, titles[currentPage] ?: "Настройки T7", 19f, T7Theme.primaryTextColor(context), true))
        if (currentPage == "home") {
            titleColumn.addView(text(context, "Собственные настройки клиента", 12f, T7Theme.secondaryTextColor(context), false))
        }
        toolbar.addView(titleColumn, LinearLayout.LayoutParams(0, -2, 1f))

        if (currentPage == "frames" || currentPage == "banners") {
            root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(56f)))
            applyToolbarGlass(context, toolbar)
            renderVirtualCosmeticLibrary(context, root, currentPage)
            animatePageIn(root)
            fragmentView = pageContainer ?: root
            return
        }

        val pageLayer = FrameLayout(context).apply {
            clipChildren = true
            clipToPadding = false
        }
        root.addView(pageLayer, LinearLayout.LayoutParams(-1, 0, 1f))
        val scroll = ScrollView(context).apply {
            // The toolbar is a fixed overlay above the scroll viewport. Start the list below it,
            // but allow content to scroll underneath the glass surface after the first row.
            clipToPadding = false
            isFillViewport = false
            setPadding(dp(12f), dp(if (currentPage == "nickname") 80f else 64f), dp(12f), dp(12f))
            scrollBarStyle = View.SCROLLBARS_INSIDE_OVERLAY
        }
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val maxWidth = if (context.resources.configuration.smallestScreenWidthDp >= 600) dp(600f) else -1
            layoutParams = FrameLayout.LayoutParams(maxWidth, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        }
        scroll.setOnTouchListener { _, event ->
            swipeBackDetector?.onTouchEvent(event)
            false
        }
        scroll.addView(content)
        pageLayer.addView(scroll, FrameLayout.LayoutParams(-1, -1))
        toolbar.elevation = dp(14f).toFloat()
        toolbar.clipToOutline = true
        pageLayer.addView(toolbar, FrameLayout.LayoutParams(-1, dp(56f), Gravity.TOP).apply {
            leftMargin = dp(12f)
            topMargin = 0
            rightMargin = dp(12f)
        })
        applyToolbarGlass(context, toolbar)
        var previousScrollY = 0
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            val delta = scrollY - previousScrollY
            if (delta != 0) glassEngine.onScrolled(0, delta)
            previousScrollY = scrollY
        }

        when (currentPage) {
            "home" -> renderHome(context, content)
            "plus" -> renderPlus(context, content)
            "general" -> renderGeneral(context, content)
            "font" -> renderInterfaceFont(context, content)
            "privacy" -> renderPrivacy(context, content)
            "ghost" -> renderGhost(context, content)
            "history" -> renderHistory(context, content)
            "appearance" -> renderAppearance(context, content)
            "design" -> renderDesign(context, content)
            "nickname" -> renderNicknameDesign(context, content)
            "themes" -> renderThemeChoices(context, content)
            "deleted" -> renderDeletedCustomization(context, content)
            "studio" -> renderStudio(context, content)
            "frames" -> renderCosmeticLibrary(context, content, "frames")
            "banners" -> renderCosmeticLibrary(context, content, "banners")
            else -> renderHome(context, content)
        }
        if (savedScrollY > 0) {
            scroll.post { scroll.scrollTo(0, savedScrollY) }
        }
        animatePageIn(root)
    }

    private fun setupPageGlass(context: Context, container: FrameLayout, root: LinearLayout) {
        if (!T7DesignSystem.isLiquidGlass(context) || !BlurredBackgroundProviderImpl.checkBlurEnabled(null)) {
            return
        }
        glassEngine.setRoot(container)
        pageGlass = BaseFragmentSimpleGlass(glassEngine) { T7Theme.backgroundColor(context) }
        pageGlass?.setViews(container, null, null)
        pageGlass?.setCapture { canvas, position ->
            canvas.save()
            canvas.clipRect(position)
            val background = root.background
            if (background != null) {
                background.setBounds(0, 0, root.width, root.height)
                background.draw(canvas)
            }
            val pageLayer = root.getChildAt(0) as? FrameLayout
            val scroll = pageLayer?.getChildAt(0) as? ScrollView
            if (scroll != null && scroll.visibility == View.VISIBLE) {
                canvas.save()
                canvas.translate(scroll.left.toFloat(), scroll.top.toFloat())
                scroll.draw(canvas)
                canvas.restore()
            }
            canvas.restore()
        }

        // Cards blur only the Aurora/page backdrop, never their own surfaces or list rows.
        cardGlassEngine.setRoot(container)
        cardGlass = BaseFragmentSimpleGlass(cardGlassEngine) { T7Theme.backgroundColor(context) }
        cardGlass?.setViews(container, null, null)
        cardGlass?.setCapture { canvas, position ->
            canvas.save()
            canvas.clipRect(position)
            root.background?.let { background ->
                background.setBounds(0, 0, root.width, root.height)
                background.draw(canvas)
            }
            canvas.restore()
        }
    }

    private fun applyToolbarGlass(context: Context, toolbar: View) {
        val glass = pageGlass ?: return
        val drawable = glass.createGlassBackground(toolbar, BlurredBackgroundProviderImpl.simpleActionBar(null))
        drawable.setRadius(dp(18f).toFloat())
        toolbar.background = drawable
        toolbarGlassBackground = drawable
    }

    override fun onFragmentDestroy() {
        getParentActivity()?.window?.let { window ->
            previousStatusBarColor?.let { color -> window.statusBarColor = color }
            previousSystemUiVisibility?.let { flags -> window.decorView.systemUiVisibility = flags }
        }
        previousStatusBarColor = null
        previousSystemUiVisibility = null
        toolbarGlassBackground?.let { glassEngine.unregisterDrawable(it) }
        toolbarGlassBackground = null
        cardGlassBackgrounds.forEach { cardGlassEngine.unregisterDrawable(it) }
        cardGlassBackgrounds.clear()
        cardGlassEngine.setRoot(null)
        cardGlass = null
        glassEngine.setRoot(null)
        pageGlass = null
        pageContainer = null
        super.onFragmentDestroy()
    }

    private fun animatePageIn(view: View) {
        // Rebuilding a setting after a tap is not page navigation. Animating the
        // entire root here caused the visible flash/jump on every theme or option change.
        if (!pageTransitionPending) {
            view.animate().cancel()
            view.alpha = 1f
            view.translationX = 0f
            pageEnterFromBack = false
            return
        }
        val fromBack = pageEnterFromBack
        pageEnterFromBack = false
        pageTransitionPending = false
        if (!T7DesignSystem.animationsEnabled(view.context)) {
            view.alpha = 1f
            view.translationX = 0f
            return
        }
        view.animate().cancel()
        view.alpha = 0.985f
        view.translationX = dp(if (fromBack) -8f else 8f).toFloat()
        view.animate().alpha(1f).translationX(0f)
            .setDuration(T7DesignSystem.Motion.standard).start()
        val root = view as? ViewGroup ?: return
        val pageLayer = root.getChildAt(0) as? FrameLayout
        val scroll = pageLayer?.getChildAt(0) as? ScrollView
        val content = scroll?.getChildAt(0) as? LinearLayout
        content?.let { T7DesignSystem.animateVisibleChildren(it) }
    }


    private data class T7SettingsSearchEntry(
        val title: String,
        val subtitle: String,
        val path: String,
        val target: String
    )

    // Keep this index aligned with the real destinations rendered by T7 settings.
    // Search is local and intentionally indexes only implemented controls/screens.
    private val settingsSearchIndex = listOf(
        T7SettingsSearchEntry("Основные", "Перевод, время, уведомления, производительность и хранение", "Настройки T7", "general"),
        T7SettingsSearchEntry("Не округлять большие числа", "Показывать точное значение вместо 1,2K", "Основные", "general"),
        T7SettingsSearchEntry("Вибрация внутри приложения", "Тактильный отклик интерфейса", "Основные", "general"),
        T7SettingsSearchEntry("Отключить задержку уведомлений", "Не применять дополнительную задержку клиента", "Основные", "general"),
        T7SettingsSearchEntry("Фильтровать Zalgo", "Убирать чрезмерные комбинируемые символы", "Основные", "general"),
        T7SettingsSearchEntry("Ускорение загрузки", "Быстро, ультра, скорость загрузки файлов", "Основные → Производительность", "general"),
        T7SettingsSearchEntry("Ускорение отправки", "Ускоренный режим отправки файлов", "Основные → Производительность", "general"),
        T7SettingsSearchEntry("Локальный Telegram Premium", "Premium-интерфейс и клиентские возможности", "Основные", "general"),
        T7SettingsSearchEntry("Приватность", "Режим призрака и управление видимостью", "Настройки T7", "privacy"),
        T7SettingsSearchEntry("Режим Призрака", "Сеть, прочтение, набор текста и сигналы активности", "Приватность", "ghost"),
        T7SettingsSearchEntry("Не читать сообщения", "Не отправлять подтверждения прочтения", "Приватность → Режим Призрака", "ghost"),
        T7SettingsSearchEntry("Не читать истории", "Не отправлять readStories и просмотры историй", "Приватность → Режим Призрака", "ghost"),
        T7SettingsSearchEntry("Не отправлять онлайн", "Блокировать отправку статуса онлайн", "Приватность → Режим Призрака", "ghost"),
        T7SettingsSearchEntry("Не отправлять печатает", "Отключить typing и upload progress", "Приватность → Режим Призрака", "ghost"),
        T7SettingsSearchEntry("Автоматический офлайн", "Повторно отправлять offline после активности", "Приватность → Режим Призрака", "ghost"),
        T7SettingsSearchEntry("История сообщений", "Сохранение удалённых и изменённых сообщений", "Настройки T7", "history"),
        T7SettingsSearchEntry("Сохранять удалённые", "Хранить копии удалённых сообщений", "История сообщений", "history"),
        T7SettingsSearchEntry("Сохранять историю изменений", "Предыдущие версии отредактированных сообщений", "История сообщений", "history"),
        T7SettingsSearchEntry("Сохранять одноразовые медиа", "Фото, видео и голосовые с таймером", "История сообщений", "history"),
        T7SettingsSearchEntry("Очистить историю", "Удалить сохранённые записи", "История сообщений", "history"),
        T7SettingsSearchEntry("Внешний вид", "Темы, оформление и кастомизация сообщений", "Настройки T7", "appearance"),
        T7SettingsSearchEntry("Дизайн", "Акцент, фон и отдельные цвета интерфейса", "Внешний вид → Оформление T7", "design"),
        T7SettingsSearchEntry("Темы T7", "Палитра, цветовая схема и общее оформление", "Внешний вид → Оформление T7", "themes"),
        T7SettingsSearchEntry("T7 Plus", "Подписка, промокод и статус косметики Plus", "Внешний вид → Оформление T7", "plus"),
        T7SettingsSearchEntry("Иконка приложения", "Значок T7 на главном экране", "Внешний вид → Оформление T7", "app_icons"),
        T7SettingsSearchEntry("Пакеты иконок", "Настройка иконок внутри интерфейса", "Внешний вид → Оформление T7", "icon_packs"),
        T7SettingsSearchEntry("Кастомизация удалённых", "Превью, прозрачность, цвет и значок метки", "Внешний вид → Оформление T7", "deleted"),
        T7SettingsSearchEntry("T7 Profile Studio", "Коллекция рамок и анимированных баннеров профиля", "Внешний вид → Оформление T7", "studio"),
        T7SettingsSearchEntry("Рамки профиля", "Коллекция рамок, оформление аватара", "Внешний вид → T7 Profile Studio", "frames"),
        T7SettingsSearchEntry("Баннеры профиля", "Анимированные и статичные баннеры", "Внешний вид → T7 Profile Studio", "banners"),
        T7SettingsSearchEntry("Плагины T7", "Каталог, установленные расширения и настройки", "Настройки T7", "plugins"),
        T7SettingsSearchEntry("Поддержать проект", "Связаться с разработчиком T7", "Настройки T7", "support")
    )

    private fun openSettingsSearchTarget(target: String) {
        when (target) {
            "plugins" -> presentFragment(PluginsActivity())
            "app_icons" -> presentFragment(AppIconsActivity())
            "icon_packs" -> presentFragment(IconPacksActivity())
            "support" -> try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/tto7oda")))
            } catch (_: Exception) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Не удалось открыть Telegram").show()
            }
            else -> navigate(target)
        }
    }

    private fun settingsSearchIcon(title: String): T7ActionIcon.Kind = when {
        title.contains("призрак", true) || title.contains("онлайн", true) || title.contains("проч", true) -> T7ActionIcon.Kind.GHOST
        title.contains("истори", true) || title.contains("удалён", true) -> T7ActionIcon.Kind.HISTORY
        title.contains("плагин", true) -> T7ActionIcon.Kind.PLUGINS
        title.contains("профил", true) || title.contains("рамк", true) || title.contains("баннер", true) -> T7ActionIcon.Kind.STUDIO
        title.contains("тем", true) || title.contains("дизайн", true) || title.contains("внешний вид", true) -> T7ActionIcon.Kind.PALETTE
        title.contains("t7 plus", true) -> T7ActionIcon.Kind.CROWN
        title.contains("plus", true) || title.contains("премиум", true) -> T7ActionIcon.Kind.HEART
        title.contains("икон", true) -> T7ActionIcon.Kind.APP_ICON
        title.contains("приват", true) -> T7ActionIcon.Kind.GHOST
        title.contains("сброс", true) || title.contains("очист", true) -> T7ActionIcon.Kind.RESET
        title.contains("основ", true) -> T7ActionIcon.Kind.LOCK
        title.contains("настрой", true) -> T7ActionIcon.Kind.SETTINGS
        else -> T7ActionIcon.Kind.GRID
    }

    private fun renderSettingsSearchResult(context: Context, parent: LinearLayout, entry: T7SettingsSearchEntry) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52f)
            setPadding(dp(6f), dp(5f), dp(6f), dp(5f))
            isClickable = true
            isFocusable = true
            background = T7DesignSystem.interactive(context, rounded(Color.TRANSPARENT, T7DesignSystem.Shape.control))
            setOnClickListener {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
                imm?.hideSoftInputFromWindow(windowToken, 0)
                openSettingsSearchTarget(entry.target)
            }
        }
        val icon = T7ActionIcon(
            context,
            settingsSearchIcon(entry.title),
            T7Theme.accentColor(context),
            T7Theme.backgroundColor(context)
        )
        row.addView(icon, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(10f) })
        val labels = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(context, entry.title, 13f, T7Theme.primaryTextColor(context), true))
        labels.addView(text(context, entry.path, 10.5f, T7Theme.secondaryTextColor(context), false).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(2f), 0, 0)
        })
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(text(context, "›", 20f, T7Theme.secondaryTextColor(context), false))
        parent.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun renderHomeSections(context: Context, content: LinearLayout) {
        section(context, content, "КЛИЕНТ")
        val core = card(context, content)
        actionRow(context, core, "Основные", "Перевод, время, уведомления, производительность и хранение", action = { navigate("general") })
        actionRow(context, core, "Приватность", "Режим призрака и управление видимостью", action = { navigate("privacy") })
        actionRow(context, core, "История сообщений", "Сохранение удалённых и изменённых сообщений", action = { navigate("history") })
        section(context, content, "КОНТЕНТ И ВИД")
        val appearance = card(context, content)
        actionRow(context, appearance, "Внешний вид", "Темы, оформление и кастомизация сообщений", action = { navigate("appearance") })
        actionRow(context, appearance, "Поддержать проект", "Связаться с разработчиком T7", action = {
            openSettingsSearchTarget("support")
        })
        actionRow(context, appearance, "Плагины T7", "Каталог, установленные расширения и их настройки", action = { presentFragment(PluginsActivity()) })
    }

    private fun renderHome(context: Context, content: LinearLayout) {
        val searchShell = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(44f)
            setPadding(dp(12f), 0, dp(12f), 0)
            background = T7DesignSystem.rounded(
                context,
                T7Theme.surfaceColor(context),
                14f,
                T7Theme.strokeColor(context)
            )
        }
        searchShell.addView(text(context, "⌕", 24f, T7Theme.accentColor(context), true).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(dp(24f), dp(44f)).apply { marginEnd = dp(8f) })
        val searchInput = EditText(context).apply {
            hint = "Поиск по настройкам"
            textSize = 13f
            setTextColor(T7Theme.primaryTextColor(context))
            setHintTextColor(T7Theme.secondaryTextColor(context))
            setSingleLine(true)
            maxLines = 1
            background = ColorDrawable(Color.TRANSPARENT)
            setPadding(0, 0, 0, 0)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
            includeFontPadding = false
        }
        searchShell.addView(searchInput, LinearLayout.LayoutParams(0, dp(44f), 1f))
        content.addView(searchShell, LinearLayout.LayoutParams(-1, dp(44f)).apply {
            bottomMargin = dp(10f)
        })

        val results = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        val sections = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(results, LinearLayout.LayoutParams(-1, -2))
        content.addView(sections, LinearLayout.LayoutParams(-1, -2))
        renderHomeSections(context, sections)

        searchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val query = s?.toString()?.trim().orEmpty()
                results.removeAllViews()
                if (query.isEmpty()) {
                    results.visibility = View.GONE
                    sections.visibility = View.VISIBLE
                    return
                }
                sections.visibility = View.GONE
                results.visibility = View.VISIBLE
                val matches = settingsSearchIndex.filter { entry ->
                    entry.title.contains(query, ignoreCase = true) ||
                        entry.subtitle.contains(query, ignoreCase = true) ||
                        entry.path.contains(query, ignoreCase = true) ||
                        entry.target.contains(query, ignoreCase = true)
                }
                if (matches.isEmpty()) {
                    results.addView(text(context, "Ничего не найдено", 13f, T7Theme.secondaryTextColor(context), false).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(24f), 0, dp(24f))
                    }, LinearLayout.LayoutParams(-1, -2))
                } else {
                    val resultCard = card(context, results)
                    matches.forEach { renderSettingsSearchResult(context, resultCard, it) }
                }
            }
            override fun afterTextChanged(s: android.text.Editable?) = Unit
        })
    }

    private fun renderPlus(context: Context, content: LinearLayout) {
        content.addView(text(context, "T7 Plus", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(
            context,
            "Подписка открывает косметику уровней Plus и Legendary. Предметы Free остаются бесплатными. Telegram Premium не связан с T7 Plus.",
            13f,
            T7Theme.secondaryTextColor(context),
            false
        ).apply { setPadding(0, dp(5f), 0, dp(16f)) })

        val statusCard = card(context, content)
        val statusView = text(context, "Проверяем подписку…", 15f, T7Theme.primaryTextColor(context), true)
        statusCard.addView(statusView)
        T7PlusApi.refreshStatus(context, currentAccount) { result ->
            statusView.text = result.fold(
                onSuccess = { status ->
                    if (status.active) "T7 Plus активен до: ${status.until?.replace("T", " ")?.take(16) ?: "неизвестно"}"
                    else "T7 Plus не активен"
                },
                onFailure = { "Не удалось проверить подписку: ${it.message ?: "ошибка сети"}" }
            )
        }

        val linkCard = card(context, content)
        val alreadyLinked = T7PlusApi.hasSavedLink(context, currentAccount)
        actionRow(context, linkCard,
            if (alreadyLinked) "Telegram уже привязан" else "Привязать Telegram",
            if (alreadyLinked) "Повторная регистрация не нужна. Привязка сохранена на этом устройстве."
            else "Откроется бот @t7_plusbot. Нажмите «Запустить» и вернитесь в T7.", action = {
            if (alreadyLinked) {
                statusView.text = "Telegram уже привязан. Повторно открывать бота не требуется."
                return@actionRow
            }
            statusView.text = "Создаём защищённую ссылку привязки…"
            T7PlusApi.startLink(context, currentAccount) { result ->
                result.fold(
                    onSuccess = { value ->
                        if (value.startsWith("https://")) {
                            statusView.text = "Откройте бота и нажмите «Запустить». Ожидаем подтверждение…"
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(value)))
                            } catch (_: Exception) {
                                statusView.text = "Не удалось открыть Telegram. Ссылка: $value"
                            }
                        } else if (value == "linked") {
                            statusView.text = "Telegram привязан. Публикуем выбранные рамку и баннер…"
                            val savedFrame = cosmeticPreferences.getString(profileCosmeticKey("frame_asset"), null)
                            val savedBanner = cosmeticPreferences.getString(profileCosmeticKey("banner_asset"), null)
                            T7PlusApi.syncProfileCosmetics(context, currentAccount, savedFrame, savedBanner)
                            cosmeticPreferences.getString(profileCosmeticKey("custom_banner_uri"), null)?.let { savedUri ->
                                T7PlusApi.uploadCustomBanner(context, currentAccount, Uri.parse(savedUri)) { published ->
                                    published.onFailure {
                                        BulletinFactory.of(this).createSimpleBulletin(
                                            R.raw.error, "Не удалось опубликовать пользовательский баннер: ${it.message ?: "ошибка"}"
                                        ).show()
                                    }
                                }
                            }
                            T7PlusApi.refreshStatus(context, currentAccount) { refreshed ->
                                refreshed.onSuccess { statusView.text =
                                    if (it.active) "T7 Plus активен до: ${it.until?.replace("T", " ")?.take(16) ?: "неизвестно"}"
                                    else "Telegram привязан. Активной подписки пока нет."
                                }
                            }
                        }
                    },
                    onFailure = { statusView.text = "Ошибка привязки: ${it.message ?: "попробуйте ещё раз"}" }
                )
            }
        })

        content.addView(text(context, "Сроки подписки", 17f, T7Theme.primaryTextColor(context), true).apply {
            setPadding(dp(2f), dp(12f), 0, dp(8f))
        })
        val plans = card(context, content)
        plans.addView(text(context, "7 дней  ·  30 дней  ·  90 дней  ·  365 дней", 15f, T7Theme.primaryTextColor(context), true))
        plans.addView(text(
            context,
            "Оплата подтверждается вручную. После подтверждения администратор выдаёт одноразовый промокод.",
            12f,
            T7Theme.secondaryTextColor(context),
            false
        ).apply { setPadding(0, dp(6f), 0, dp(4f)) })

        content.addView(text(context, "Активация промокода", 17f, T7Theme.primaryTextColor(context), true).apply {
            setPadding(dp(2f), dp(12f), 0, dp(8f))
        })
        val promoCard = card(context, content)
        val codeInput = EditText(context).apply {
            hint = "T7-XXXX-XXXX-XXXX"
            setSingleLine(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            filters = arrayOf(android.text.InputFilter.LengthFilter(19))
            setTextColor(T7Theme.primaryTextColor(context))
            setHintTextColor(T7Theme.secondaryTextColor(context))
            setPadding(dp(12f), dp(11f), dp(12f), dp(11f))
            background = rounded(T7Theme.backgroundColor(context), 12f, T7Theme.strokeColor(context))
        }
        promoCard.addView(codeInput, LinearLayout.LayoutParams(-1, dp(48f)).apply {
            topMargin = dp(8f)
            bottomMargin = dp(10f)
        })
        val activate = text(context, "Активировать промокод", 14f, T7Theme.primaryTextColor(context), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12f), dp(13f), dp(12f), dp(13f))
            background = T7DesignSystem.interactive(context, rounded(T7Theme.accentColor(context), 14f))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                val code = codeInput.text?.toString()?.trim().orEmpty()
                if (code.isBlank()) {
                    statusView.text = "Введите промокод"
                    return@setOnClickListener
                }
                statusView.text = "Проверяем промокод…"
                T7PlusApi.activate(context, currentAccount, code) { result ->
                    result.fold(
                        onSuccess = { status ->
                            codeInput.text?.clear()
                            statusView.text = "T7 Plus активирован до: ${status.until?.replace("T", " ")?.take(16) ?: "неизвестно"}"
                        },
                        onFailure = { statusView.text = "Не удалось активировать: ${it.message ?: "проверьте код"}" }
                    )
                }
            }
        }
        promoCard.addView(activate, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(6f)
        })

        val support = card(context, content)
        actionRow(context, support, "Получить промокод", "Связаться с администратором для оплаты и подтверждения", action = {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/tto7oda")))
            } catch (_: Exception) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Не удалось открыть Telegram").show()
            }
        })
    }

    private fun renderGeneral(context: Context, content: LinearLayout) {
        content.addView(text(context, "Основные настройки", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Здесь собраны рабочие параметры клиента. Изменения сохраняются в конфигурации движка и применяются сразу там, где это поддерживается.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(4f), 0, dp(10f))
        })

        section(context, content, "ОТОБРАЖЕНИЕ И УДОБСТВО")
        val general = card(context, content)
        switchRow(context, general, "Не округлять большие числа", "Показывать точное значение вместо 1,2K", disableNumberRounding) {
            disableNumberRounding = it
        }
        switchRow(context, general, "Вибрация внутри приложения", "Включить тактильный отклик интерфейса", inAppVibration) {
            inAppVibration = it
        }
        switchRow(context, general, "Отключить задержку уведомлений", "Не применять дополнительную задержку клиента", disableNotificationDelay) {
            disableNotificationDelay = it
        }
        switchRow(context, general, "Фильтровать Zalgo", "Убирать чрезмерные комбинируемые символы из текста", filterZalgo) {
            filterZalgo = it
        }

        section(context, content, "ПРОИЗВОДИТЕЛЬНОСТЬ")
        val performance = card(context, content)
        val speedNames = arrayOf("Выключено", "Быстро", "Ультра")
        actionRow(context, performance, "Ускорение загрузки", "Текущий режим: ${speedNames[downloadSpeedBoost.coerceIn(0, 2)]}", action = {
            AlertDialog.Builder(context, resourceProvider)
                .setTitle("Ускорение загрузки")
                .setItems(speedNames) { _, which ->
                    downloadSpeedBoost = which
                    screenRoot?.let { buildScreen(context, it) }
                }
                .setNegativeButton("Отмена", null)
                .show()
        })
        switchRow(context, performance, "Ускорение отправки", "Использовать ускоренный режим загрузки файлов на сервер", uploadSpeedBoost) {
            uploadSpeedBoost = it
        }

        section(context, content, "TELEGRAM PREMIUM")
        val premium = card(context, content)
        switchRow(
            context,
            premium,
            "Локальный Telegram Premium",
            "Включает Premium-интерфейс и клиентские возможности на этом устройстве. Серверные ограничения Telegram не меняет.",
            AyuConfig.localPremium
        ) { enabled ->
            AyuConfig.localPremium = enabled
            AyuConfig.editor.putBoolean("localPremium", enabled).apply()
            // Local Premium is a client-wide mode, so refresh every active account.
            for (account in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                val accountConfig = UserConfig.getInstance(account)
                if (accountConfig.isClientActivated) {
                    MessagesController.getInstance(account).updatePremium(accountConfig.isPremium)
                    NotificationCenter.getInstance(account)
                        .postNotificationName(NotificationCenter.currentUserPremiumStatusChanged)
                }
            }
            NotificationCenter.getGlobalInstance()
                .postNotificationName(NotificationCenter.premiumStatusChangedGlobal)
        }

        content.addView(text(context, "Параметры перевода, выбора языка и папки сохранения подключим отдельными подразделами после переноса их диалогов и проверок из исходного интерфейса. Здесь намеренно нет переключателей-заглушек.", 12f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(dp(3f), dp(14f), dp(3f), 0)
        })
    }

    private fun renderPrivacy(context: Context, content: LinearLayout) {
        content.addView(text(context, "Управление приватностью", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Настройки активности и видимости собраны внутри отдельных функций.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(4f), 0, dp(10f))
        })
        val group = card(context, content)
        actionRow(context, group, "Режим Призрака", "Сеть, прочтение, набор текста и другие сигналы активности", action = { navigate("ghost") })
    }

    private fun renderGhost(context: Context, content: LinearLayout) {
        content.addView(text(context, "Режим Призрака", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Управление сетевыми сигналами активности. Правила применяются к исходящим запросам клиента.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(4f), 0, dp(10f))
        })

        val enabledRules = listOf(
            !AyuConfig.sendReadPackets,
            !AyuConfig.sendStoryReadPackets,
            !AyuConfig.sendOnlinePackets,
            !AyuConfig.sendUploadProgress,
            AyuConfig.sendOfflinePacketAfterOnline
        ).count { it }

        val group = card(context, content)
        actionRow(
            context,
            group,
            "Сетевые правила · $enabledRules/5",
            if (ghostOptionsExpanded) "Свернуть параметры" else "Показать пять параметров"
        ) {
            ghostOptionsExpanded = !ghostOptionsExpanded
            screenRoot?.let { buildScreen(context, it) }
        }

        if (ghostOptionsExpanded) {
            checkRow(context, group, "Не читать сообщения", "Не отправлять подтверждения прочтения и открытия содержимого", !AyuConfig.sendReadPackets) {
                AyuConfig.sendReadPackets = !it
                AyuConfig.editor.putBoolean("sendReadPackets", AyuConfig.sendReadPackets).apply()
            }
            checkRow(context, group, "Не читать истории", "Не отправлять readStories и incrementStoryViews", !AyuConfig.sendStoryReadPackets) {
                AyuConfig.sendStoryReadPackets = !it
                AyuConfig.editor.putBoolean("sendStoryReadPackets", AyuConfig.sendStoryReadPackets).apply()
            }
            checkRow(context, group, "Не отправлять «онлайн»", "Блокирует updateStatus(offline=false), пропускает offline=true", !AyuConfig.sendOnlinePackets) {
                AyuConfig.sendOnlinePackets = !it
                AyuConfig.editor.putBoolean("sendOnlinePackets", AyuConfig.sendOnlinePackets).apply()
            }
            checkRow(context, group, "Не отправлять «печатает» и upload progress", "Отключает typing и индикаторы загрузки файлов", !AyuConfig.sendUploadProgress) {
                AyuConfig.sendUploadProgress = !it
                AyuConfig.sendTypingPackets = !it
                AyuConfig.editor.putBoolean("sendUploadProgress", AyuConfig.sendUploadProgress)
                    .putBoolean("sendTypingPackets", AyuConfig.sendTypingPackets).apply()
            }
            checkRow(context, group, "Автоматический «офлайн»", "Повторно отправлять offline=true после сетевой активности", AyuConfig.sendOfflinePacketAfterOnline) {
                AyuConfig.sendOfflinePacketAfterOnline = it
                AyuConfig.editor.putBoolean("sendOfflinePacketAfterOnline", it).apply()
            }
        }
    }

    private fun renderHistory(context: Context, content: LinearLayout) {
        content.addView(text(context, "История сообщений", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Все удалённые сообщения, которые клиент успел сохранить. История изменений хранится отдельно.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(4f), 0, dp(10f))
        })
        val group = card(context, content)
        switchRow(context, group, "Сохранять удалённые", "Хранить копии удалённых сообщений в локальной истории", AyuConfig.saveDeletedMessages) {
            AyuConfig.saveDeletedMessages = it
            AyuConfig.editor.putBoolean("saveDeletedMessages", it).apply()
        }
        switchRow(context, group, "Сохранять историю изменений", "Хранить предыдущие версии отредактированных сообщений", AyuConfig.saveMessagesHistory) {
            AyuConfig.saveMessagesHistory = it
            AyuConfig.editor.putBoolean("saveMessagesHistory", it).apply()
        }
        switchRow(context, group, "Сохранять одноразовые медиа", "Копировать фото, видео и голосовые с таймером в локальную историю T7 до их исчезновения", AyuConfig.saveOneTimeMedia) {
            AyuConfig.saveOneTimeMedia = it
            AyuConfig.editor.putBoolean("saveOneTimeMedia", it).apply()
        }
        actionRow(context, group, if (historyEntries == null) "Открыть историю" else "Обновить историю", "Просмотреть все сохранённые удалённые сообщения", action = {
            historyLoadStarted = false
            showT7MessageHistory()
        })
        actionRow(context, group, "Очистить историю", "Удерживай 0,9 сек. для удаления всех сохранённых записей", danger = true, action = {
            AyuMessagesController.getInstance().clearHistory(UserConfig.getInstance(currentAccount).clientUserId)
            historyEntries = null
            historyLoadStarted = false
        }, holdToConfirm = true)

        val selectedEntry = selectedHistoryEntry
        if (selectedEntry != null) {
            actionRow(context, group, "← Назад к истории", "Вернуться к списку событий", action = {
                selectedHistoryEntry = null
                screenRoot?.let { buildScreen(context, it) }
            })
            val edited = selectedEntry.eventType == 1
            content.addView(text(
                context,
                getHistoryDialogTitle(selectedEntry.message.dialog_id),
                17f,
                T7Theme.primaryTextColor(context),
                true
            ))
            content.addView(text(
                context,
                getHistoryDate(selectedEntry.eventDate) + " · " + if (edited) "Изменено" else "Удалено",
                11f,
                if (edited) T7Theme.accentAt(0) else T7Theme.dangerColor(context),
                true
            ).apply { setPadding(0, dp(4f), 0, dp(10f)) })
            val detail = card(context, content)
            detail.addView(text(
                context,
                getT7HistoryPreview(selectedEntry.message),
                14f,
                T7Theme.primaryTextColor(context),
                false
            ).apply {
                setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
            })
            val savedMediaPath = selectedEntry.message.attachPath?.takeIf { it.isNotBlank() }
            if (savedMediaPath != null) {
                actionRow(context, detail, "Сохранить вложение", "Скопировать файл в Загрузки/T7Gram", action = {
                    try {
                        val source = File(savedMediaPath)
                        if (!source.isFile) {
                            Toast.makeText(context, "Файл вложения не найден", Toast.LENGTH_SHORT).show()
                        } else {
                            val targetDir = File(
                                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                                "T7Gram"
                            )
                            if (!targetDir.exists() && !targetDir.mkdirs()) throw java.io.IOException("Не удалось создать папку T7Gram")
                            val baseName = source.name.ifBlank { "T7_media_${selectedEntry.message.id}" }
                            var target = File(targetDir, baseName)
                            var suffix = 1
                            while (target.exists()) {
                                val dot = baseName.lastIndexOf('.')
                                val candidate = if (dot > 0) baseName.substring(0, dot) + "_${suffix}" + baseName.substring(dot) else "${baseName}_${suffix}"
                                target = File(targetDir, candidate)
                                suffix++
                            }
                            FileInputStream(source).use { input ->
                                FileOutputStream(target).use { output -> input.copyTo(output) }
                            }
                            Toast.makeText(context, "Сохранено: Загрузки/T7Gram/${target.name}", Toast.LENGTH_LONG).show()
                        }
                    } catch (e: Exception) {
                        Toast.makeText(context, "Не удалось сохранить: ${e.message ?: "ошибка файла"}", Toast.LENGTH_LONG).show()
                    }
                })
            }
            if (edited) {
                val revisions = AyuMessagesController.getInstance().getRevisions(
                    UserConfig.getInstance(currentAccount).clientUserId,
                    selectedEntry.message.dialog_id,
                    selectedEntry.message.id
                )
                if (revisions.isNotEmpty()) {
                    section(context, content, "ПРЕДЫДУЩИЕ ВЕРСИИ")
                    revisions.forEach { revision ->
                        val version = card(context, content)
                        version.addView(text(
                            context,
                            getHistoryDate(revision.entityCreateDate),
                            10f,
                            T7Theme.accentAt(0),
                            true
                        ))
                        val previousText = revision.text?.takeIf { it.isNotBlank() }
                            ?: if (!revision.mediaPath.isNullOrBlank()) "Предыдущая версия с вложением" else "Предыдущая версия без текста"
                        version.addView(text(
                            context,
                            previousText,
                            13f,
                            T7Theme.primaryTextColor(context),
                            false
                        ).apply { setPadding(0, dp(5f), 0, 0) })
                    }
                }
            }
        } else {
            when (val entries = historyEntries) {
                null -> content.addView(text(context, "Нажми «Открыть историю», чтобы загрузить сохранённые события.", 12f, T7Theme.secondaryTextColor(context), false))
                else -> {
                    section(context, content, "УДАЛЁННЫЕ СООБЩЕНИЯ")
                    if (entries.isEmpty()) {
                        content.addView(text(context, "История пока пуста.", 13f, T7Theme.secondaryTextColor(context), false))
                    } else {
                        val historyCard = card(context, content)
                        entries.forEach { entry ->
                            actionRow(
                                context,
                                historyCard,
                                getHistoryDialogTitle(entry.message.dialog_id) + " · Удалено",
                                getHistoryDate(entry.eventDate) + " · " + getT7HistoryPreview(entry.message).replace("\n", " · "),
                                danger = true,
                                action = {
                                    selectedHistoryEntry = entry
                                    screenRoot?.let { buildScreen(context, it) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }


    private fun renderInterfaceFont(context: Context, content: LinearLayout) {
        content.addView(text(context, "Шрифт интерфейса", 19f, T7Theme.primaryTextColor(context), true))
        content.addView(text(
            context,
            "Собственный шрифт для настроек T7 и экранов T7. Переписка и системные экраны Telegram не затрагиваются.",
            12f,
            T7Theme.secondaryTextColor(context),
            false
        ).apply { setPadding(0, dp(5f), 0, dp(14f)) })

        val fontCard = card(context, content)
        val currentPath = preferences.getString(KEY_INTERFACE_FONT_PATH, null)
        val currentName = currentPath?.let { File(it).name } ?: "Системный шрифт · Roboto"
        fontCard.addView(text(context, "ТЕКУЩИЙ ШРИФТ", 10f, T7Theme.secondaryTextColor(context), true))
        fontCard.addView(text(context, currentName, 13f, T7Theme.primaryTextColor(context), true).apply {
            setPadding(0, dp(5f), 0, dp(12f))
        })
        fontCard.addView(text(context, "Aa", 34f, T7Theme.primaryTextColor(context), true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5f), 0, dp(4f))
        })
        fontCard.addView(text(context, "Привет, это шрифт T7", 17f, T7Theme.primaryTextColor(context), false).apply {
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(14f))
        })

        val choose = text(context, "Выбрать файл", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = T7DesignSystem.interactive(context, rounded(T7Theme.accentColor(context), 14f))
            setPadding(dp(16f), dp(13f), dp(16f), dp(13f))
            isClickable = true
            isFocusable = true
            setOnClickListener { openInterfaceFontPicker() }
        }
        content.addView(choose, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(12f)
        })
        val reset = text(context, "Сбросить · Roboto", 13f, T7Theme.primaryTextColor(context), true).apply {
            gravity = Gravity.CENTER
            background = T7DesignSystem.interactive(context, rounded(T7Theme.surfaceColor(context), 14f, T7Theme.strokeColor(context)))
            setPadding(dp(16f), dp(12f), dp(16f), dp(12f))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                preferences.edit().remove(KEY_INTERFACE_FONT_PATH).apply()
                cachedInterfaceTypefacePath = null
                cachedInterfaceTypeface = null
                screenRoot?.let { root -> buildScreen(context, root) }
                Toast.makeText(context, "Установлен системный шрифт", Toast.LENGTH_SHORT).show()
            }
        }
        content.addView(reset, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8f)
            bottomMargin = dp(16f)
        })
        content.addView(text(
            context,
            "Поддерживаются TTF, OTF и TTC. Максимальный размер файла — 31 МБ. Шрифт копируется в защищённое хранилище приложения.",
            11f,
            T7Theme.secondaryTextColor(context),
            false
        ))
    }

    private fun openInterfaceFontPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                "font/ttf",
                "font/otf",
                "font/ttc",
                "application/x-font-ttf",
                "application/x-font-otf",
                "application/x-font-ttc",
                "application/octet-stream",
                "*/*"
            ))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_INTERFACE_FONT)
    }

    private fun importInterfaceFont(uri: Uri) {
        val resolver = context.contentResolver
        val displayName = try {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) { null } ?: "custom-font"
        val extension = displayName.substringAfterLast('.', "").lowercase()
        val mime = resolver.getType(uri).orEmpty().lowercase()
        if (extension !in setOf("ttf", "otf", "ttc") &&
            !mime.contains("font") && mime != "application/octet-stream") {
            BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Выберите файл TTF, OTF или TTC").show()
            return
        }

        val maxBytes = 31L * 1024L * 1024L
        try {
            val size = try {
                resolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
                } ?: -1L
            } catch (_: Exception) { -1L }
            if (size > maxBytes) {
                BulletinFactory.of(this).createSimpleBulletin(R.raw.error, "Размер шрифта превышает 31 МБ").show()
                return
            }

            val fontsDir = File(context.filesDir, "t7/fonts")
            if (!fontsDir.exists() && !fontsDir.mkdirs()) throw java.io.IOException("Не удалось создать папку шрифтов")
            val safeExtension = extension.takeIf { it in setOf("ttf", "otf", "ttc") } ?: when {
                mime.contains("otf") -> "otf"
                mime.contains("ttc") -> "ttc"
                else -> "ttf"
            }
            val destination = File(fontsDir, "interface-font.$safeExtension")
            val temporary = File(fontsDir, "interface-font.$safeExtension.tmp")
            var copied = 0L
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        copied += read
                        if (copied > maxBytes) throw IllegalArgumentException("Размер шрифта превышает 31 МБ")
                        output.write(buffer, 0, read)
                    }
                    output.fd.sync()
                }
            } ?: throw java.io.IOException("Не удалось прочитать выбранный файл")

            val validatedTypeface = Typeface.createFromFile(temporary)
            if (!temporary.renameTo(destination)) {
                temporary.copyTo(destination, overwrite = true)
                temporary.delete()
            }
            // Validate the final path too, then persist only after it loads successfully.
            val finalTypeface = Typeface.createFromFile(destination)
            if (validatedTypeface == null || finalTypeface == null) throw IllegalArgumentException("Неподдерживаемый файл шрифта")
            preferences.edit().putString(KEY_INTERFACE_FONT_PATH, destination.absolutePath).apply()
            cachedInterfaceTypefacePath = destination.absolutePath
            cachedInterfaceTypeface = finalTypeface
            screenRoot?.let { root -> buildScreen(context, root) }
            BulletinFactory.of(this).createSimpleBulletin(R.raw.ic_download, "Шрифт интерфейса применён").show()
        } catch (e: Exception) {
            fontsDirSafe().listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
            BulletinFactory.of(this).createSimpleBulletin(
                R.raw.error,
                if (e is IllegalArgumentException && e.message?.contains("31 МБ") == true) "Размер шрифта превышает 31 МБ" else "Не удалось загрузить шрифт"
            ).show()
        }
    }

    private fun fontsDirSafe(): File = File(context.filesDir, "t7/fonts")

    private fun renderAppearance(context: Context, content: LinearLayout) {
        content.addView(text(context, "Оформление T7", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Темы клиента и внешний вид отдельных элементов.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(4f), 0, dp(10f))
        })
        val group = card(context, content)
        actionRow(context, group, "Дизайн", "Акцент, фон и отдельные цвета интерфейса", action = { navigate("design") })
        actionRow(context, group, "Шрифт интерфейса", "Установить собственный TTF, OTF или TTC", action = { navigate("font") })
        actionRow(context, group, "Темы T7", "Выбор цветовой палитры и общего оформления", action = { navigate("themes") })
        actionRow(context, group, "T7 Plus", "Подписка, промокод и статус косметики Plus", action = { navigate("plus") })
        actionRow(context, group, "Иконка приложения", "Выбрать значок T7 на главном экране", action = { presentFragment(AppIconsActivity()) })
        actionRow(context, group, "Пакеты иконок", "Настройка иконок внутри интерфейса", action = { presentFragment(IconPacksActivity()) })
        actionRow(context, group, "Кастомизация удалённых", "Превью, прозрачность, цвет и значок метки", action = { navigate("deleted") })
        actionRow(context, group, "T7 Profile Studio", "Коллекция рамок и анимированных баннеров профиля.", action = { navigate("studio") })
    }


    private fun renderDesign(context: Context, content: LinearLayout) {
        content.addView(text(context, "Дизайн T7", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Настрой цвета отдельно от выбранной темы. Все изменения сохраняются и применяются сразу.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(5f), 0, dp(15f))
        })
        val tabs = listOf("Все", "Стиль", "Эффекты", "Палитра", "Ещё")
        val selectedTab = preferences.getInt("design_tab", 3).coerceIn(tabs.indices)
        val nicknameCard = card(context, content)
        actionRow(context, nicknameCard, "Дизайн ника",
            "Градиент имени в списке чатов, сообщениях и поиске",
            action = { navigate("nickname") })
        content.addView(T7SegmentedControl(context, tabs, selectedTab) { index ->
            preferences.edit().putInt("design_tab", index).apply()
            screenRoot?.let { buildScreen(context, it) }
        }, LinearLayout.LayoutParams(-1, dp(42f)))
        renderDesignMessagePreview(context, content)
        if (selectedTab == 1) {
            renderInterfaceStyles(context, content)
            renderDesignStyleOptions(context, content)
            return
        }
        if (selectedTab == 2) {
            renderSeasonalEffects(context, content)
            return
        }
        if (selectedTab == 4) {
            val placeholder = card(context, content)
            placeholder.addView(text(context, "Ещё", 18f, T7Theme.primaryTextColor(context), true))
            placeholder.addView(text(
                context,
                "В разработке",
                13f,
                T7Theme.secondaryTextColor(context),
                false
            ).apply {
                setPadding(0, dp(7f), 0, dp(2f))
            })
            return
        }
        if (selectedTab == 0) {
            renderInterfaceStyles(context, content)
            renderSeasonalEffects(context, content)
        }
        val accents = listOf(
            "Ультрафиолет" to 0xFF7C4DFF.toInt(), "Мята" to 0xFF00BFA5.toInt(),
            "Океан" to 0xFF03A9F4.toInt(), "Закат" to 0xFFFF7043.toInt(),
            "Лайм" to 0xFFCDDC39.toInt(), "Роза" to 0xFFFF80AB.toInt(),
            "Золото" to 0xFFFFC107.toInt(), "Графит" to 0xFF607D8B.toInt(),
            "Белый" to 0xFFFFFFFF.toInt(), "Малина" to 0xFFE91E63.toInt(),
            "Лаванда" to 0xFFB39DDB.toInt(), "Изумруд" to 0xFF00E676.toInt()
        )
        val backgrounds = listOf(
            "Чёрный" to 0xFF000000.toInt(), "Графит" to 0xFF212121.toInt(),
            "Полночь" to 0xFF0D1B2A.toInt(), "Бордо" to 0xFF3E0A14.toInt(),
            "Хвоя" to 0xFF0E2018.toInt(), "Индиго" to 0xFF1A1A5E.toInt(),
            "Океан" to 0xFF0A2540.toInt(), "Мокко" to 0xFF3E2723.toInt()
        )
        section(context, content, "ЦВЕТ АКЦЕНТА")
        renderColorPills(context, content, accents, "t7_accent_color", T7Theme.accentColor(context))
        section(context, content, "ФОН ПРИЛОЖЕНИЯ")
        renderColorPills(context, content, backgrounds, "t7_bg_color", T7Theme.autoColorForCategory(context, "t7_palette_app_bg"))
        val swatches = listOf(
            "Белый" to 0xFFFFFFFF.toInt(), "Чёрный" to 0xFF000000.toInt(),
            "Тёмно-серый" to 0xFF424242.toInt(), "Светло-фиолетовый" to 0xFFD1C4E9.toInt(),
            "Фиолетовый" to 0xFF7C4DFF.toInt(), "Голубой" to 0xFF42A5F5.toInt()
        )
        val categories = listOf(
            "Мои сообщения" to "t7_palette_my_msg",
            "Сообщения собеседника" to "t7_palette_peer_msg",
            "Текст моих сообщений" to "t7_palette_text_my",
            "Текст собеседника" to "t7_palette_text_peer",
            "Ссылки в сообщениях" to "t7_palette_links",
            "Кнопки отправки и микрофона" to "t7_palette_send_buttons",
            "Значки непрочитанных" to "t7_palette_unread",
            "Имена в списке чатов" to "t7_palette_chat_names",
            "Текст в списке чатов" to "t7_palette_chat_text",
            "Фон чата" to "t7_palette_chat_bg",
            "Фон приложения" to "t7_palette_app_bg"
        )
        section(context, content, "ПАЛИТРА")
        categories.forEach { (title, key) ->
            val categoryCard = card(context, content)
            categoryCard.addView(text(context, title, 13f, T7Theme.primaryTextColor(context), true).apply {
                setPadding(0, dp(8f), 0, dp(7f))
            })
            renderPaletteSwatches(context, categoryCard, key, swatches)
        }
        val reset = t7DialogButton(context, "↺  Удерживай для сброса всех своих цветов", false) {
            // The click listener is intentionally inert; the hold gesture below is the only trigger.
        }.apply {
            setPadding(dp(18f), dp(9f), dp(18f), dp(9f))
        }
        installHoldToConfirm(reset) {
            val editor = preferences.edit()
                .remove("t7_accent_color")
                .remove("t7_bg_color")
                .remove("custom_accent_color")
            categories.forEach { (_, key) -> editor.remove(key) }
            editor.apply()
            T7Theme.apply(context, true)
            screenRoot?.let { buildScreen(context, it) }
        }
        content.addView(reset, LinearLayout.LayoutParams(-2, dp(42f)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(12f)
            bottomMargin = dp(24f)
        })
    }

    private fun renderNicknameDesign(context: Context, content: LinearLayout) {
        if (!nicknamePlusRefreshStarted) {
            nicknamePlusRefreshStarted = true
            T7PlusApi.refreshStatus(context, currentAccount) { result ->
                result.onSuccess { status ->
                    // Use the server's entitlement result directly. Do not let an old or
                    // differently formatted cached expiry timestamp lock paid presets.
                    nicknamePlusActiveOverride = status.active ||
                        T7PlusEntitlement.isActive(context, currentAccount)
                    if (currentPage == "nickname") {
                        screenRoot?.let { buildScreen(context, it) }
                    }
                }
            }
        }
        val userId = UserConfig.getInstance(currentAccount).clientUserId.toLong()
        val selectedId = cosmeticPreferences.getString(profileCosmeticKey("nicknameDesignId"), null)
        val plusActive = nicknamePlusActiveOverride ?: T7PlusEntitlement.isActive(context, currentAccount)
        val dark = (context.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

        // The ActionBar already names this page. Keep the preset list clear of
        // duplicate headings and reserve extra scroll inset for the glass toolbar.

        val resetCard = card(context, content)
        actionRow(context, resetCard, "Без оформления",
            if (selectedId == null) "Сейчас выбрано" else "Вернуть обычный цвет имени",
            action = {
                cosmeticPreferences.edit().remove(profileCosmeticKey("nicknameDesignId")).apply()
                T7NicknameGradient.clearCache()
                NotificationCenter.getInstance(currentAccount).postNotificationName(
                    NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME)
                T7PlusApi.syncNicknameDesign(context, currentAccount, null) { result ->
                    if (getParentActivity() != null && result.isFailure &&
                        result.exceptionOrNull()?.message == "telegram_not_linked") {
                        Toast.makeText(context,
                            "Сохранено на устройстве. Для синхронизации привяжите Telegram в T7 Plus.",
                            Toast.LENGTH_LONG).show()
                    }
                }
                screenRoot?.let { buildScreen(context, it) }
            })

        data class NicknamePreset(val id: String, val title: String, val subtitle: String, val plusOnly: Boolean)
        val presets = listOf(
            NicknamePreset("iris", "Ирис", "Мягкий фиолетовый градиент", false),
            NicknamePreset("depth", "Глубина", "Синий и бирюзовый", true),
            NicknamePreset("sunset", "Закат", "Тёплый красно-оранжевый", true),
            NicknamePreset("neon", "Неон", "Яркий розовый градиент", true),
            NicknamePreset("aurora", "Северное сияние", "Три оттенка", true),
            NicknamePreset("platinum", "Платина", "Сдержанный металлический оттенок", false)
        )
        section(context, content, "ПРЕСЕТЫ")
        presets.forEach { preset ->
            val locked = preset.plusOnly && !plusActive
            val presetCard = card(context, content)
            presetCard.setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            val titleRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(text(context, preset.title, 14f, T7Theme.primaryTextColor(context), true),
                LinearLayout.LayoutParams(0, -2, 1f))
            if (locked) {
                titleRow.addView(text(context, "T7 PLUS", 9f, T7Theme.accentColor(context), true))
            } else if (selectedId == preset.id) {
                titleRow.addView(text(context, "✓ ВЫБРАНО", 9f, T7Theme.accentColor(context), true))
            }
            presetCard.addView(titleRow)
            val preview = object : TextView(context) {
                override fun onDraw(canvas: Canvas) {
                    getPaint().shader = T7NicknameGradient.get(userId, preset.id, width.coerceAtLeast(1), dark)
                    super.onDraw(canvas)
                    getPaint().shader = null
                }
            }.apply {
                text = "Aa"
                textSize = 19f
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                includeFontPadding = false
                setPadding(0, dp(8f), 0, dp(3f))
            }
            presetCard.addView(preview, LinearLayout.LayoutParams(-1, -2))
            presetCard.addView(text(context,
                if (locked) "Откройте T7 Plus, чтобы выбрать этот пресет" else preset.subtitle,
                11f, T7Theme.secondaryTextColor(context), false))
            presetCard.isClickable = true
            presetCard.isFocusable = true
            presetCard.setOnClickListener {
                if (locked) {
                    navigate("plus")
                    return@setOnClickListener
                }
                cosmeticPreferences.edit().putString(profileCosmeticKey("nicknameDesignId"), preset.id).apply()
                T7NicknameGradient.clearCache()
                NotificationCenter.getInstance(currentAccount).postNotificationName(
                    NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_NAME)
                T7PlusApi.syncNicknameDesign(context, currentAccount, preset.id) { result ->
                    if (getParentActivity() != null && result.isFailure) {
                        val errorCode = result.exceptionOrNull()?.message
                        val message = when (errorCode) {
                            "telegram_not_linked" ->
                                "Оформление сохранено локально. Привяжите Telegram в T7 Plus для синхронизации."
                            "plus_required" ->
                                "Для этого пресета нужна активная подписка T7 Plus. Оформление сохранено локально."
                            else ->
                                "Оформление сохранено локально, синхронизация не удалась: " +
                                    (errorCode ?: "ошибка")
                        }
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    }
                }
                screenRoot?.let { buildScreen(context, it) }
            }
        }
        if (!plusActive) {
            val plusCard = card(context, content)
            actionRow(context, plusCard, "T7 Plus", "Откройте все шесть дизайнов ника",
                action = { navigate("plus") })
        }
    }

    private fun renderDesignMessagePreview(context: Context, content: LinearLayout) {
        section(context, content, "ПРЕДПРОСМОТР СООБЩЕНИЯ")
        val preview = card(context, content)
        preview.setPadding(dp(12f), dp(12f), dp(12f), dp(12f))
        val chatHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val avatar = text(context, "Т", 14f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(T7Theme.accentColor(context))
            }
        }
        chatHeader.addView(avatar, LinearLayout.LayoutParams(dp(34f), dp(34f)))
        val identity = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(9f), 0, 0, 0)
        }
        identity.addView(text(context, "Алина", 14f, T7Theme.primaryTextColor(context), true))
        identity.addView(text(context, "была недавно", 11f, T7Theme.secondaryTextColor(context), false))
        chatHeader.addView(identity, LinearLayout.LayoutParams(0, -2, 1f))
        chatHeader.addView(text(context, "онлайн", 10f, T7Theme.accentColor(context), true))
        preview.addView(chatHeader, LinearLayout.LayoutParams(-1, -2))
        val messageArea = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(14f), 0, dp(2f))
        }
        val bubble = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(9f), dp(12f), dp(7f))
            background = GradientDrawable().apply {
                cornerRadius = dp(15f).toFloat()
                setColor(if (preferences.contains("t7_palette_peer_msg")) preferences.getInt("t7_palette_peer_msg", T7Theme.autoColorForCategory(context, "t7_palette_peer_msg")) else T7Theme.autoColorForCategory(context, "t7_palette_peer_msg"))
            }
        }
        bubble.addView(text(context, "Доброе утро! ☀️", 14f, if (preferences.contains("t7_palette_text_peer")) preferences.getInt("t7_palette_text_peer", T7Theme.primaryTextColor(context)) else T7Theme.primaryTextColor(context), true))
        val messageText = text(context, "В Токио сейчас 08:15. Как тебе новая палитра?", 13f, if (preferences.contains("t7_palette_text_peer")) preferences.getInt("t7_palette_text_peer", T7Theme.primaryTextColor(context)) else T7Theme.primaryTextColor(context), false)
        messageText.setPadding(0, dp(3f), 0, dp(4f))
        bubble.addView(messageText)
        bubble.addView(text(context, "08:15  ✓✓", 10f, T7Theme.secondaryTextColor(context), false).apply {
            gravity = Gravity.END
        })
        messageArea.addView(bubble, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.START
            rightMargin = dp(42f)
        })
        val myBubble = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(9f), dp(12f), dp(7f))
            background = GradientDrawable().apply {
                cornerRadius = dp(15f).toFloat()
                setColor(if (preferences.contains("t7_palette_my_msg")) preferences.getInt("t7_palette_my_msg", T7Theme.accentColor(context)) else T7Theme.accentColor(context))
            }
        }
        val myTextColor = if (preferences.contains("t7_palette_text_my")) preferences.getInt("t7_palette_text_my", Color.WHITE) else Color.WHITE
        myBubble.addView(text(context, "Доброе утро! Выглядит отлично ✨", 13f, myTextColor, false))
        myBubble.addView(text(context, "08:16  ✓✓", 10f, if (androidx.core.graphics.ColorUtils.calculateLuminance(myTextColor) > 0.55) 0x99000000.toInt() else 0xCCFFFFFF.toInt(), false).apply {
            gravity = Gravity.END
            setPadding(0, dp(4f), 0, 0)
        })
        messageArea.addView(myBubble, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.END
            topMargin = dp(8f)
            leftMargin = dp(42f)
        })
        if (preferences.getBoolean("fx_snow_enabled", false)) {
            val snowRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(8f), 0, 0)
            }
            val snowCount = (3 + preferences.getInt("fx_snow_intensity", 55).coerceIn(0, 100) / 20).coerceIn(3, 8)
            repeat(snowCount) { index ->
                val flake = text(context, "❄", 13f, T7Theme.accentColor(context), true).apply {
                    alpha = 0.35f
                    translationY = dp(if (index % 2 == 0) -5f else 5f).toFloat()
                }
                snowRow.addView(flake, LinearLayout.LayoutParams(dp(23f), dp(28f)))
                val duration = (1800L * 100L / preferences.getInt("fx_snow_speed", 100).coerceIn(50, 200)).coerceIn(700L, 3600L)
                ValueAnimator.ofFloat(0.25f, 1f, 0.25f).apply {
                    this.duration = duration + index * 110L
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener { flake.alpha = it.animatedValue as Float }
                    start()
                    flake.setTag(this)
                }
            }
            messageArea.addView(snowRow)
        }
        if (preferences.getBoolean("fx_garland_enabled", false)) {
            val bulbs = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(0, dp(5f), 0, dp(2f))
            }
            val colors = when (preferences.getInt("fx_garland_colors", 0)) {
                1 -> listOf(0xFFFFB74D.toInt(), 0xFFFF7043.toInt(), 0xFFFFD54F.toInt())
                2 -> listOf(0xFF80DEEA.toInt(), 0xFF90CAF9.toInt(), 0xFFB39DDB.toInt())
                3 -> listOf(0xFFFF5252.toInt(), 0xFF69F0AE.toInt(), 0xFF40C4FF.toInt(), 0xFFFFD740.toInt())
                else -> listOf(T7Theme.accentColor(context), 0xFFFFC857.toInt(), 0xFF67D5B5.toInt())
            }
            repeat(9) { index ->
                val bulb = View(context).apply {
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(colors[index % colors.size])
                    }
                    alpha = 0.55f
                }
                bulbs.addView(bulb, LinearLayout.LayoutParams(dp(8f), dp(8f)).apply {
                    marginStart = dp(5f); marginEnd = dp(5f)
                })
                val mode = preferences.getInt("fx_garland_animation", 0)
                if (mode != 3) {
                    ValueAnimator.ofFloat(0.35f, 1f, 0.35f).apply {
                        duration = if (mode == 1) 520L else if (mode == 2) 900L else 1500L
                        startDelay = if (mode == 2) index * 90L else index * 65L
                        repeatCount = ValueAnimator.INFINITE
                        interpolator = LinearInterpolator()
                        addUpdateListener { bulb.alpha = it.animatedValue as Float }
                        start()
                        bulb.setTag(this)
                    }
                } else bulb.alpha = 0.9f
            }
            messageArea.addView(bulbs)
        }
        preview.addView(messageArea, LinearLayout.LayoutParams(-1, -2))
        content.addView(text(context, "Пример обновляется при повторном построении экрана после выбора цвета или эффекта.", 11f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(dp(2f), dp(5f), dp(2f), dp(10f))
        })
    }

    private fun renderSeasonalEffects(context: Context, content: LinearLayout) {
        content.addView(text(context, "Эффекты", 22f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Снег и новогодняя гирлянда поверх списка чатов и переписки.", 12f, T7Theme.secondaryTextColor(context), false).apply { setPadding(0, dp(4f), 0, dp(14f)) })
        section(context, content, "СНЕГ")
        val snow = card(context, content)
        switchRow(context, snow, "Показывать снег", "Лёгкие частицы поверх интерфейса", preferences.getBoolean("fx_snow_enabled", false)) {
            preferences.edit().putBoolean("fx_snow_enabled", it).apply(); T7SeasonalEffects.refresh(context); screenRoot?.let { root -> buildScreen(context, root) }
        }
        switchRow(context, snow, "Снег на чатах", "Показывать частицы внутри переписки", preferences.getBoolean("fx_snow_chats", true)) {
            preferences.edit().putBoolean("fx_snow_chats", it).apply(); T7SeasonalEffects.refresh(context); screenRoot?.let { root -> buildScreen(context, root) }
        }
        effectSegments(context, snow, "FPS снега", listOf("30", "60", "90", "120", "144"), listOf(30,60,90,120,144).indexOf(preferences.getInt("fx_snow_fps",60)).coerceAtLeast(0), "fx_snow_fps", listOf(30,60,90,120,144))
        effectSlider(context, snow, "Скорость снега", "0,5× – 2×", "fx_snow_speed", 50, 200, 100, true)
        effectSlider(context, snow, "Размер снежинок", "0,5× – 2×", "fx_snow_size", 50, 200, 100, true)
        effectSlider(context, snow, "Интенсивность снега", "0 – 100", "fx_snow_intensity", 0, 100, 55, false)
        section(context, content, "ГИРЛЯНДА")
        val garland = card(context, content)
        switchRow(context, garland, "Показывать гирлянду", "Лампочки вдоль верхнего края экрана", preferences.getBoolean("fx_garland_enabled", false)) {
            preferences.edit().putBoolean("fx_garland_enabled", it).apply(); T7SeasonalEffects.refresh(context); screenRoot?.let { root -> buildScreen(context, root) }
        }
        effectSegments(context, garland, "Цвета лампочек", listOf("Динамика", "Тёплая", "Холодная", "Разноцветная"), preferences.getInt("fx_garland_colors",0), "fx_garland_colors", listOf(0,1,2,3))
        effectSegments(context, garland, "Анимация гирлянды", listOf("Дыхание", "Мигание", "Волна", "Статичная"), preferences.getInt("fx_garland_animation",0), "fx_garland_animation", listOf(0,1,2,3))
    }
    private fun effectSegments(context: Context, parent: LinearLayout, title: String, labels: List<String>, selected: Int, key: String, values: List<Int>) {
        val row = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8f), 0, dp(8f)) }
        row.addView(text(context, title, 13f, T7Theme.primaryTextColor(context), true))
        row.addView(T7SegmentedControl(context, labels, selected.coerceIn(labels.indices)) { index ->
            preferences.edit().putInt(key, values[index]).apply(); T7SeasonalEffects.refresh(context); screenRoot?.let { root -> buildScreen(context, root) }
        }, LinearLayout.LayoutParams(-1, dp(38f)))
        parent.addView(row)
    }
    private fun effectSlider(context: Context, parent: LinearLayout, title: String, range: String, key: String, min: Int, max: Int, default: Int, multiplier: Boolean) {
        val row = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8f), 0, dp(8f)) }
        val value = text(context, "", 12f, T7Theme.secondaryTextColor(context), false)
        fun display(v: Int): String = if (multiplier) String.format(java.util.Locale.US, "%.1f×", v / 100f) else v.toString()
        val current = preferences.getInt(key, default).coerceIn(min, max)
        row.addView(text(context, title, 13f, T7Theme.primaryTextColor(context), true))
        row.addView(value)
        value.text = range + " · " + display(current)
        row.addView(SeekBar(context).apply {
            this.max = max - min
            progress = current - min
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        val v = min + progress
                        value.text = range + " · " + display(v)
                        preferences.edit().putInt(key, v).apply(); T7SeasonalEffects.refresh(context)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) { screenRoot?.let { root -> buildScreen(context, root) } }
            })
        }, LinearLayout.LayoutParams(-1, dp(38f)))
        parent.addView(row)
    }

    private fun renderColorPills(context: Context, parent: LinearLayout, options: List<Pair<String, Int>>, preferenceKey: String, fallbackColor: Int) {
        val hasSelection = preferences.getInt(preferenceKey, 0) != 0
        val selected = if (hasSelection) preferences.getInt(preferenceKey, 0) else fallbackColor
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, dp(2f), 0, dp(4f))
        }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val auto = TextView(context).apply {
            text = "Авто"
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(if (!hasSelection) T7Theme.onAccentColor(context) else T7Theme.primaryTextColor(context))
            setPadding(dp(13f), dp(7f), dp(13f), dp(7f))
            background = T7DesignSystem.interactive(context, T7DesignSystem.rounded(
                context,
                if (!hasSelection) T7Theme.accentColor(context) else T7Theme.surfaceColor(context),
                T7DesignSystem.Shape.pill,
                T7Theme.strokeColor(context)
            ))
            isClickable = true
            isFocusable = true
            contentDescription = "Автоматический цвет из активной темы"
            setOnClickListener {
                T7DesignSystem.animatePress(this) {
                    preferences.edit().remove(preferenceKey).apply()
                    T7Theme.apply(context, preferenceKey == "t7_bg_color")
                    screenRoot?.let { buildScreen(context, it) }
                }
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            }
        }
        row.addView(auto, LinearLayout.LayoutParams(-2, dp(38f)).apply { marginEnd = dp(7f) })
        options.forEachIndexed { index, pair ->
            val label = pair.first
            val color = pair.second
            val chosen = hasSelection && selected == color
            val chip = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11f), dp(8f), dp(13f), dp(8f))
                background = T7DesignSystem.rounded(context,
                    if (chosen) T7Theme.accentPressedColor(context) else T7Theme.surfaceColor(context),
                    999f, if (chosen) T7Theme.accentColor(context) else T7Theme.strokeColor(context))
                isClickable = true
                isFocusable = true
                contentDescription = label + ", " + (if (chosen) "выбран" else "выбрать")
                setOnClickListener {
                    T7DesignSystem.animatePress(this) {
                        preferences.edit().putInt(preferenceKey, color).apply()
                        T7Theme.apply(context, preferenceKey == "t7_bg_color")
                        screenRoot?.let { buildScreen(context, it) }
                    }
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            chip.addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(1f), if (color == Color.WHITE) 0xFF777777.toInt() else 0x55808080)
                }
            }, LinearLayout.LayoutParams(dp(14f), dp(14f)))
            chip.addView(text(context, label, 11f, T7Theme.primaryTextColor(context), chosen).apply {
                setPadding(dp(6f), 0, 0, 0)
            })
            row.addView(chip, LinearLayout.LayoutParams(-2, dp(38f)).apply {
                if (index > 0) marginStart = dp(7f)
            })
        }
        scroll.addView(row)
        parent.addView(scroll, LinearLayout.LayoutParams(-1, dp(44f)))
    }

    private fun renderPaletteSwatches(context: Context, parent: LinearLayout, preferenceKey: String, swatches: List<Pair<String, Int>>) {
        val hasSelection = preferences.contains(preferenceKey)
        val selected = preferences.getInt(preferenceKey, 0)
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            setPadding(0, 0, 0, dp(8f))
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val auto = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(dp(10f), 0, dp(12f), 0)
            background = T7DesignSystem.interactive(context, T7DesignSystem.rounded(
                context,
                if (!hasSelection) T7Theme.accentColor(context) else T7Theme.surfaceColor(context),
                T7DesignSystem.Shape.pill,
                T7Theme.strokeColor(context)
            ))
            isClickable = true
            isFocusable = true
            contentDescription = "Автоматический цвет из активной темы"
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(T7Theme.autoColorForCategory(context, preferenceKey))
                    setStroke(dp(1f), 0x66777777)
                }
            }, LinearLayout.LayoutParams(dp(14f), dp(14f)).apply { marginEnd = dp(6f) })
            addView(text(context, "Авто", 11f,
                if (!hasSelection) T7Theme.onAccentColor(context) else T7Theme.primaryTextColor(context), true))
            setOnClickListener {
                T7DesignSystem.animatePress(this) {
                    preferences.edit().remove(preferenceKey).apply()
                    T7Theme.apply(context, preferenceKey == "t7_palette_chat_bg" || preferenceKey == "t7_palette_app_bg")
                    screenRoot?.let { buildScreen(context, it) }
                }
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            }
        }
        row.addView(auto, LinearLayout.LayoutParams(-2, dp(36f)).apply { marginEnd = dp(9f) })
        swatches.forEach { pair ->
            val label = pair.first
            val color = pair.second
            val chosen = hasSelection && selected == color
            val dot = TextView(context).apply {
                contentDescription = label + (if (chosen) ", выбран" else "")
                gravity = Gravity.CENTER
                text = if (chosen) "✓" else ""
                textSize = 11f
                setTextColor(if (androidx.core.graphics.ColorUtils.calculateLuminance(color) > 0.55) Color.BLACK else Color.WHITE)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(dp(if (chosen) 3f else 1f), if (chosen) T7Theme.accentColor(context) else 0x66777777)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    T7DesignSystem.animatePress(this) {
                        preferences.edit().putInt(preferenceKey, color).apply()
                        T7Theme.apply(context, preferenceKey == "t7_palette_chat_bg" || preferenceKey == "t7_palette_app_bg")
                        screenRoot?.let { buildScreen(context, it) }
                    }
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            row.addView(dot, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginEnd = dp(9f) })
        }
        scroll.addView(row)
        parent.addView(scroll, LinearLayout.LayoutParams(-1, dp(44f)))
    }

    private fun renderDesignStyleOptions(context: Context, content: LinearLayout) {
        section(context, content, "КОМПОНЕНТЫ TELEGRAM")
        val components = card(context, content)
        val m3Enabled = newLoadingStyle && newSliderStyle && newSwitchStyle
        switchRow(context, components, "Material 3 в компонентах Telegram",
            "Новые стили загрузки, ползунков и переключателей", m3Enabled) { enabled ->
            newLoadingStyle = enabled
            newSliderStyle = enabled
            newSwitchStyle = enabled
            preferences.edit().putBoolean("style_m3_windows", enabled).apply()
            T7Theme.apply(context)
            parentLayout?.rebuildFragments(0)
        }

        section(context, content, "СТЕКЛО И ПОВЕРХНОСТИ")
        val surfaces = card(context, content)
        switchRow(context, surfaces, "Стеклянные карточки", "Blur, tint и rim на карточках настроек T7", preferences.getBoolean("style_glass_cards", true)) { enabled ->
            preferences.edit().putBoolean("style_glass_cards", enabled).apply()
            T7Theme.apply(context)
            screenRoot?.let { buildScreen(context, it) }
        }
        switchRow(context, surfaces, "Стекло в меню T7", "Стеклянные поверхности в собственных диалогах и меню мода", preferences.getBoolean("style_glass_menu", true)) { enabled ->
            preferences.edit().putBoolean("style_glass_menu", enabled).apply()
            T7Theme.apply(context)
            screenRoot?.let { buildScreen(context, it) }
        }

        section(context, content, "УПРАВЛЕНИЕ")
        val controls = card(context, content)
        switchRow(context, controls, "Сегменты Material 3", "Скользящий акцентный индикатор и pill-геометрия", preferences.getBoolean("style_m3_segments", true)) { enabled ->
            preferences.edit().putBoolean("style_m3_segments", enabled).apply()
            screenRoot?.let { buildScreen(context, it) }
        }
        switchRow(context, controls, "Секунды везде", "Показывать время в формате 12:34:56", formatTimeWithSeconds) { enabled ->
            formatTimeWithSeconds = enabled
            preferences.edit().putBoolean("style_seconds", enabled).apply()
            LocaleController.getInstance().recreateFormatters()
            parentLayout?.rebuildFragments(0)
            screenRoot?.let { buildScreen(context, it) }
        }

        section(context, content, "ДРУГИЕ ВОЗМОЖНОСТИ")
        val deferred = card(context, content)
        deferred.addView(text(context, "Отложено, без фальшивых переключателей", 14f, T7Theme.primaryTextColor(context), true).apply {
            setPadding(0, dp(8f), 0, dp(6f))
        })
        deferred.addView(text(context,
            "Системная тема и Material You требуют отдельной синхронизации с Android night mode и dynamic colors. Позиция уведомлений, размер системной панели, кнопки вместо слайдера и даты в профилях пока не имеют безопасного общего обработчика. Загрузка TTF/OTF/TTC и переход к нативному каталогу тем Telegram требуют отдельного файлового/навигационного потока.",
            12f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, 0, 0, dp(10f))
        })
    }

    private fun renderInterfaceStyles(context: Context, content: LinearLayout) {
        content.addView(text(context, "Выбери визуальный язык T7", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Стиль меняет поверхности, карточки и панели настроек. Цветовая тема остаётся отдельной настройкой.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(6f), 0, dp(18f))
        })
        val selected = T7DesignSystem.selectedStyle(context)
        val styles = listOf(
            Triple(T7DesignSystem.STYLE_LIQUID_GLASS, "Liquid Glass", "Полупрозрачные слои, блики и мягкие контуры"),
            Triple(T7DesignSystem.STYLE_MATERIAL, "Material 3 Expressive", "Пузыри, тональные поверхности и выразительные акценты"),
            Triple(T7DesignSystem.STYLE_MINIMAL, "Минимализм", "Спокойные плоские панели без лишних эффектов")
        )
        styles.forEach { (style, title, subtitle) ->
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16f), dp(15f), dp(16f), dp(15f))
                background = T7DesignSystem.glassCard(context, elevated = style == selected, styleOverride = style)
                isClickable = true
                isFocusable = true
                elevation = dp(if (style == selected) 4f else 1f).toFloat()
                val sample = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
                    background = when (style) {
                        T7DesignSystem.STYLE_LIQUID_GLASS -> T7DesignSystem.glassCard(context, elevated = true, styleOverride = style)
                        T7DesignSystem.STYLE_MATERIAL -> T7DesignSystem.rounded(context, T7DesignSystem.elevatedSurface(context), 18f)
                        else -> T7DesignSystem.rounded(context, Color.TRANSPARENT, 4f)
                    }
                    elevation = if (style == T7DesignSystem.STYLE_LIQUID_GLASS) dp(3f).toFloat() else 0f
                }
                val messagePreview = text(context, "Сообщение", 11f, T7Theme.primaryTextColor(context), true).apply {
                    setPadding(dp(9f), dp(6f), dp(9f), dp(6f))
                    background = when (style) {
                        T7DesignSystem.STYLE_LIQUID_GLASS -> T7DesignSystem.rounded(context, Color.argb(0x42, Color.red(T7Theme.accentColor(context)), Color.green(T7Theme.accentColor(context)), Color.blue(T7Theme.accentColor(context))), 13f)
                        T7DesignSystem.STYLE_MATERIAL -> T7DesignSystem.rounded(context, T7DesignSystem.elevatedSurface(context), 13f)
                        else -> T7DesignSystem.rounded(context, Color.TRANSPARENT, 0f)
                    }
                }
                val sendPreview = text(context, "Отправить", 10f,
                    if (style == T7DesignSystem.STYLE_MATERIAL) T7Theme.onAccentColor(context) else T7DesignSystem.accent(context), true).apply {
                    setPadding(dp(9f), dp(6f), dp(9f), dp(6f))
                    background = when (style) {
                        T7DesignSystem.STYLE_LIQUID_GLASS -> T7DesignSystem.rounded(context, Color.argb(0x55, Color.red(T7Theme.accentColor(context)), Color.green(T7Theme.accentColor(context)), Color.blue(T7Theme.accentColor(context))), 12f)
                        T7DesignSystem.STYLE_MATERIAL -> T7DesignSystem.rounded(context, T7Theme.accentColor(context), 12f)
                        else -> T7DesignSystem.rounded(context, Color.TRANSPARENT, 0f)
                    }
                }
                sample.addView(messagePreview, LinearLayout.LayoutParams(0, -2, 1f))
                sample.addView(sendPreview)
                addView(sample, LinearLayout.LayoutParams(-1, dp(42f)).apply { bottomMargin = dp(10f) })
                addView(text(context, if (style == selected) "$title  ✓" else title, 16f,
                    if (style == selected) T7DesignSystem.accent(context) else T7Theme.primaryTextColor(context), true))
                addView(text(context, subtitle, 12f, T7Theme.secondaryTextColor(context), false).apply {
                    setPadding(0, dp(5f), 0, 0)
                })
                setOnClickListener {
                    T7DesignSystem.animatePress(this) {
                        preferences.edit().putString(T7DesignSystem.STYLE_KEY, style).apply()
                        T7Theme.apply(context)
                        screenRoot?.let { root -> buildScreen(context, root) }
                    }
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            content.addView(tile, LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(12f)
            })
        }
    }


    /**
     * Profile Studio only lists artwork shipped in T7's own asset folders.
     * No generated placeholder frames/banners: the catalog must reflect real user assets.
     */
    private fun cosmeticAssets(context: Context, folder: String): List<String> =
        context.assets.list(folder)?.filter {
            val lower = it.lowercase()
            lower.endsWith(".png") || lower.endsWith(".webp") ||
                lower.endsWith(".jpg") || lower.endsWith(".jpeg")
        }?.sortedBy { it.lowercase() } ?: emptyList()

    private fun cosmeticPreview(context: Context, folder: String, file: String, widthDp: Float, heightDp: Float): ImageView {
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = file.substringBeforeLast('.')
        }
        try {
            val path = "$folder/$file"
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open(path).use { BitmapFactory.decodeStream(it, null, bounds) }
            val target = dp(maxOf(widthDp, heightDp))
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) {
                sample *= 2
            }
            val options = BitmapFactory.Options().apply { inSampleSize = sample.coerceAtLeast(1) }
            context.assets.open(path).use { stream ->
                image.setImageBitmap(BitmapFactory.decodeStream(stream, null, options))
            }
        } catch (_: Exception) {
            image.setImageDrawable(null)
        }
        return image
    }

    private fun requestRemoteCosmetics() {
        if (cosmeticsLoading) return
        // BaseFragment.context is nullable and can become null while a catalog request
        // is in flight (for example, when the user leaves T7 Settings). Keep the
        // Activity only for this request and never dereference the fragment context
        // from the asynchronous callback.
        val activityContext = getParentActivity() ?: return
        if (screenRoot == null) return
        val now = System.currentTimeMillis()
        if (remoteCosmetics != null && now - lastCosmeticRefreshAt < 120_000L) return
        cosmeticsLoading = true
        lastCosmeticRefreshAt = now
        T7AssetsApi.loadCatalog(activityContext, { result ->
            AndroidUtilities.runOnUIThread {
                cosmeticsLoading = false
                // Ignore stale callbacks after the fragment has been detached or its
                // host Activity has gone away. The cached result is still safe to keep.
                if (getParentActivity() !== activityContext || screenRoot == null) return@runOnUIThread
                val previous = remoteCosmetics
                var shouldRebuild = false
                result.onSuccess {
                    remoteCosmetics = it
                    cosmeticsError = T7AssetsApi.lastCatalogWarning
                    shouldRebuild = previous != it || cosmeticsError != null
                }.onFailure {
                    cosmeticsError = it.message ?: "Не удалось загрузить каталог"
                    shouldRebuild = true
                }
                // Cached data remains visible during a source outage; rebuild to show
                // the warning and retry action instead of silently hiding the failure.
                if (shouldRebuild) screenRoot?.let { root -> buildScreen(activityContext, root) }
            }
        }, notifyRefresh = true)
    }

    private fun clearLegacyT7PlusData(context: Context) {
        val settings = context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
        if (settings.getBoolean("t7_plus_legacy_data_cleared", false)) return
        context.getSharedPreferences("t7_plus", Context.MODE_PRIVATE).edit().clear().commit()
        try {
            java.security.KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("t7_plus_session_v1")
            }
        } catch (_: Exception) {
        }
        settings.edit().putBoolean("t7_plus_legacy_data_cleared", true).apply()
    }

    private fun openCustomBannerPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/png", "image/jpeg", "image/webp", "image/gif"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_CUSTOM_BANNER)
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResultFragment(requestCode, resultCode, data)
        if (requestCode == REQUEST_INTERFACE_FONT) {
            if (resultCode == -1) {
                val uri = data?.data
                if (uri != null) importInterfaceFont(uri)
            }
            return
        }
        if (requestCode != REQUEST_CUSTOM_BANNER || resultCode != -1) return
        val resultData = data ?: return
        val uri = resultData.data ?: return
        val extension = uri.lastPathSegment?.substringAfterLast('.', "")?.lowercase().orEmpty()
        val mime = context.contentResolver.getType(uri)?.lowercase()
            ?.takeIf { it.isNotBlank() }
            ?: android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)?.lowercase().orEmpty()
        if (mime !in setOf("image/png", "image/jpeg", "image/webp", "image/gif")) {
            BulletinFactory.of(this).createSimpleBulletin(
                R.raw.error, "Поддерживаются PNG, JPEG, WebP и GIF"
            ).show()
            return
        }
        if (mime == "image/gif") {
            T7PlusApi.refreshStatus(context, currentAccount) { status ->
                if (status.getOrNull()?.active == true) {
                    saveAndUploadCustomBanner(uri, resultData.flags, mime)
                } else {
                    BulletinFactory.of(this).createSimpleBulletin(
                        R.raw.error, "Анимированные GIF-баннеры доступны только с активной подпиской T7 Plus"
                    ).show()
                }
            }
            return
        }
        saveAndUploadCustomBanner(uri, resultData.flags, mime)
    }

    private fun saveAndUploadCustomBanner(uri: Uri, resultFlags: Int, mime: String) {
        val tag = "T7Banner"
        android.util.Log.i(tag, "picker save start account=$currentAccount uri=$uri resultFlags=$resultFlags mime=$mime")
        var persistable = false
        try {
            val granted = resultFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(uri, granted)
            persistable = true
            android.util.Log.i(tag, "takePersistableUriPermission success grantedFlags=$granted")
        } catch (error: Exception) {
            android.util.Log.w(tag, "takePersistableUriPermission fail: ${error.javaClass.simpleName}: ${error.message}")
        }
        val readable = try {
            context.contentResolver.openInputStream(uri)?.use { it.read() >= -1 } ?: false
        } catch (error: Exception) {
            android.util.Log.w(tag, "picker immediate openInputStream fail: ${error.javaClass.simpleName}: ${error.message}")
            false
        }
        android.util.Log.i(tag, "picker URI readable immediately=$readable persistable=$persistable")
        cosmeticPreferences.edit()
            .putString(profileCosmeticKey("custom_banner_uri"), uri.toString())
            .remove(profileCosmeticKey("banner_asset"))
            .apply()
        android.util.Log.i(tag, "picker URI saved key=${profileCosmeticKey("custom_banner_uri")}")
        T7PlusApi.uploadCustomBanner(context, currentAccount, uri) { result ->
            result.onSuccess { publicUrl ->
                android.util.Log.i(tag, "picker upload success public_url=$publicUrl")
                BulletinFactory.of(this).createSimpleBulletin(
                    R.raw.ic_download, if (mime == "image/gif")
                        "GIF-баннер T7 Plus опубликован и виден другим пользователям"
                    else "Баннер опубликован и будет виден другим пользователям"
                ).show()
            }.onFailure { error ->
                android.util.Log.e(tag, "picker upload failed: ${error.javaClass.simpleName}: ${error.message}", error)
                BulletinFactory.of(this).createSimpleBulletin(
                    R.raw.error, "Не удалось опубликовать баннер: ${error.message ?: "ошибка публикации"}"
                ).show()
            }
        }
        screenRoot?.let { buildScreen(context, it) }
    }

    private fun publishProfileCosmetics(framePath: String?, bannerPath: String?, clearCustomBanner: Boolean = false) {
        T7PlusApi.syncProfileCosmetics(
            context, currentAccount, framePath, bannerPath, clearCustomBanner = clearCustomBanner
        ) { result ->
            result.onFailure { error ->
                AndroidUtilities.runOnUIThread {
                    BulletinFactory.of(this).createSimpleBulletin(
                        R.raw.error,
                        "Косметика сохранена локально, но не опубликована: ${error.message ?: "ошибка связи с T7 Plus"}"
                    ).show()
                }
            }
        }
    }

    private fun renderStudio(context: Context, content: LinearLayout) {
        val assetUpdates = context.getSharedPreferences("t7_asset_cache", Context.MODE_PRIVATE)
        if (assetUpdates.getBoolean("catalog_has_updates", false)) {
            val newFrames = assetUpdates.getInt("catalog_new_frames", 0)
            val newBanners = assetUpdates.getInt("catalog_new_banners", 0)
            val updateLines = ArrayList<String>()
            if (newFrames > 0) updateLines.add("Новые рамки: $newFrames")
            if (newBanners > 0) updateLines.add("Новые баннеры: $newBanners")
            if (updateLines.isNotEmpty()) {
                BulletinFactory.of(this)
                    .createSimpleBulletin(
                        R.raw.ic_download,
                        "Новые предметы T7 · " + updateLines.joinToString(" · ")
                    )
                    .show()
            }
            assetUpdates.edit()
                .putBoolean("catalog_has_updates", false)
                .remove("catalog_new_frames")
                .remove("catalog_new_banners")
                .apply()
        }
        content.addView(text(context, "T7 Profile Studio", 24f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Две отдельные коллекции: рамки профиля и анимированные баннеры.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(4f), 0, dp(10f))
        })
        val catalog = remoteCosmetics
        if (catalog == null) {
            val state = card(context, content)
            val message = when {
                cosmeticsLoading -> "Загружаем каталог T7…"
                cosmeticsError != null -> "Каталог пока недоступен: $cosmeticsError"
                else -> "Подключаемся к хранилищу T7…"
            }
            state.addView(text(context, message, 13f, T7Theme.secondaryTextColor(context), false).apply {
                setPadding(dp(4f), dp(14f), dp(4f), dp(14f))
            })
            if (cosmeticsError != null) actionRow(context, state, "Повторить", "Обновить каталог ресурсов", action = {
                remoteCosmetics = null
                cosmeticsError = null
                requestRemoteCosmetics()
            })
            if (!cosmeticsLoading && cosmeticsError == null) requestRemoteCosmetics()
            return
        }
        val framesCount = catalog.count { it.category == "frames" }
        val bannersCount = catalog.count { it.category == "banners" }
        section(context, content, "КОЛЛЕКЦИИ T7")

        val collections = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
        }

        fun collectionTile(title: String, subtitle: String, count: Int, symbol: String, page: String): LinearLayout {
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(13f), dp(14f), dp(13f), dp(14f))
                background = T7DesignSystem.glassCard(context, elevated = true)
                elevation = dp(3f).toFloat()
                isClickable = true
                isFocusable = true
                minimumHeight = dp(150f)
                addView(text(context, symbol, 25f, T7Theme.accentColor(context), true))
                addView(text(context, title, 16f, T7Theme.primaryTextColor(context), true).apply {
                    setPadding(0, dp(9f), 0, dp(3f))
                })
                addView(text(context, subtitle, 11f, T7Theme.secondaryTextColor(context), false).apply {
                    maxLines = 2
                })
                addView(text(context, "$count предметов", 11f, T7Theme.accentAt(0), true).apply {
                    setPadding(0, dp(12f), 0, 0)
                })
                setOnClickListener { navigate(page) }
            }
        }

        collections.addView(
            collectionTile("Рамки", "Оформление вокруг фото профиля", framesCount, "◈", "frames"),
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(5f) }
        )
        collections.addView(
            collectionTile("Баннеры", "Анимированные обложки профиля", bannersCount, "▧", "banners"),
            LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(5f) }
        )
        content.addView(collections, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10f)
        })
        content.addView(text(context, "Каталог сохраняется на устройстве. Повторное открытие использует локальный кэш, а обновления проверяются отдельно. Сетка переиспользует карточки и загружает только видимые превью.", 12f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(dp(3f), dp(12f), dp(3f), 0)
        })
    }

    private fun renderVirtualCosmeticLibrary(context: Context, root: LinearLayout, page: String) {
        if (page == "frames" && System.currentTimeMillis() - lastFramesPlusRefreshAt > 60_000L) {
            lastFramesPlusRefreshAt = System.currentTimeMillis()
            T7PlusApi.refreshStatus(context, currentAccount) { result ->
                result.onSuccess { framesPlusActiveOverride = it.active }
                if (result.isSuccess && currentPage == page) {
                    screenRoot?.let { buildScreen(context, it) }
                }
            }
        }
        val category = if (page == "frames") "frames" else "banners"
        val catalog = remoteCosmetics
        if (catalog == null) {
            val stateMessage = when {
                cosmeticsLoading -> "Загружаем каталог T7…"
                cosmeticsError != null -> "Не удалось загрузить каталог"
                else -> "Подключаемся к каталогу T7…"
            }
            val state = text(context, stateMessage, 13f, T7Theme.secondaryTextColor(context), false)
            state.gravity = Gravity.CENTER
            state.setPadding(dp(20f), dp(12f), dp(20f), dp(12f))
            root.addView(state, LinearLayout.LayoutParams(-1, 0, 1f))
            if (!cosmeticsLoading && cosmeticsError == null) requestRemoteCosmetics()
            if (cosmeticsError != null) {
                val retry = card(context, root)
                actionRow(context, retry, "Повторить загрузку", cosmeticsError ?: "Каталог недоступен", action = {
                    cosmeticsError = null
                    requestRemoteCosmetics()
                })
            }
            return
        }

        val categoryAssets = catalog.filter { it.category == category }
        // Frames come from Yandex Keep-v5. The banner collection is intentionally
        // local-only: users add their own media and no Vercel banner is requested.
        val allAssets = if (category == "frames") {
            categoryAssets.filter { it.source == "keep-v5" }
        } else emptyList()
        val selectedKey = if (category == "frames") "frame_asset" else "banner_asset"
        val selectedPath = cosmeticPreferences.getString(profileCosmeticKey(selectedKey), null)
        val animatedCount = allAssets.count { it.isAnimated }
        val staticCount = allAssets.size - animatedCount
        val animationFilter = cosmeticAnimationFilters[category] ?: 0
        val tierFilter = cosmeticTierFilters[category] ?: 0
        val assets = allAssets.filter { asset ->
            val matchesAnimation = when (animationFilter) {
                1 -> asset.isAnimated
                2 -> !asset.isAnimated
                else -> true
            }
            val matchesTier = if (category != "frames") true else when (tierFilter) {
                1 -> asset.tier.equals("free", ignoreCase = true)
                2 -> asset.tier.equals("plus", ignoreCase = true)
                3 -> asset.tier.equals("legendary", ignoreCase = true)
                4 -> asset.heroOk
                else -> true
            }
            matchesAnimation && matchesTier
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(8f), dp(18f), dp(8f))
        }
        val collectionTitle = if (category == "frames") "Keep-v5" else "Коллекция баннеров"
        header.addView(text(context, collectionTitle, 18f, T7Theme.primaryTextColor(context), true))
        header.addView(text(
            context,
            "${allAssets.size} предметов · $animatedCount анимированных · $staticCount статичных",
            12f, T7Theme.secondaryTextColor(context), false
        ).apply {
            setPadding(0, dp(5f), 0, dp(9f))
        })
        val reset = card(context, header)
        if (category == "banners") {
            actionRow(context, reset, "Добавить свой баннер", "Статичный PNG; анимированный GIF доступен с T7 Plus", action = { openCustomBannerPicker() })
            if (!cosmeticPreferences.getString(profileCosmeticKey("custom_banner_uri"), null).isNullOrBlank()) {
                actionRow(context, reset, "Убрать свой баннер", "Удалить собственный баннер с устройства и из публичного профиля", danger = true, action = {
                    cosmeticPreferences.edit().remove(profileCosmeticKey("custom_banner_uri")).apply()
                    val framePath = cosmeticPreferences.getString(profileCosmeticKey("frame_asset"), null)
                    val bannerPath = cosmeticPreferences.getString(profileCosmeticKey("banner_asset"), null)
                    publishProfileCosmetics(framePath, bannerPath, clearCustomBanner = true)
                    screenRoot?.let { buildScreen(context, it) }
                })
            }
        }
        actionRow(context, reset, "Снять выбор", "Убрать оформление этого раздела из профиля",
            danger = true, action = {
                cosmeticPreferences.edit().remove(profileCosmeticKey(selectedKey)).apply()
                if (category == "frames") {
                    com.exteragram.messenger.preferences.T7AvatarFrameRenderer.invalidateUser(
                        UserConfig.getInstance(currentAccount).clientUserId
                    )
                }
                if (category == "banners") {
                    cosmeticPreferences.edit()
                        .remove(profileCosmeticKey("custom_banner_uri"))
                        .remove(profileCosmeticKey("banner_scale"))
                        .remove(profileCosmeticKey("banner_x"))
                        .remove(profileCosmeticKey("banner_y"))
                        .apply()
                    val framePath = cosmeticPreferences.getString(profileCosmeticKey("frame_asset"), null)
                    val bannerPath = cosmeticPreferences.getString(profileCosmeticKey("banner_asset"), null)
                    T7PlusApi.syncProfileCosmetics(
                        context, currentAccount, framePath, bannerPath, clearCustomBanner = true
                    )
                }
                screenRoot?.let { buildScreen(context, it) }
            })
        root.addView(header, LinearLayout.LayoutParams(-1, -2))

        if (!T7AssetsApi.lastCatalogWarning.isNullOrBlank()) {
            val warning = card(context, root)
            warning.addView(text(
                context,
                T7AssetsApi.lastCatalogWarning ?: "",
                12f,
                T7Theme.secondaryTextColor(context),
                false
            ).apply { setPadding(dp(4f), dp(7f), dp(4f), dp(7f)) })
            actionRow(context, warning, "Повторить подключение", "Проверить каталог Yandex Keep-v5", action = {
                lastCosmeticRefreshAt = 0L
                cosmeticsError = null
                requestRemoteCosmetics()
            })
        }

        val animationTabs = T7SegmentedControl(
            context, listOf("Все", "Анимированные", "Статичные"), animationFilter
        ) { index ->
            cosmeticAnimationFilters[category] = index
            screenRoot?.let { buildScreen(context, it) }
        }
        root.addView(animationTabs, LinearLayout.LayoutParams(-1, dp(42f)).apply {
            leftMargin = dp(18f); rightMargin = dp(18f); bottomMargin = dp(8f)
        })
        if (category == "frames") {
            val tierTabs = T7SegmentedControl(
                context, listOf("Все", "Free", "Plus", "Legendary", "Hero OK"), tierFilter
            ) { index ->
                cosmeticTierFilters[category] = index
                screenRoot?.let { buildScreen(context, it) }
            }
            root.addView(tierTabs, LinearLayout.LayoutParams(-1, dp(42f)).apply {
                leftMargin = dp(18f); rightMargin = dp(18f); bottomMargin = dp(8f)
            })
        }

        if (assets.isEmpty()) {
            val empty = card(context, root)
            empty.addView(text(
                context,
                if (category == "frames") "Рамки пока не опубликованы." else "Баннеры пока не опубликованы.",
                14f,
                T7Theme.secondaryTextColor(context),
                false
            ).apply {
                setPadding(dp(4f), dp(18f), dp(4f), dp(18f))
                gravity = Gravity.CENTER
            })
            return
        }

        val grid = T7CosmeticGridView(
            context, category, assets, selectedPath,
            framesPlusActiveOverride ?: T7PlusEntitlement.isActive(context, currentAccount),
            { navigate("plus") }
        ) { asset ->
            val current = cosmeticPreferences.getString(profileCosmeticKey(selectedKey), null)
            val next = if (current == asset.path) null else asset.path
            cosmeticPreferences.edit().putString(profileCosmeticKey(selectedKey), next).apply()
            if (category == "frames") {
                com.exteragram.messenger.preferences.T7AvatarFrameRenderer.invalidateUser(
                    UserConfig.getInstance(currentAccount).clientUserId
                )
            }
            if (category == "banners" && next != null) cosmeticPreferences.edit().remove(profileCosmeticKey("custom_banner_uri")).apply()
            val framePath = cosmeticPreferences.getString(profileCosmeticKey("frame_asset"), null)
            val bannerPath = cosmeticPreferences.getString(profileCosmeticKey("banner_asset"), null)
            publishProfileCosmetics(framePath, bannerPath, clearCustomBanner = category == "banners")
            gridSelectionUpdate(root, next)
        }
        grid.setOnTouchListener { _, event ->
            swipeBackDetector?.onTouchEvent(event)
            false
        }
        root.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun gridSelectionUpdate(root: LinearLayout, selectedPath: String?) {
        val grid = (0 until root.childCount).mapNotNull { root.getChildAt(it) as? T7CosmeticGridView }.firstOrNull()
        grid?.setSelectedPath(selectedPath)
    }

    private fun renderCosmeticLibrary(context: Context, content: LinearLayout, category: String) {
        val catalog = remoteCosmetics
        if (catalog == null) {
            requestRemoteCosmetics()
            content.addView(text(context, "Загружаем каталог T7…", 13f, T7Theme.secondaryTextColor(context), false))
            return
        }

        val assets = catalog.filter { it.category == category }
        val selectedKey = if (category == "frames") "frame_asset" else "banner_asset"
        val selectedPath = cosmeticPreferences.getString(profileCosmeticKey(selectedKey), null)

        content.addView(text(context, if (category == "frames") "Коллекция рамок" else "Коллекция баннеров", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "${assets.size} предметов · каталог полностью загружен", 12f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(5f), 0, dp(14f))
        })

        val reset = card(context, content)
        actionRow(context, reset, "Снять выбор", "Убрать текущий предмет профиля", danger = true, action = {
            cosmeticPreferences.edit().remove(profileCosmeticKey(selectedKey)).apply()
            screenRoot?.let { buildScreen(context, it) }
        })

        if (assets.isEmpty()) {
            content.addView(text(context, "В этой коллекции пока нет предметов.", 13f, T7Theme.secondaryTextColor(context), false))
            return
        }

        // GridView recycles its cells: every catalog entry is reachable without
        // allocating hundreds of permanent ImageViews or decoding every asset at once.
        val grid = GridView(context).apply {
            numColumns = 2
            horizontalSpacing = dp(8f)
            verticalSpacing = dp(8f)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            isNestedScrollingEnabled = false
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
        }

        grid.adapter = object : BaseAdapter() {
            override fun getCount(): Int = assets.size
            override fun getItem(position: Int): T7RemoteAsset = assets[position]
            override fun getItemId(position: Int): Long = getItem(position).id.hashCode().toLong()

            override fun getView(position: Int, recycled: View?, parent: android.view.ViewGroup): View {
                val asset = getItem(position)
                val tile: LinearLayout
                val preview: ImageView
                val name: TextView
                val state: TextView

                if (recycled is LinearLayout && recycled.tag == "t7_cosmetic_cell") {
                    tile = recycled
                    preview = tile.getChildAt(0) as ImageView
                    name = tile.getChildAt(1) as TextView
                    state = tile.getChildAt(2) as TextView
                } else {
                    tile = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(9f), dp(9f), dp(9f), dp(9f))
                        background = rounded(T7Theme.surfaceColor(context), 15f, T7Theme.strokeColor(context))
                        tag = "t7_cosmetic_cell"
                    }
                    preview = ImageView(context).apply {
                        scaleType = if (category == "frames") ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
                        background = rounded(T7Theme.backgroundColor(context), 12f, T7Theme.strokeColor(context))
                        setPadding(dp(5f), dp(5f), dp(5f), dp(5f))
                    }
                    preview.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(view: View) {
                            (preview.drawable as? android.graphics.drawable.Animatable)?.start()
                        }

                        override fun onViewDetachedFromWindow(view: View) {
                            (preview.drawable as? android.graphics.drawable.Animatable)?.stop()
                        }
                    })
                    name = TextView(context).apply {
                        textSize = 11f
                        maxLines = 2
                        setTextColor(T7Theme.primaryTextColor(context))
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setPadding(0, dp(7f), 0, dp(3f))
                    }
                    state = TextView(context).apply {
                        textSize = 10f
                        maxLines = 1
                    }
                    tile.addView(preview, LinearLayout.LayoutParams(-1, dp(112f)))
                    tile.addView(name, LinearLayout.LayoutParams(-1, dp(34f)))
                    tile.addView(state, LinearLayout.LayoutParams(-1, dp(15f)))
                }

                tile.setBackground(rounded(
                    T7Theme.surfaceColor(context), 15f,
                    if (selectedPath == asset.path) T7Theme.accentAt(0) else T7Theme.strokeColor(context)
                ))
                tile.contentDescription = asset.name
                preview.tag = asset.path
                (preview.drawable as? android.graphics.drawable.Animatable)?.stop()
                preview.setImageDrawable(null)
                name.text = asset.name.substringBeforeLast('.')
                val isSelected = selectedPath == asset.path
                state.text = if (isSelected) "✓ Выбрано" else if (category == "frames") "PNG · рамка" else "WEBM · баннер"
                state.setTextColor(if (isSelected) T7Theme.accentAt(0) else T7Theme.secondaryTextColor(context))

                if (category == "frames" && asset.isAnimated && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    T7AssetsApi.loadAnimatedPreview(context, asset) { drawable ->
                        if (preview.tag == asset.path) {
                            if (drawable != null) {
                                preview.setImageDrawable(drawable)
                                if (preview.isAttachedToWindow) {
                                    (drawable as? android.graphics.drawable.Animatable)?.start()
                                }
                            } else {
                                T7AssetsApi.loadPreview(context, asset) { bitmap ->
                                    if (bitmap != null) AndroidUtilities.runOnUIThread {
                                        if (preview.tag == asset.path) preview.setImageBitmap(bitmap)
                                    }
                                }
                            }
                        } else {
                            (drawable as? android.graphics.drawable.Animatable)?.stop()
                        }
                    }
                } else {
                    T7AssetsApi.loadPreview(context, asset) { bitmap ->
                        if (bitmap != null) AndroidUtilities.runOnUIThread {
                            if (preview.tag == asset.path) preview.setImageBitmap(bitmap)
                        }
                    }
                }
                tile.setOnClickListener {
                    cosmeticPreferences.edit().putString(profileCosmeticKey(selectedKey), if (isSelected) null else asset.path).apply()
                    screenRoot?.let { buildScreen(context, it) }
                }
                return tile
            }
        }

        // Two columns, fixed row height; GridView itself virtualizes/reuses visible cells.
        val rowHeight = dp(174f)
        grid.layoutParams = LinearLayout.LayoutParams(-1, ((assets.size + 1) / 2) * rowHeight)
        content.addView(grid)
        content.addView(text(context, "Все ${assets.size} предметов доступны в каталоге. Загруженные превью сохраняются на устройстве и повторно из сети не скачиваются.", 11f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(dp(3f), dp(12f), dp(3f), 0)
        })
    }

    private fun renderThemeChoices(context: Context, content: LinearLayout) {
        section(context, content, "ТЕМЫ T7")
        val selected = preferences.getInt(KEY_SELECTED_GRADIENT, 0)
        themes.asList().chunked(2).forEachIndexed { rowIndex, pair ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            pair.forEachIndexed { columnIndex, theme ->
                val index = rowIndex * 2 + columnIndex
                val chosen = selected == index
                val tile = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.BOTTOM or Gravity.START
                    setPadding(dp(13f), dp(12f), dp(13f), dp(12f))
                    background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(theme.start, theme.end)).apply {
                        cornerRadius = dp(15f).toFloat()
                        val accent = theme.accent
                        val rim = Color.argb(if (chosen) 0xC8 else 0x58, Color.red(accent), Color.green(accent), Color.blue(accent))
                        setStroke(dp(1f), rim)
                    }
                    minimumHeight = dp(112f)
                    elevation = dp(if (chosen) 4f else 1f).toFloat()
                    setOnClickListener {
                        if (selected == index) return@setOnClickListener
                        T7DesignSystem.animatePress(this) {
                            preferences.edit().putInt(KEY_SELECTED_GRADIENT, index).apply()
                            // A theme switch refreshes both semantic colors and chat/app wallpaper.
                            T7Theme.apply(context, true)
                            screenRoot?.let { root -> buildScreen(context, root) }
                        }
                        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
                val sample = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, 0, 0, dp(8f))
                }
                sample.addView(text(context, "Aa", 10f, if (androidx.core.graphics.ColorUtils.calculateLuminance(theme.accent) > 0.55f) Color.BLACK else Color.WHITE, true).apply {
                    gravity = Gravity.CENTER
                    background = rounded(theme.accent, 8f)
                    setPadding(dp(9f), dp(3f), dp(9f), dp(3f))
                })
                sample.addView(View(context).apply {
                    background = rounded(theme.surface, 6f, Color.argb(0x88, Color.red(theme.accent), Color.green(theme.accent), Color.blue(theme.accent)))
                }, LinearLayout.LayoutParams(dp(28f), dp(17f)).apply { marginStart = dp(6f) })
                sample.addView(View(context).apply {
                    background = rounded(theme.accent, 6f)
                }, LinearLayout.LayoutParams(dp(24f), dp(17f)).apply { marginStart = dp(6f) })
                tile.addView(sample, LinearLayout.LayoutParams(-1, dp(28f)))
                tile.addView(text(context, theme.title, 13f, if (androidx.core.graphics.ColorUtils.calculateLuminance(theme.start) > 0.55f) Color.BLACK else Color.WHITE, true))
                tile.addView(text(context, if (chosen) "✓ Выбрана" else "Нажми для выбора", 11f,
                    if (androidx.core.graphics.ColorUtils.calculateLuminance(theme.start) > 0.55f) 0xFF3B4644.toInt() else 0xFFE0DCE2.toInt(), false).apply {
                    setPadding(0, dp(5f), 0, 0)
                })
                val params = LinearLayout.LayoutParams(0, dp(100f), 1f)
                if (columnIndex == 0) params.marginEnd = dp(7f) else params.marginStart = dp(7f)
                row.addView(tile, params)
            }
            content.addView(row)
            if (rowIndex < 5) content.addView(View(context), LinearLayout.LayoutParams(1, dp(10f)))
        }
        section(context, content, "СВОЙ ЦВЕТ")
        val custom = card(context, content)
        val currentCustom = preferences.getInt("custom_accent_color", 0)
        actionRow(context, custom, "Произвольный акцент", if (currentCustom == 0) "Введи HEX-код, например #B56AA3" else "Активен: #" + String.format("%06X", 0xFFFFFF and currentCustom), action = {
            val panel = t7DialogPanel(context, "Свой цвет T7")
            panel.addView(text(context, "Укажи HEX-цвет. Он применится к акцентам интерфейса, иконкам, кнопкам и элементам чата.", 12f, T7Theme.secondaryTextColor(context), false).apply {
                setPadding(0, dp(5f), 0, dp(14f))
            })
            val input = EditText(context).apply {
                setSingleLine(true)
                hint = "#RRGGBB"
                setText(if (currentCustom == 0) "#" else "#" + String.format("%06X", 0xFFFFFF and currentCustom))
                setSelection(text.length)
                textSize = 15f
                setTextColor(T7Theme.primaryTextColor(context))
                setHintTextColor(T7Theme.secondaryTextColor(context))
                setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
                background = T7DesignSystem.rounded(context, Color.argb(0x24, Color.red(T7Theme.accentColor(context)), Color.green(T7Theme.accentColor(context)), Color.blue(T7Theme.accentColor(context))), 12f)
            }
            panel.addView(input, LinearLayout.LayoutParams(-1, dp(48f)))
            lateinit var dialog: AlertDialog
            val footer = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(14f), 0, 0)
            }
            footer.addView(t7DialogButton(context, "Сбросить", false) {
                preferences.edit().remove("custom_accent_color").apply()
                T7Theme.apply(context)
                dialog.dismiss()
                screenRoot?.let { buildScreen(context, it) }
            }, LinearLayout.LayoutParams(0, dp(42f), 1f))
            footer.addView(t7DialogButton(context, "Отмена", false) {
                dialog.dismiss()
            }, LinearLayout.LayoutParams(0, dp(42f), 1f).apply { marginStart = dp(6f) })
            footer.addView(t7DialogButton(context, "Применить", true) {
                try {
                    val parsed = Color.parseColor(input.text.toString().trim())
                    val opaque = Color.rgb(Color.red(parsed), Color.green(parsed), Color.blue(parsed))
                    preferences.edit().putInt("custom_accent_color", opaque).apply()
                    T7Theme.apply(context)
                    dialog.dismiss()
                    screenRoot?.let { buildScreen(context, it) }
                } catch (_: IllegalArgumentException) {
                    input.error = "Неверный HEX-код"
                }
            }, LinearLayout.LayoutParams(0, dp(42f), 1f).apply { marginStart = dp(6f) })
            panel.addView(footer)
            dialog = AlertDialog.Builder(context, resourceProvider).setView(panel).create()
            showT7Dialog(dialog)
        })
    }

    private fun renderDeletedCustomization(context: Context, content: LinearLayout) {
        content.addView(text(context, "Кастомизация удалённых", 18f, T7Theme.primaryTextColor(context), true))
        content.addView(text(context, "Настрой внешний вид метки, которая появляется вместо удалённого сообщения.", 13f, T7Theme.secondaryTextColor(context), false).apply {
            setPadding(0, dp(4f), 0, dp(10f))
        })
        val customization = card(context, content)
        val markerColors = listOf(0xFFE35D5B.toInt(), 0xFFB56AA3.toInt(), 0xFF58A6D8.toInt(), 0xFF58B58A.toInt(), 0xFFE0B35B.toInt(), 0xFFE6E2E8.toInt())
        val markerIndex = preferences.getInt("deleted_marker_color", 0).coerceIn(markerColors.indices)
        val markerIcon = when (preferences.getInt("deleted_marker_icon", 3)) {
            0 -> ""
            1 -> "  🗑"
            2 -> "  ✕"
            3 -> "  👁̸"
            else -> "  🗑"
        }
        val preview = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            alpha = if (preferences.getBoolean("deleted_translucent", true)) 0.62f else 1f
            setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
            background = rounded(0xFF242127.toInt(), 13f)
        }
        preview.addView(text(context, "ПРЕДПРОСМОТР В ЧАТЕ", 10f, T7Theme.secondaryTextColor(context), true))
        preview.addView(text(context, "Сообщение удалено$markerIcon", 14f, markerColors[markerIndex], true).apply {
            setPadding(0, dp(9f), 0, 0)
        })
        customization.addView(preview, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10f) })
        switchRow(context, customization, "Полупрозрачная метка", "Использовать пониженную непрозрачность", preferences.getBoolean("deleted_translucent", true)) {
            preferences.edit().putBoolean("deleted_translucent", it).apply()
            screenRoot?.let { root -> buildScreen(context, root) }
        }
        text(context, "ЦВЕТ МЕТКИ", 11f, T7Theme.secondaryTextColor(context), true).also {
            customization.addView(it)
            it.setPadding(0, dp(10f), 0, dp(9f))
        }
        val markerRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        markerColors.forEachIndexed { index, color ->
            val dot = TextView(context).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    if (markerIndex == index) setStroke(dp(3f), T7Theme.primaryTextColor(context))
                }
                setOnClickListener {
                    preferences.edit().putInt("deleted_marker_color", index).apply()
                    screenRoot?.let { root -> buildScreen(context, root) }
                }
            }
            markerRow.addView(dot, LinearLayout.LayoutParams(dp(28f), dp(28f)).apply { marginEnd = dp(12f) })
        }
        customization.addView(markerRow)
        actionRow(context, customization, "Значок метки", "Без значка, корзина, крестик или перечёркнутый глаз", action = {
            val options = listOf("Без значка", "Корзина", "Крестик", "Глазик")
            val selected = preferences.getInt("deleted_marker_icon", 3).coerceIn(options.indices)
            val panel = t7DialogPanel(context, "Значок метки")
            lateinit var dialog: AlertDialog
            options.forEachIndexed { index, option ->
                val item = text(context, option, 14f,
                    if (index == selected) T7Theme.onAccentColor(context) else T7Theme.primaryTextColor(context), true).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14f), 0, dp(14f), 0)
                    background = if (index == selected) T7DesignSystem.rounded(context, T7Theme.accentColor(context), 13f)
                    else T7DesignSystem.interactive(context, T7DesignSystem.rounded(context, Color.TRANSPARENT, 13f))
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        preferences.edit().putInt("deleted_marker_icon", index).apply()
                        dialog.dismiss()
                        screenRoot?.let { root -> buildScreen(context, root) }
                    }
                }
                panel.addView(item, LinearLayout.LayoutParams(-1, dp(44f)).apply {
                    if (index > 0) topMargin = dp(5f)
                })
            }
            val footer = LinearLayout(context).apply {
                gravity = Gravity.END
                setPadding(0, dp(10f), 0, 0)
            }
            footer.addView(t7DialogButton(context, "Закрыть", false) { dialog.dismiss() })
            panel.addView(footer)
            dialog = AlertDialog.Builder(context, resourceProvider).setView(panel).create()
            showT7Dialog(dialog)
        })
    }

    private fun t7DialogPanel(context: Context, title: String): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(17f), dp(18f), dp(15f))
            background = if (preferences.getBoolean("style_glass_menu", true)) {
                T7DesignSystem.glassCard(context, elevated = true)
            } else {
                T7DesignSystem.rounded(context, T7Theme.surfaceColor(context), T7DesignSystem.Shape.panel, T7Theme.strokeColor(context))
            }
            elevation = dp(12f).toFloat()
            clipToOutline = true
            addView(text(context, title, 18f, T7Theme.primaryTextColor(context), true).apply {
                setPadding(0, 0, 0, dp(8f))
            })
        }

    private fun t7DialogButton(context: Context, label: String, primary: Boolean, action: () -> Unit): TextView =
        text(context, label, 12f,
            if (primary) T7Theme.onAccentColor(context) else T7Theme.primaryTextColor(context), true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            background = T7DesignSystem.interactive(context,
                T7DesignSystem.rounded(context,
                    if (primary) T7Theme.accentColor(context) else Color.argb(0x22, 255, 255, 255),
                    12f))
            isClickable = true
            isFocusable = true
            setOnClickListener {
                T7DesignSystem.animatePress(this, action)
                performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            }
        }

    private fun showT7Dialog(dialog: AlertDialog) {
        dialog.show()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.window?.setDimAmount(0.52f)
    }

    private fun section(context: Context, parent: LinearLayout, title: String) {
        parent.addView(text(context, title, 10f, T7Theme.accentColor(context), true).apply {
            letterSpacing = 0.12f
            includeFontPadding = false
            setPadding(dp(2f), dp(8f), 0, dp(2f))
        })
    }

    private fun card(context: Context, parent: LinearLayout): LinearLayout {
        val view = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Card dimensions are driven by their rows, never by the viewport.
            setPadding(dp(8f), dp(2f), dp(8f), dp(2f))
            val blur = if (T7DesignSystem.isLiquidGlass(context) && preferences.getBoolean("style_glass_cards", true)) {
                cardGlass?.createGlassBackground(
                    this,
                    BlurredBackgroundProviderImpl.frostedSheet(resourceProvider, Theme.key_windowBackgroundWhite, 0)
                )
            } else {
                null
            }
            if (blur != null) {
                blur.setRadius(dp(16f).toFloat())
                cardGlassBackgrounds.add(blur)
            }
            background = blur ?: T7DesignSystem.glassCard(context)
            elevation = dp(6f).toFloat()
        }
        parent.addView(view, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(T7DesignSystem.Space.xs)
        })
        return view
    }

    private fun checkRow(
        context: Context,
        parent: LinearLayout,
        title: String,
        subtitle: String,
        checked: Boolean,
        onChanged: (Boolean) -> Unit
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(60f)
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            isClickable = true
            isFocusable = true
        }
        val copy = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(10f), 0)
        }
        copy.addView(text(context, title, 13f, T7Theme.primaryTextColor(context), true).apply {
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(text(context, subtitle, 11f, T7Theme.secondaryTextColor(context), false).apply {
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(1f), 0, 0)
        })
        val checkBox = CheckBox(context).apply {
            buttonTintList = ColorStateList.valueOf(T7Theme.accentColor(context))
            isChecked = checked
            contentDescription = title
            setOnCheckedChangeListener { _, value -> onChanged(value) }
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(checkBox, LinearLayout.LayoutParams(dp(42f), dp(42f)))
        row.setOnClickListener {
            T7DesignSystem.animatePress(row) { checkBox.isChecked = !checkBox.isChecked }
            row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
        parent.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun switchRow(
        context: Context,
        parent: LinearLayout,
        title: String,
        subtitle: String,
        checked: Boolean,
        onChanged: (Boolean) -> Unit
    ) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(60f)
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
        }
        val copy = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, dp(10f), 0)
        }
        copy.addView(text(context, title, 13f, T7Theme.primaryTextColor(context), true).apply {
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        copy.addView(text(context, subtitle, 11f, T7Theme.secondaryTextColor(context), false).apply {
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(1f), 0, 0)
        })
        val tint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(T7Theme.accentColor(context), T7Theme.secondaryTextColor(context))
        )
        val trackTint = ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(androidx.core.graphics.ColorUtils.blendARGB(T7Theme.accentColor(context), Color.WHITE, 0.28f),
                T7Theme.strokeColor(context))
        )
        val toggle = Switch(context).apply {
            isChecked = checked
            thumbTintList = tint
            trackTintList = trackTint
            contentDescription = title
            setOnCheckedChangeListener { _, value -> onChanged(value) }
        }
        row.addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(toggle, LinearLayout.LayoutParams(-2, dp(48f)))
        row.setOnClickListener {
            if (toggle.isEnabled) {
                toggle.isChecked = !toggle.isChecked
                row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            }
        }
        parent.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun installHoldToConfirm(view: View, action: () -> Unit) {
        val ring = T7HoldProgressDrawable(T7Theme.accentColor(view.context))
        view.foreground = ring
        var animator: ValueAnimator? = null
        var completed = false
        view.isClickable = true
        view.isFocusable = true
        view.setOnTouchListener { target, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    completed = false
                    animator?.cancel()
                    ring.progress = 0f
                    animator = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 900L
                        interpolator = LinearInterpolator()
                        addUpdateListener {
                            ring.progress = it.animatedValue as Float
                            target.invalidate()
                        }
                        addListener(object : AnimatorListenerAdapter() {
                            private var cancelled = false
                            override fun onAnimationCancel(animation: Animator) {
                                cancelled = true
                            }
                            override fun onAnimationEnd(animation: Animator) {
                                if (!cancelled && !completed) {
                                    completed = true
                                    target.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                                    action()
                                }
                            }
                        })
                        start()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!completed) {
                        animator?.cancel()
                        ring.progress = 0f
                        target.invalidate()
                    }
                    true
                }
                else -> true
            }
        }
    }

    private fun actionRow(context: Context, parent: LinearLayout, title: String, subtitle: String, danger: Boolean = false, holdToConfirm: Boolean = false, action: () -> Unit) {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(56f)
            setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
            isClickable = true
            isFocusable = true
            background = T7DesignSystem.interactive(
                context,
                rounded(Color.TRANSPARENT, T7DesignSystem.Shape.control)
            )
            if (!holdToConfirm) {
                setOnClickListener {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                    T7DesignSystem.animatePress(this, action)
                }
            }
        }
        if (holdToConfirm) installHoldToConfirm(row, action)
        val iconKind = when {
            title.contains("Внешний вид", true) -> T7ActionIcon.Kind.PALETTE
            title.contains("Поддержать проект", true) -> T7ActionIcon.Kind.HEART
            title.contains("Стиль интерфейса", true) -> T7ActionIcon.Kind.STYLE
            title.contains("T7 Plus", true) -> T7ActionIcon.Kind.CROWN
            title.contains("Темы", true) || title.contains("оформ", true) || title.contains("Внешний вид", true) -> T7ActionIcon.Kind.PALETTE
            title.contains("Иконка приложения", true) -> T7ActionIcon.Kind.APP_ICON
            title.contains("Пакеты иконок", true) -> T7ActionIcon.Kind.ICON_PACK
            title.contains("Кастомизация удалённых", true) -> T7ActionIcon.Kind.DELETED
            title.contains("Profile Studio", true) || title.contains("профил", true) || title.contains("рам", true) || title.contains("баннер", true) -> T7ActionIcon.Kind.STUDIO
            title.contains("Режим призрака", true) || title.contains("Приват", true) || title.contains("Ghost", true) -> T7ActionIcon.Kind.GHOST
            title.contains("истори", true) -> T7ActionIcon.Kind.HISTORY
            title.contains("плагин", true) -> T7ActionIcon.Kind.PLUGINS
            title.contains("основ", true) -> T7ActionIcon.Kind.LOCK
            title.contains("настрой", true) -> T7ActionIcon.Kind.SETTINGS
            title.contains("очист", true) || title.contains("сброс", true) -> T7ActionIcon.Kind.RESET
            else -> T7ActionIcon.Kind.GRID
        }
        val icon: View = if (title == "Значок метки") {
            val markerPreview = when (preferences.getInt("deleted_marker_icon", 3).coerceIn(0, 3)) {
                0 -> "∅"
                1 -> "🗑"
                2 -> "✕"
                else -> "👁̸"
            }
            TextView(context).apply {
                text = markerPreview
                gravity = Gravity.CENTER
                textSize = 19f
                setTextColor(T7Theme.accentColor(context))
                background = T7DesignSystem.rounded(context, T7Theme.surfaceColor(context), 13f, T7Theme.strokeColor(context))
                contentDescription = "Выбранный значок метки: $markerPreview"
            }
        } else {
            T7ActionIcon(
                context,
                iconKind,
                T7Theme.accentColor(context),
                T7Theme.backgroundColor(context)
            )
        }
        val iconSize = dp(28f)
        row.addView(icon, LinearLayout.LayoutParams(iconSize, iconSize).apply {
            marginEnd = dp(10f)
        })
        val labels = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(context, title, 13f, if (danger) T7Theme.dangerColor(context) else T7Theme.primaryTextColor(context), true).apply {
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        labels.addView(text(context, subtitle, 11f, T7Theme.secondaryTextColor(context), false).apply {
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(1f), 0, 0)
        })
        row.addView(labels, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(text(context, "›", 22f, T7Theme.secondaryTextColor(context), false))
        parent.addView(row)
    }

    private fun text(context: Context, value: String, size: Float, color: Int, bold: Boolean): TextView =
        TextView(context).apply {
            text = value
            T7DesignSystem.applyText(
                this,
                size,
                color,
                if (bold) T7DesignSystem.Emphasis.MEDIUM else T7DesignSystem.Emphasis.REGULAR
            )
            val path = preferences.getString(KEY_INTERFACE_FONT_PATH, null)
            if (path != cachedInterfaceTypefacePath) {
                cachedInterfaceTypefacePath = path
                cachedInterfaceTypeface = try {
                    path?.let { Typeface.createFromFile(it) }
                } catch (_: Exception) {
                    preferences.edit().remove(KEY_INTERFACE_FONT_PATH).apply()
                    cachedInterfaceTypefacePath = null
                    Toast.makeText(context, "Не удалось загрузить шрифт", Toast.LENGTH_SHORT).show()
                    null
                }
            }
            cachedInterfaceTypeface?.let { typeface = it }
        }

    private fun rounded(color: Int, radius: Float, stroke: Int = Color.TRANSPARENT) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1f), stroke)
        }

    private fun getT7HistoryPreview(message: TLRPC.Message): String {
        val value = message.message?.trim().orEmpty()
        val attachment = when (val media = message.media) {
            is TLRPC.TL_messageMediaPhoto -> "Фото"
            is TLRPC.TL_messageMediaDocument -> {
                val attributes = media.document?.attributes.orEmpty()
                val kind = when {
                    attributes.any { it is TLRPC.TL_documentAttributeSticker } -> "Стикер"
                    attributes.any { it is TLRPC.TL_documentAttributeVideo } -> "Видео"
                    else -> "Файл"
                }
                val fileName = attributes
                    .filterIsInstance<TLRPC.TL_documentAttributeFilename>()
                    .firstOrNull()?.file_name
                if (!fileName.isNullOrBlank()) "$kind · $fileName" else kind
            }
            is TLRPC.TL_messageMediaWebPage -> "Ссылка"
            null -> null
            else -> "Вложение"
        }
        return when {
            value.isNotEmpty() && attachment != null -> "$value\n$attachment"
            value.isNotEmpty() -> value
            attachment != null -> attachment
            else -> "Сообщение без текста"
        }
    }

    private fun getHistoryDialogTitle(dialogId: Long): String {
        val controller = MessagesController.getInstance(currentAccount)
        if (dialogId < 0) {
            return controller.getChat(-dialogId)?.title?.takeIf { it.isNotBlank() } ?: "Группа"
        }
        if (dialogId == UserConfig.getInstance(currentAccount).clientUserId) return "Избранное"
        val user = controller.getUser(dialogId)
        val name = listOfNotNull(user?.first_name, user?.last_name)
            .joinToString(" ")
            .trim()
        return name.ifBlank { "Пользователь" }
    }

    private fun getHistoryDate(timestamp: Int): String =
        java.text.SimpleDateFormat("dd.MM.yyyy, HH:mm", java.util.Locale.getDefault())
            .format(java.util.Date(timestamp * 1000L))

    private fun showT7MessageHistory() {
        if (historyLoadStarted) return
        historyLoadStarted = true
        MessagesStorage.getInstance(currentAccount).migrateT7MessageHistoryToAyuRoom {
            val userId = UserConfig.getInstance(currentAccount).clientUserId
            val entries = AyuMessagesController.getInstance().getRecentDeletedHistory(userId, currentAccount)
            AndroidUtilities.runOnUIThread {
                showT7MessageHistoryEntries(entries)
            }
        }
    }

    private fun showT7MessageHistoryEntries(entries: List<AyuMessagesController.HistoryEntry>) {
        historyEntries = entries
        selectedHistoryEntry = null
        val currentContext = context ?: return
        screenRoot?.let { buildScreen(currentContext, it) }
    }

}

/**
 * Small vector-drawn T7 settings icon. Drawing locally avoids emoji/font fallback,
 * keeps icon geometry crisp at every density and lets the active palette recolor it.
 */
private class T7ActionIcon(
    context: Context,
    private val kind: Kind,
    private val tint: Int,
    surface: Int
) : View(context) {
    enum class Kind { SHIELD, HISTORY, PALETTE, PROFILE, PLUGINS, SETTINGS, RESET, GRID, STYLE, APP_ICON, ICON_PACK, DELETED, STUDIO, GHOST, PRIVACY, HEART, LOCK, CROWN }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = AndroidUtilities.dp(1.8f).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = tint
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = tint
        alpha = 28
    }
    private val surfaceDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(ColorUtilsBlend(surface, tint, 0.22f), surface)
    ).apply {
        cornerRadius = AndroidUtilities.dp(13f).toFloat()
        setStroke(AndroidUtilities.dp(1f), ColorUtilsBlend(surface, tint, 0.42f))
    }

    init { background = surfaceDrawable }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val save = canvas.save()
        val cx = width / 2f
        val cy = height / 2f
        val s = AndroidUtilities.dp(10f).toFloat()
        canvas.translate(cx, cy)
        when (kind) {
            Kind.SHIELD -> {
                val p = Path().apply {
                    moveTo(0f, -s); lineTo(s * .82f, -s * .62f); lineTo(s * .72f, s * .25f)
                    quadTo(0f, s * 1.18f, 0f, s * 1.18f); quadTo(-s * .72f, s * .25f, -s * .72f, s * .25f)
                    lineTo(-s * .82f, -s * .62f); close()
                }
                canvas.drawPath(p, paint)
                canvas.drawLine(-s * .35f, 0f, -s * .05f, s * .3f, paint)
                canvas.drawLine(-s * .05f, s * .3f, s * .42f, -s * .28f, paint)
            }
            Kind.HISTORY -> {
                canvas.drawCircle(0f, 0f, s * .82f, paint)
                canvas.drawLine(0f, 0f, 0f, -s * .48f, paint)
                canvas.drawLine(0f, 0f, s * .42f, s * .2f, paint)
                canvas.drawArc(RectF(-s * 1.15f, -s * 1.15f, s * 1.15f, s * 1.15f), 205f, 85f, false, paint)
            }
            Kind.PALETTE -> {
                canvas.drawCircle(0f, 0f, s * .92f, paint)
                canvas.drawCircle(-s * .35f, -s * .18f, s * .12f, paint)
                canvas.drawCircle(s * .12f, -s * .42f, s * .12f, paint)
                canvas.drawCircle(s * .42f, 0f, s * .12f, paint)
                canvas.drawCircle(0f, s * .36f, s * .12f, paint)
            }
            Kind.PROFILE -> {
                canvas.drawCircle(0f, -s * .32f, s * .32f, paint)
                canvas.drawArc(RectF(-s * .82f, -s * .05f, s * .82f, s * 1.12f), 180f, 180f, false, paint)
                canvas.drawCircle(0f, 0f, s * 1.12f, paint)
            }
            Kind.PLUGINS -> {
                // Four-sided puzzle piece with interlocking tabs, not a generic tile.
                val p = Path().apply {
                    moveTo(-s, -s * .72f)
                    lineTo(-s * .34f, -s * .72f)
                    cubicTo(-s * .55f, -s * 1.28f, s * .18f, -s * 1.28f, -s * .02f, -s * .72f)
                    lineTo(s, -s * .72f)
                    lineTo(s, -s * .12f)
                    cubicTo(s * 1.22f, -s * .32f, s * 1.22f, s * .32f, s, s * .12f)
                    lineTo(s, s * .72f)
                    lineTo(s * .28f, s * .72f)
                    cubicTo(s * .48f, s * 1.25f, -s * .22f, s * 1.25f, -s * .02f, s * .72f)
                    lineTo(-s, s * .72f)
                    close()
                }
                canvas.drawPath(p, paint)
            }
            Kind.SETTINGS -> {
                canvas.drawCircle(0f, 0f, s * .72f, paint)
                canvas.drawCircle(0f, 0f, s * .25f, paint)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val x1 = kotlin.math.cos(a).toFloat() * s * .78f
                    val y1 = kotlin.math.sin(a).toFloat() * s * .78f
                    val x2 = kotlin.math.cos(a).toFloat() * s
                    val y2 = kotlin.math.sin(a).toFloat() * s
                    canvas.drawLine(x1, y1, x2, y2, paint)
                }
            }
            Kind.RESET -> {
                canvas.drawArc(RectF(-s, -s, s, s), 45f, 285f, false, paint)
                canvas.drawLine(-s * .82f, -s * .62f, -s * .82f, 0f, paint)
                canvas.drawLine(-s * .82f, -s * .62f, -s * .28f, -s * .62f, paint)
                canvas.drawLine(0f, 0f, 0f, -s * .42f, paint)
            }
            Kind.GRID -> {
                val r = s * .35f
                for (x in -1..1 step 2) for (y in -1..1 step 2) {
                    canvas.drawRoundRect(RectF(x * s * .55f - r, y * s * .55f - r, x * s * .55f + r, y * s * .55f + r), r * .35f, r * .35f, paint)
                }
            }
            Kind.STYLE -> {
                canvas.drawRoundRect(RectF(-s, -s, s, s), s * .22f, s * .22f, paint)
                canvas.drawLine(-s * .52f, -s * .35f, s * .52f, -s * .35f, paint)
                canvas.drawLine(-s * .52f, 0f, s * .25f, 0f, paint)
                canvas.drawLine(-s * .52f, s * .35f, s * .4f, s * .35f, paint)
            }
            Kind.HEART -> {
                val heart = Path().apply {
                    moveTo(0f, s * .82f)
                    cubicTo(-s * .2f, s * .62f, -s, s * .02f, -s, -s * .42f)
                    cubicTo(-s, -s * 1.02f, -s * .22f, -s * 1.08f, 0f, -s * .48f)
                    cubicTo(s * .22f, -s * 1.08f, s, -s * 1.02f, s, -s * .42f)
                    cubicTo(s, s * .02f, s * .2f, s * .62f, 0f, s * .82f)
                    close()
                }
                canvas.drawPath(heart, paint)
            }
            Kind.APP_ICON -> {
                canvas.drawRoundRect(RectF(-s, -s, s, s), s * .38f, s * .38f, paint)
                canvas.drawCircle(0f, 0f, s * .34f, paint)
                canvas.drawCircle(s * .53f, -s * .53f, s * .13f, fillPaint)
            }
            Kind.ICON_PACK -> {
                canvas.drawRoundRect(RectF(-s * .8f, -s * .55f, s * .55f, s * .8f), s * .18f, s * .18f, paint)
                canvas.drawRoundRect(RectF(-s * .45f, -s * .8f, s * .8f, s * .55f), s * .18f, s * .18f, paint)
            }
            Kind.DELETED -> {
                canvas.drawLine(-s * .75f, -s * .55f, s * .75f, -s * .55f, paint)
                canvas.drawRoundRect(RectF(-s * .55f, -s * .35f, s * .55f, s), s * .12f, s * .12f, paint)
                canvas.drawLine(-s * .22f, -s * .12f, -s * .22f, s * .68f, paint)
                canvas.drawLine(s * .22f, -s * .12f, s * .22f, s * .68f, paint)
                canvas.drawLine(-s * .3f, -s * .8f, s * .3f, -s * .8f, paint)
            }
            Kind.STUDIO -> {
                canvas.drawRoundRect(RectF(-s, -s * .75f, s, s * .75f), s * .18f, s * .18f, paint)
                canvas.drawCircle(-s * .35f, -s * .25f, s * .16f, paint)
                canvas.drawLine(-s * .7f, s * .48f, -s * .12f, -s * .08f, paint)
                canvas.drawLine(-s * .12f, -s * .08f, s * .18f, s * .22f, paint)
                canvas.drawLine(s * .18f, s * .22f, s * .65f, -s * .28f, paint)
            }
            Kind.GHOST -> {
                val p = Path().apply {
                    moveTo(-s * .72f, s * .75f); lineTo(-s * .72f, -s * .15f)
                    quadTo(-s * .72f, -s, 0f, -s); quadTo(s * .72f, -s, s * .72f, -s * .15f)
                    lineTo(s * .72f, s * .75f); lineTo(s * .35f, s * .45f)
                    lineTo(0f, s * .75f); lineTo(-s * .35f, s * .45f); close()
                }
                canvas.drawPath(p, paint)
                canvas.drawCircle(-s * .25f, -s * .12f, s * .08f, fillPaint)
                canvas.drawCircle(s * .25f, -s * .12f, s * .08f, fillPaint)
            }
            Kind.LOCK -> {
                canvas.drawArc(RectF(-s * .52f, -s, s * .52f, s * .28f), 180f, 180f, false, paint)
                canvas.drawRoundRect(RectF(-s * .78f, -s * .12f, s * .78f, s), s * .18f, s * .18f, paint)
                canvas.drawCircle(0f, s * .28f, s * .12f, fillPaint)
                canvas.drawLine(0f, s * .34f, 0f, s * .58f, paint)
            }
            Kind.CROWN -> {
                val crown = Path().apply {
                    moveTo(-s, -s * .48f)
                    lineTo(-s * .52f, -s * .02f)
                    lineTo(-s * .28f, -s * .72f)
                    lineTo(0f, -s * .12f)
                    lineTo(s * .28f, -s * .72f)
                    lineTo(s * .52f, -s * .02f)
                    lineTo(s, -s * .48f)
                    lineTo(s * .72f, s * .72f)
                    lineTo(-s * .72f, s * .72f)
                    close()
                }
                canvas.drawPath(crown, paint)
                canvas.drawCircle(-s, -s * .48f, s * .11f, fillPaint)
                canvas.drawCircle(-s * .28f, -s * .72f, s * .11f, fillPaint)
                canvas.drawCircle(0f, -s * .12f, s * .11f, fillPaint)
                canvas.drawCircle(s * .28f, -s * .72f, s * .11f, fillPaint)
                canvas.drawCircle(s, -s * .48f, s * .11f, fillPaint)
            }
            Kind.PRIVACY -> {
                canvas.drawRoundRect(RectF(-s * .65f, -s * .05f, s * .65f, s * .8f), s * .16f, s * .16f, paint)
                canvas.drawArc(RectF(-s * .42f, -s * .85f, s * .42f, s * .18f), 180f, 180f, false, paint)
                canvas.drawCircle(0f, s * .3f, s * .09f, fillPaint)
            }
        }
        canvas.restoreToCount(save)
    }

    private fun ColorUtilsBlend(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(from) * (1f - t) + Color.red(to) * t).toInt(),
            (Color.green(from) * (1f - t) + Color.green(to) * t).toInt(),
            (Color.blue(from) * (1f - t) + Color.blue(to) * t).toInt()
        )
    }
}


private class T7HoldProgressDrawable(private val tint: Int) : android.graphics.drawable.Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = 3.5f
        color = tint
    }
    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidateSelf()
        }

    override fun draw(canvas: Canvas) {
        if (progress <= 0f) return
        val b = bounds
        val inset = paint.strokeWidth + 2f
        val rect = RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        val radius = minOf(rect.width(), rect.height()) / 2f
        val cx = rect.centerX()
        val cy = rect.centerY()
        val ring = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        paint.alpha = 48
        canvas.drawArc(ring, -90f, 360f, false, paint)
        paint.alpha = 255
        canvas.drawArc(ring, -90f, 360f * progress, false, paint)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}

/** Compact segmented control with a single animated selection indicator. */
class T7SegmentedControl(
    context: Context,
    private val labels: List<String>,
    selectedIndex: Int,
    private val onSelected: (Int) -> Unit
) : HorizontalScrollView(context) {
    private val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
    private val materialSegments = context.getSharedPreferences("t7_settings", Context.MODE_PRIVATE)
        .getBoolean("style_m3_segments", true)
    private val indicator = View(context).apply {
        background = GradientDrawable().apply {
            setColor(T7Theme.accentColor(context))
            cornerRadius = AndroidUtilities.dp(if (materialSegments) 999f else 7f).toFloat()
        }
        elevation = 0f
        isClickable = false
    }
    private var selected = selectedIndex.coerceIn(0, (labels.size - 1).coerceAtLeast(0))

    init {
        isHorizontalScrollBarEnabled = false
        clipToPadding = false
        val track = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                setColor(T7Theme.surfaceColor(context))
                cornerRadius = AndroidUtilities.dp(if (materialSegments) 999f else 10f).toFloat()
                setStroke(AndroidUtilities.dp(1f), T7Theme.strokeColor(context))
            }
            setPadding(AndroidUtilities.dp(3f), AndroidUtilities.dp(3f), AndroidUtilities.dp(3f), AndroidUtilities.dp(3f))
            addView(indicator, FrameLayout.LayoutParams(0, AndroidUtilities.dp(32f)))
            addView(row, FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, AndroidUtilities.dp(32f)))
        }
        row.elevation = AndroidUtilities.dp(2f).toFloat()
        labels.forEachIndexed { index, label ->
            val item = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 12f
                includeFontPadding = false
                maxLines = 1
                minWidth = AndroidUtilities.dp(58f)
                setPadding(AndroidUtilities.dp(5f), 0, AndroidUtilities.dp(5f), 0)
                setTextColor(if (index == selected) T7Theme.onAccentColor(context) else T7Theme.secondaryTextColor(context))
                isClickable = true
                isFocusable = true
                setOnClickListener { select(index, true) }
            }
            row.addView(item, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        }
        addView(track, LayoutParams(LayoutParams.MATCH_PARENT, AndroidUtilities.dp(40f)))
        post { layoutIndicator(false) }
    }

    private fun select(index: Int, notify: Boolean) {
        if (index !in labels.indices || selected == index) return
        selected = index
        for (i in 0 until row.childCount) {
            val child = row.getChildAt(i) as TextView
            child.setTextColor(if (i == selected) T7Theme.onAccentColor(context) else T7Theme.secondaryTextColor(context))
        }
        layoutIndicator(true)
        if (notify) {
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
            postDelayed({ onSelected(index) },
                if (T7DesignSystem.animationsEnabled(context)) 220L else 0L)
        }
    }

    private fun layoutIndicator(animate: Boolean) {
        if (row.childCount == 0) return
        val child = row.getChildAt(selected)
        val lp = indicator.layoutParams as FrameLayout.LayoutParams
        if (lp.width != child.width) {
            lp.width = child.width
            indicator.layoutParams = lp
        }
        val target = child.left.toFloat()
        if (animate) {
            T7DesignSystem.animateIndicator(indicator, target, T7DesignSystem.Motion.emphasized)
        } else {
            indicator.animate().cancel()
            indicator.translationX = target
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val targetWidth = (w / labels.size.coerceAtLeast(1)).coerceAtLeast(AndroidUtilities.dp(58f))
        for (i in 0 until row.childCount) {
            row.getChildAt(i).layoutParams = LinearLayout.LayoutParams(targetWidth, AndroidUtilities.dp(32f))
        }
        post { layoutIndicator(false) }
    }
}
