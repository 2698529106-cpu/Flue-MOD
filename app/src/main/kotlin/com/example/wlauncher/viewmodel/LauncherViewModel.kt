package com.flue.launcher.viewmodel

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.flue.launcher.FlueApplication
import com.flue.launcher.applist.integration.toNativeAppListEntry
import com.flue.launcher.applist.model.AppListCommand
import com.flue.launcher.applist.model.AppListReducer
import com.flue.launcher.applist.model.AppListSnapshot
import com.flue.launcher.applist.model.NormalizedPoint
import com.flue.launcher.R
import com.flue.launcher.applist.iconstore.CustomIconStore
import com.flue.launcher.applist.persistence.AppOrderWriteCoordinator
import com.flue.launcher.backup.FlueBackupExportSummary
import com.flue.launcher.backup.FlueBackupManager
import com.flue.launcher.backup.FlueBackupOptions
import com.flue.launcher.backup.FlueBackupPreview
import com.flue.launcher.data.model.AppInfo
import com.flue.launcher.data.model.iconForDisplay
import com.flue.launcher.iconpack.IconPackDescriptor
import com.flue.launcher.iconpack.IconPackScanner
import com.flue.launcher.i18n.persistLanguageSelection
import com.flue.launcher.launchsession.CancelReason
import com.flue.launcher.launchsession.ExternalLaunchRequest
import com.flue.launcher.launchsession.ExternalLaunchSession
import com.flue.launcher.launchsession.ExternalLaunchSessionTracker
import com.flue.launcher.launchsession.ExternalLaunchState
import com.flue.launcher.launchsession.ReturnKind
import com.flue.launcher.launchsession.retainsLaunchIcon
import com.flue.launcher.motion.FlueMotionProfile
import com.flue.launcher.motion.FlueMotionProfileJson
import com.flue.launcher.motion.FlueMotionProfiles
import com.flue.launcher.applist.background.AppListBackgroundConfig
import com.flue.launcher.applist.background.AppListBackgroundJson
import com.flue.launcher.applist.background.AppListBackgroundMode
import com.flue.launcher.layout.FlueLayoutProfile
import com.flue.launcher.layout.FlueLayoutProfileJson
import com.flue.launcher.layout.FlueLayoutProfiles
import com.flue.launcher.layout.flueUniqueProfileName
import com.flue.launcher.layout.migratedLayoutProfiles
import com.flue.launcher.layout.FLUE_LAYOUT_APP_LIST_SCALE_MAX
import com.flue.launcher.layout.FLUE_LAYOUT_APP_LIST_SCALE_MIN
import com.flue.launcher.layout.FLUE_LAYOUT_NARROW_COLUMNS_MAX
import com.flue.launcher.layout.FLUE_LAYOUT_NARROW_COLUMNS_MIN
import com.flue.launcher.util.FlowCrescentDirection
import com.flue.launcher.util.FlowShapeCurve
import com.flue.launcher.util.RecentsVisibility
import com.flue.launcher.ui.common.FlueScreenShape
import com.flue.launcher.ui.common.DEFAULT_OVERLAY_MASK_CORNER_RADIUS_DP
import com.flue.launcher.ui.common.DEFAULT_EDGE_GLOW_CORNER_RADIUS_DP
import com.flue.launcher.ui.common.normalizeOverlayMaskCornerRadiusDp
import com.flue.launcher.motion.MotionEasing
import com.flue.launcher.motion.MotionPhaseKey
import com.flue.launcher.service.FlueAccessibilityService
import com.flue.launcher.ui.anim.FlueTransitionMotion
import com.flue.launcher.ui.theme.DEFAULT_THEME_MODE
import com.flue.launcher.ui.theme.DEFAULT_THEME_PALETTE
import com.flue.launcher.ui.theme.ThemeMode
import com.flue.launcher.ui.theme.ThemePalette
import com.flue.launcher.ui.theme.themePaletteFromPreference
import com.flue.launcher.ui.theme.UiStyle
import com.flue.launcher.ui.theme.DEFAULT_UI_STYLE
import com.flue.launcher.ui.theme.uiStyleFromPreference
import com.flue.launcher.ui.navigation.LayoutMode
import com.flue.launcher.ui.navigation.ScreenState
import com.flue.launcher.ui.notification.NotificationActionUi
import com.flue.launcher.ui.notification.NotificationEntryUi
import com.flue.launcher.ui.notification.NotificationGroupUi
import com.flue.launcher.ui.notification.NotificationRevealTarget
import com.flue.launcher.watchface.selection.WatchFaceLongPressMode
import com.flue.launcher.ui.notification.alignNotificationPreviewOrder
import com.flue.launcher.ui.notification.stabilizeNotificationGroupOrder
import com.flue.launcher.service.NotifData
import com.flue.launcher.service.WLauncherNotificationListener
import com.flue.launcher.ui.controlcenter.MusicTextSwitchAnimations
import com.flue.launcher.watchface.BUILT_IN_WATCHFACE_ID
import com.flue.launcher.watchface.BUILT_IN_PHOTO_WATCHFACE_ID
import com.flue.launcher.watchface.BUILT_IN_VIDEO_WATCHFACE_ID
import com.flue.launcher.watchface.WatchClockPosition
import com.flue.launcher.watchface.WatchClockColorMode
import com.flue.launcher.watchface.WatchFaceClockStyle
import com.flue.launcher.watchface.WatchFaceMd3eShape
import com.flue.launcher.watchface.InternalWatchFaceStorage
import com.flue.launcher.watchface.WatchFacePhotoCache
import com.flue.launcher.watchface.WatchFaceDescriptor
import com.flue.launcher.watchface.WatchFaceDescriptors
import com.flue.launcher.watchface.jbwatch.JBWATCH_ID_PREFIX
import com.flue.launcher.watchface.jbwatch.JbWatchFaceStorage
import com.flue.launcher.watchface.editor.WatchEditorSession
import com.flue.launcher.watchface.standard.WATCHMAKER_ID_PREFIX
import com.flue.launcher.watchface.standard.WatchCanvasPreset
import com.flue.launcher.watchface.standard.WatchCanvasSettings
import com.flue.launcher.watchface.standard.WatchDateLocale
import com.flue.launcher.watchface.standard.WatchmakerWatchFaceStorage
import com.flue.launcher.watchface.standard.watchArchiveDeclaresProtection
import com.flue.launcher.watchface.store.FlueDownloadTuning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipFile
import kotlin.math.roundToInt

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "launcher_settings")

private const val EXTERNAL_LAUNCH_BACKGROUND_TIMEOUT_MS = 1_500L
private const val APP_ORDER_WRITE_DEBOUNCE_MS = 120L
private const val EXTERNAL_RETURN_EVIDENCE_WAIT_MS = 300L
private const val MAX_GENERIC_WATCH_ARCHIVE_BYTES = 500L * 1024L * 1024L

/** 充电动画背景模糊的默认档位（100 = 24dp）。 */
/** 充电动画的背景模糊档位：默认 200%（= 48dp），上限 1000%。 */
const val DEFAULT_CHARGING_BLUR_PERCENT = 200
/** 落定过冲默认值：181% 幅度、900ms 时长。 */
const val DEFAULT_APP_LIST_ENTRY_OVERSHOOT_PERCENT = 120
const val DEFAULT_DIVE_EXIT_DURATION_MS = 550
const val MIN_DIVE_EXIT_DURATION_MS = 200
const val MAX_DIVE_EXIT_DURATION_MS = 3000
const val DEFAULT_APP_LIST_ENTRY_OVERSHOOT_MS = 2000
/** 重力布局持续倾斜触发自动滚动的等待时间（毫秒）。 */
const val DEFAULT_GRAVITY_TILT_HOLD_MS = 600
const val MIN_GRAVITY_TILT_HOLD_MS = 200
const val MAX_GRAVITY_TILT_HOLD_MS = 3000
/** 甩尾错峰强度默认 100%。 */
const val DEFAULT_APP_LIST_STAGGER_STRENGTH_PERCENT = 100
/** 上下边缘收缩：起始默认 30dp（-30–60dp），结束默认 1dp（-90–60dp）。 */
const val DEFAULT_APP_LIST_EDGE_SHRINK_DP = 1
const val MIN_APP_LIST_EDGE_SHRINK_DP = -20
const val MAX_APP_LIST_EDGE_SHRINK_DP = 60
const val DEFAULT_APP_LIST_EDGE_SHRINK_END_DP = -60
const val MIN_APP_LIST_EDGE_SHRINK_END_DP = -130
const val MAX_APP_LIST_EDGE_SHRINK_END_DP = 30
/** 正/倒第二行的缩放百分比：默认 14%，可调 0–50%。 */
const val DEFAULT_APP_LIST_EDGE_TAIL_PERCENT = 14
const val MAX_APP_LIST_EDGE_TAIL_PERCENT = 50
const val MAX_APP_LIST_ENTRY_OVERSHOOT_MS = 2000

/** 甩尾入场动画速度档位：100 = 档案原速；1 = 几乎瞬时到位。 */
const val DEFAULT_APP_LIST_ENTRY_SPEED_PERCENT = 10
const val MIN_APP_LIST_ENTRY_SPEED_PERCENT = 1
const val MAX_APP_LIST_ENTRY_SPEED_PERCENT = 300
const val MAX_CHARGING_BLUR_PERCENT = 1000
/** 充电动画电量数字的默认字号与可调范围（sp）。 */
const val DEFAULT_CHARGING_PERCENT_SIZE = 44
const val MIN_CHARGING_PERCENT_SIZE = 24
const val MAX_CHARGING_PERCENT_SIZE = 64
/** 七宫菜单背景模糊的默认档位（100 = 30dp）。 */
const val DEFAULT_QUICK_MENU_BLUR_PERCENT = 100
/** 下拉栏（控制中心）背景模糊度：默认 100%（= 16dp 模糊）。 */
const val DEFAULT_OVERLAY_BLUR_PERCENT = 100
const val MAX_OVERLAY_BLUR_PERCENT = 980
/** 控制中心按钮透出背景的比例：100 = 跟现在一样透出，0 = 完全不透（等于不模糊）。 */
const val DEFAULT_OVERLAY_BUTTON_TRANSLUCENCY_PERCENT = 100
/** 下拉栏非按钮背景的压暗程度：默认 40%。 */
const val DEFAULT_OVERLAY_PANEL_TINT_PERCENT = 40
/** 按钮背景亮度：默认 100（= 当前观感），可调低去掉偏白的边。 */
const val DEFAULT_OVERLAY_BUTTON_BRIGHTNESS_PERCENT = 100
/** 菜单图标的默认尺寸 / 飞入时长，以及可调范围。 */
const val DEFAULT_QUICK_MENU_ICON_PERCENT = 26
const val MIN_QUICK_MENU_ICON_PERCENT = 16
const val MAX_QUICK_MENU_ICON_PERCENT = 34
const val DEFAULT_QUICK_MENU_FLY_MS = 260
/** 落位回弹的默认幅度（0 = 不弹，100 = 弹得最狠）。 */
const val DEFAULT_QUICK_MENU_BOUNCE_PERCENT = 55
/** 菜单按钮透明度百分比（100 = 不透明）。 */
const val DEFAULT_QUICK_MENU_BUTTON_ALPHA_PERCENT = 100
/** 落位外溢的默认幅度（0 = 不外溢）。 */
const val DEFAULT_QUICK_MENU_OVERSHOOT_PERCENT = 40
const val MIN_QUICK_MENU_FLY_MS = 100
const val MAX_QUICK_MENU_FLY_MS = 600

/** 触发键的手势：单击 / 双击 / 长按。 */
enum class TriggerGesture { SINGLE, DOUBLE, LONG }

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private var cachedWatchFaces: List<WatchFaceDescriptor>? = null

        /**
         * 进程级刷新令牌：所有 Activity 共享同一个实例，避免跨 Activity 的
         * bump 因 ViewModel 隔离而失效（见 _watchFaceRefreshToken 注释）。
         */
        @JvmField
        val sharedWatchFaceRefreshToken = MutableStateFlow(0)

        val KEY_LAYOUT = stringPreferencesKey("layout_mode")
        val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        /** 设置页面独立的深浅模式（不影响桌面主题）。 */
        val KEY_SETTINGS_THEME_MODE = stringPreferencesKey("settings_theme_mode")
        /** 小组件卡片颜色：0=跟随主题 1=深色 2=浅色 3=强调色 */
        val KEY_WIDGET_CARD_COLOR_MODE = intPreferencesKey("widget_card_color_mode")
        /** 转场动画风格（平移 / 缩放）。与界面风格无关，见 FlueTransitionMotion。 */
        val KEY_TRANSITION_MOTION = stringPreferencesKey("transition_motion")
        val KEY_UI_STYLE = stringPreferencesKey("ui_style")
        /** 主题强调色预设（[com.flue.launcher.ui.theme.ThemePalette] 的名字）。 */
        val KEY_THEME_PALETTE = stringPreferencesKey("theme_palette")
        val KEY_SIDE_SCREEN_ENABLED = booleanPreferencesKey("side_screen_enabled")
        val KEY_SIDE_SCREEN_SHORTCUTS = stringPreferencesKey("side_screen_shortcuts")
        val KEY_BLUR = booleanPreferencesKey("blur_enabled")
        val KEY_EDGE_BLUR = booleanPreferencesKey("edge_blur_enabled")
        val KEY_LOW_RES = booleanPreferencesKey("low_res_icons")
        val KEY_LEGACY_CIRCULAR_ICONS = booleanPreferencesKey("legacy_circular_icons")
        val KEY_ANIMATION_OVERRIDE = booleanPreferencesKey("animation_override_enabled")
        val KEY_SPLASH_ICON = booleanPreferencesKey("splash_icon")
        val KEY_SPLASH_DELAY = intPreferencesKey("splash_delay")
        val KEY_DIRECT_LAUNCH_APP_LIST = booleanPreferencesKey("direct_launch_app_list")
        val KEY_APP_ORDER = stringPreferencesKey("app_order")
        val KEY_HONEYCOMB_COLS = intPreferencesKey("honeycomb_cols")
        val KEY_HONEYCOMB_TOP_BLUR = intPreferencesKey("honeycomb_top_blur")
        val KEY_HONEYCOMB_BOTTOM_BLUR = intPreferencesKey("honeycomb_bottom_blur")
        val KEY_HONEYCOMB_EDGE_BLUR_TENTHS = intPreferencesKey("honeycomb_edge_blur_tenths")
        val KEY_HONEYCOMB_TOP_FADE = intPreferencesKey("honeycomb_top_fade")
        val KEY_HONEYCOMB_BOTTOM_FADE = intPreferencesKey("honeycomb_bottom_fade")
        val KEY_APP_LIST_FISHEYE = booleanPreferencesKey("app_list_fisheye_enabled")
        val KEY_MATERIAL_HONEYCOMB_TOP_FISHEYE = booleanPreferencesKey("material_honeycomb_top_fisheye_enabled")
        val KEY_APP_LIST_FISHEYE_RANGE_ROWS = intPreferencesKey("app_list_fisheye_range_rows")
        val KEY_APP_LIST_FISHEYE_STRENGTH_PERCENT = intPreferencesKey("app_list_fisheye_strength_percent")
        val KEY_APP_LIST_EDGE_SPACING_COMPRESSION = booleanPreferencesKey("app_list_edge_spacing_compression_enabled")
        val KEY_APP_LIST_LEFT_SAFE_INSET_PERCENT = intPreferencesKey("app_list_left_safe_inset_percent")
        val KEY_APP_LIST_SCALE_PERCENT = intPreferencesKey("app_list_scale_percent")
        val KEY_GLOBAL_UI_SCALE_PERCENT = intPreferencesKey("global_ui_scale_percent")
        /** CD900 设备一次性把「全局 UI 大小」置为 100% 的标记。 */
        val KEY_CD900_SCALE_DEFAULT_APPLIED = booleanPreferencesKey("cd900_ui_scale_default_applied")
        val KEY_OVERLAY_MASK_CORNER_RADIUS_DP = intPreferencesKey("overlay_mask_corner_radius_dp")
        /** 屏幕边缘光效的圆角半径（独立于遮罩圆角）。 */
        val KEY_EDGE_GLOW_CORNER_RADIUS_DP = intPreferencesKey("edge_glow_corner_radius_dp")
        /** 手写字母 → 应用的映射（"a=pkg/activity" 逐行）。 */
        val KEY_HANDWRITING_MAP = stringPreferencesKey("handwriting_map")
        /** 呼出七宫菜单的按键 keycode。 */
        val KEY_MENU_TRIGGER_KEYCODE = intPreferencesKey("menu_trigger_keycode")
        /** 呼出屏幕边缘光效的按键 keycode。 */
        val KEY_EFFECT_TRIGGER_KEYCODE = intPreferencesKey("effect_trigger_keycode")
        /** 充电动画是否用「圆形描边」样式。 */
        val KEY_CHARGING_RING_STYLE = booleanPreferencesKey("charging_ring_style")
        val KEY_MENU_TRIGGER_GESTURE = stringPreferencesKey("menu_trigger_gesture")
        val KEY_LOCK_ENABLED = booleanPreferencesKey("lock_enabled")
        val KEY_LOCK_TYPE = stringPreferencesKey("lock_type")
        val KEY_LOCK_SECRET = stringPreferencesKey("lock_secret_hash")
        val KEY_LOCK_SECRET_B = stringPreferencesKey("lock_secret_b_hash")
        val KEY_B_HIDDEN_APPS = stringPreferencesKey("b_hidden_apps")
        val KEY_EFFECT_TRIGGER_GESTURE = stringPreferencesKey("effect_trigger_gesture")
        /** 是否已经看过「新版本已发布」的提示（只看一次）。 */
        val KEY_UPDATE_PROMPT_SHOWN = booleanPreferencesKey("update_prompt_shown")
        /** 已经弹过更新提示的版本号；版本变了会再弹一次。 */
        val KEY_UPDATE_PROMPT_SHOWN_VERSION = intPreferencesKey("update_prompt_shown_version")
        val KEY_APP_LIST_WATCHFACE_COLORS = booleanPreferencesKey("app_list_watchface_colors")
        val KEY_APP_LIST_ROW_BORDER = booleanPreferencesKey("app_list_row_border_enabled")
        val KEY_APP_LIST_GRID_ICON_PLATE = booleanPreferencesKey("app_list_grid_icon_plate_enabled")
        val KEY_APP_LIST_FOLDERS_ENABLED = booleanPreferencesKey("app_list_folders_enabled")
        val KEY_APP_LIST_SCROLL_INDICATOR = booleanPreferencesKey("app_list_scroll_indicator_enabled")
        /**
         * 贴边对齐：首行贴顶、末行贴底，不再把首末行都对齐到视口中心。
         * 默认关闭，已有用户按 DataStore 里存的值读取。
         */
        val KEY_APP_LIST_EDGE_ALIGN = booleanPreferencesKey("app_list_edge_align_enabled")
        private val KEY_REMOVED_FAST_FLOW_ANIMATION = booleanPreferencesKey("fast_flow_animation_enabled")
        val KEY_MUSIC_TEXT_SWITCH_ANIMATION = stringPreferencesKey("music_text_switch_animation")
        private val KEY_REMOVED_TWO_TONE_ICONS = booleanPreferencesKey("two_tone_icons_enabled")
        val KEY_ICON_SHADOW = booleanPreferencesKey("app_icon_shadow_enabled")
        val KEY_APP_LIST_RETURN_SHRINK = booleanPreferencesKey("app_list_return_shrink_enabled")
        val KEY_FACE_RETURN_SHRINK = booleanPreferencesKey("face_return_shrink_enabled")
        val KEY_LEGACY_APP_LIST_TRANSITION = booleanPreferencesKey("legacy_app_list_transition_enabled")
        val KEY_APP_LIST_RETURN_ICON_FLOAT = booleanPreferencesKey("app_list_return_icon_float_enabled")
        val KEY_REDUCE_DYNAMIC_EFFECTS = booleanPreferencesKey("reduce_dynamic_effects")
        val KEY_SCREEN_SHAPE_OVERRIDE = stringPreferencesKey("screen_shape_override")
        val KEY_APP_LIST_STAGGER = booleanPreferencesKey("app_list_stagger_enabled")
        /** 错峰强度百分比（65 = 默认甩尾）。 */
        val KEY_APP_LIST_STAGGER_STRENGTH = intPreferencesKey("app_list_stagger_strength_percent")
        /** 上下边缘收缩开关 + 起始距离（dp）。 */
        val KEY_APP_LIST_EDGE_SHRINK = booleanPreferencesKey("app_list_edge_shrink_enabled")
        val KEY_APP_LIST_EDGE_SHRINK_DP = intPreferencesKey("app_list_edge_shrink_dp")
        val KEY_APP_LIST_EDGE_SHRINK_END_DP = intPreferencesKey("app_list_edge_shrink_end_dp")
        /** 蜂窝图标装饰层开关。 */
        val KEY_HONEYCOMB_ICON_OVERLAY = booleanPreferencesKey("honeycomb_icon_overlay")
        /** 各布局的图标装饰开关（存 NativeAppListPresentation 的名字）。 */
        val KEY_ICON_OVERLAY_LAYOUTS = stringSetPreferencesKey("icon_overlay_layouts")
        /** 正/倒第二行的额外缩放百分比。 */
        val KEY_APP_LIST_EDGE_TAIL_TOP = intPreferencesKey("app_list_edge_tail_top_percent")
        val KEY_APP_LIST_EDGE_TAIL_BOTTOM = intPreferencesKey("app_list_edge_tail_bottom_percent")
        /** 入场缓动曲线调试覆盖（PROFILE = 跟随运动档案）。 */
        val KEY_APP_LIST_ENTRY_EASING = stringPreferencesKey("app_list_entry_easing")
        /** 甩尾入场动画速度（百分比，100 = 原速；越大越慢）。 */
        val KEY_APP_LIST_ENTRY_SPEED_PERCENT = intPreferencesKey("app_list_entry_speed_percent")
        /** 重力布局：持续倾斜多久才触发自动滚动（毫秒）。 */
        val KEY_GRAVITY_TILT_HOLD_MS = intPreferencesKey("gravity_tilt_hold_ms")
        /** 重力布局：反重力方向（倾斜方向取反）。 */
        val KEY_GRAVITY_INVERTED = booleanPreferencesKey("gravity_inverted")
        /** 重力布局：持续倾斜自动滚动总开关。 */
        val KEY_GRAVITY_TILT_SCROLL_ENABLED = booleanPreferencesKey("gravity_tilt_scroll_enabled")
        /** 入场落定过冲百分比（100 = 原来的 6%）。 */
        val KEY_APP_LIST_ENTRY_OVERSHOOT = intPreferencesKey("app_list_entry_overshoot_percent")
        /** 落定回弹时长（ms，0..900）；0 = 用曲线内嵌回弹。 */
        val KEY_APP_LIST_ENTRY_OVERSHOOT_MS = intPreferencesKey("app_list_entry_overshoot_ms")
        val KEY_MOTION_PROFILE_ID = stringPreferencesKey("motion_profile_id")
        val KEY_CUSTOM_MOTION_PROFILES = stringPreferencesKey("custom_motion_profiles")
        /**
         * 布局档案库（含四种布局的默认档 + 用户副本）。
         *
         * 与动效那边只存「自定义档案」不同：布局的默认档是**可编辑**的（鱼眼滑块历来
         * 拖了就生效），所以整库都要落盘，不能只存自定义那几份。
         */
        val KEY_LAYOUT_PROFILES = stringPreferencesKey("layout_profiles")
        private val KEY_FLOW_SPACING_DISABLED = booleanPreferencesKey("flow_spacing_disabled_v1")
        /** 每种布局当前选中的档案 id，JSON 对象：{"honeycomb":"preset:honeycomb", …}。 */
        val KEY_ACTIVE_LAYOUT_PROFILE_IDS = stringPreferencesKey("active_layout_profile_ids")
        /**
         * 应用列表背景配置，单个 JSON（见 [com.flue.launcher.applist.background.AppListBackgroundJson]）。
         *
         * 存成一个 JSON 而不是五个扁平 key：这五项（模式 / 自定义色 / 模糊 / 遮罩 / 图片路径）
         * 只有整体才有意义 —— 单独一个「模糊 70%」在纯色档下毫无含义，分开存必然出现
         * 「模式已经切走了、旧模糊值还在」的半截状态。
         */
        val KEY_APP_LIST_BACKGROUND = stringPreferencesKey("app_list_background")
        val KEY_SHOW_STEP_COUNT = booleanPreferencesKey("show_step_count")
        val KEY_SHOW_NOTIFICATION = booleanPreferencesKey("show_notification")
        val KEY_SHOW_ONGOING_NOTIFICATIONS = booleanPreferencesKey("show_ongoing_notifications")
        val KEY_WATCHFACE_TAP_HAPTICS_ENABLED = booleanPreferencesKey("watchface_tap_haptics_enabled")
        val KEY_ROTARY_HAPTICS_ENABLED = booleanPreferencesKey("rotary_haptics_enabled")
        val KEY_NOTIFICATION_SETTING_MIGRATED = booleanPreferencesKey("notification_setting_migrated")
        val KEY_SHOW_WIDGET_PAGE = booleanPreferencesKey("show_widget_page")
        val KEY_SHOW_CONTROL_CENTER = booleanPreferencesKey("show_control_center")
        val KEY_SHOW_MUSIC_CONTROLS = booleanPreferencesKey("show_music_controls")
        val KEY_SHOW_MEDIA_CUSTOM_ACTIONS = booleanPreferencesKey("show_media_custom_actions")
        val KEY_SWAP_MUSIC_NOTIFICATION_COMPONENTS = booleanPreferencesKey("swap_music_notification_components")
        val KEY_DOUBLE_TAP_LOCK_SCREEN = booleanPreferencesKey("double_tap_lock_screen_enabled")
        val KEY_FACE_IGNORES_BACK_KEY = booleanPreferencesKey("face_ignores_back_key")
        /** 俯冲式启动/退出转场（镜头冲进图标后黑屏进应用）。 */
        val KEY_DIVE_TRANSITION_ENABLED = booleanPreferencesKey("dive_transition_enabled")
        /** 俯冲转场「退出」动画时长（毫秒）。 */
        val KEY_DIVE_EXIT_DURATION_MS = intPreferencesKey("dive_exit_duration_ms")
        /** 浅色模式下背景的「黑色深度」0..100。 */
        val KEY_LIGHT_BG_DARKNESS_PERCENT = intPreferencesKey("light_bg_darkness_percent")
        val KEY_POWER_MENU_BUTTON = booleanPreferencesKey("power_menu_button_enabled")
        val KEY_WATCHFACE_CHARGING_POWER_TEXT = booleanPreferencesKey("watchface_charging_power_text")
        /** 接通电源时是否弹旋转花形充电动画。默认开。 */
        val KEY_CHARGING_ANIMATION = booleanPreferencesKey("charging_animation_enabled")
        /** 充电动画期间桌面背景的模糊程度（0..100，100 = 24dp）。 */
        val KEY_CHARGING_BLUR_PERCENT = intPreferencesKey("charging_blur_percent")
        /** 充电动画里电量百分比的字号（sp）。 */
        val KEY_CHARGING_PERCENT_SIZE = intPreferencesKey("charging_percent_size_sp")
        /** 七宫菜单呼出时桌面背景的模糊程度（0..100，100 = 30dp）。 */
        val KEY_QUICK_MENU_BLUR_PERCENT = intPreferencesKey("quick_menu_blur_percent")
        val KEY_OVERLAY_BLUR_PERCENT = intPreferencesKey("overlay_blur_percent")
        val KEY_OVERLAY_BUTTON_TRANSLUCENCY = intPreferencesKey("overlay_button_translucency")
        val KEY_OVERLAY_PANEL_TINT = intPreferencesKey("overlay_panel_tint")
        val KEY_OVERLAY_BUTTON_BRIGHTNESS = intPreferencesKey("overlay_button_brightness")
        /** 七宫菜单总开关。 */
        val KEY_QUICK_MENU_ENABLED = booleanPreferencesKey("quick_menu_enabled")
        /** 菜单图标直径占屏幕短边的百分比。 */
        val KEY_QUICK_MENU_ICON_PERCENT = intPreferencesKey("quick_menu_icon_percent")
        /** 菜单图标飞入动画时长（ms）。 */
        val KEY_QUICK_MENU_FLY_MS = intPreferencesKey("quick_menu_fly_ms")
        /** 圆心那颗绑定的应用（"pkg/activity"）；空 = 用内置计算器。 */
        val KEY_QUICK_MENU_CENTER_APP = stringPreferencesKey("quick_menu_center_app")
        /** 菜单栏 6 个环上槽位各自绑定的应用（slot=componentKey，换行分隔）。 */
        val KEY_QUICK_MENU_SLOT_APPS = stringPreferencesKey("quick_menu_slot_apps")
        /** 圆心是否固定为「返回表盘」。 */
        val KEY_QUICK_MENU_CENTER_IS_BACK = booleanPreferencesKey("quick_menu_center_is_back")
        val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("onboarding_completed")
        /** 只有一个实体按键：三击电源键呼出菜单。 */
        val KEY_SINGLE_BUTTON_MODE = booleanPreferencesKey("single_button_mode")
        /** 桌面悬浮球开关（默认关）。 */
        val KEY_FLOATING_MENU_BALL = booleanPreferencesKey("floating_menu_ball")
        /** 落位后的回弹幅度（0..100，越大过冲越明显）。 */
        val KEY_QUICK_MENU_BOUNCE_PERCENT = intPreferencesKey("quick_menu_bounce_percent")
        val KEY_QUICK_MENU_BUTTON_ALPHA_PERCENT = intPreferencesKey("quick_menu_button_alpha_percent")
        /** 落位后向外侧的位移外溢（0..100）。 */
        val KEY_QUICK_MENU_OVERSHOOT_PERCENT = intPreferencesKey("quick_menu_overshoot_percent")
        val KEY_WATCHFACE_TEXT_ENTRY_ANIMATION = booleanPreferencesKey("watchface_text_entry_animation")
        val KEY_WATCHFACE_TEXT_EXIT_ANIMATION = booleanPreferencesKey("watchface_text_exit_animation")
        val KEY_WATCHFACE_STATUS_INDICATORS = booleanPreferencesKey("watchface_status_indicators")
        val KEY_WATCHFACE_DND_INDICATOR = booleanPreferencesKey("watchface_dnd_indicator")
        val KEY_WATCHFACE_BOTTOM_FADE = booleanPreferencesKey("watchface_bottom_fade_enabled")
        val KEY_WATCHFACE_LONG_PRESS_MODE = stringPreferencesKey("watchface_long_press_mode")
        val KEY_WATCHMAKER_FORCE_FILL = booleanPreferencesKey("watchmaker_force_fill")

        /**
         * App 级画布默认配置（[WatchCanvasSettings.encode] 的输出）。
         *
         * 缺省时从存量的 [KEY_WATCHMAKER_FORCE_FILL] 推导，所以升级用户看到的画面不变。
         */
        val KEY_WATCHFACE_CANVAS_DEFAULT = stringPreferencesKey("watchface_canvas_default")

        /**
         * 每表盘覆盖，`id=编码` 用换行分隔的多行文本。
         *
         * **表里有条目 = 该表盘不跟随全局默认**；「跟随」不额外存一个布尔，免得
         * 出现「followGlobal=true 却又存着一份覆盖值」这种自相矛盾的状态。
         */
        val KEY_WATCHFACE_CANVAS_OVERRIDES = stringPreferencesKey("watchface_canvas_overrides")
        val KEY_WATCHFACE_GRAVITY_PARALLAX = booleanPreferencesKey("watchface_gravity_parallax_enabled")
        /**
         * 重力景深表盘底部那层模糊背景图的开关，默认开（保持现有观感）。
         *
         * 关掉之后底下只留根 `bg_color`，和 clox 一致 —— 作者本来就叠了背景素材
         * 的表盘，两层背景叠一起会打架。
         */
        val KEY_WATCHFACE_GRAVITY_BACKDROP_BLUR =
            booleanPreferencesKey("watchface_gravity_backdrop_blur_enabled")
        val KEY_WATCHFACE_DATE_LOCALE = stringPreferencesKey("watchface_date_locale")
        val KEY_DEVICE_PRESET_APPLIED = booleanPreferencesKey("device_preset_applied")
        val KEY_HIDDEN_APPS = stringPreferencesKey("hidden_apps")
        val KEY_ICON_PACK_PACKAGE = stringPreferencesKey("icon_pack_package")
        val KEY_SELECTED_WATCHFACE_ID = stringPreferencesKey("selected_watchface_id")
        val KEY_LAST_WATCHFACE_ERROR = stringPreferencesKey("last_watchface_error")
        private val KEY_DEBUG_FORCE_MISSING_WATCHFACE = booleanPreferencesKey("debug_force_missing_watchface")
        val KEY_BUILTIN_PHOTO_PATH = stringPreferencesKey("builtin_photo_path")
        val KEY_BUILTIN_VIDEO_PATH = stringPreferencesKey("builtin_video_path")
        val KEY_PHOTO_CLOCK_POSITION = stringPreferencesKey("photo_clock_position")
        val KEY_VIDEO_CLOCK_POSITION = stringPreferencesKey("video_clock_position")
        val KEY_PHOTO_CLOCK_SIZE = intPreferencesKey("photo_clock_size")
        val KEY_VIDEO_CLOCK_SIZE = intPreferencesKey("video_clock_size")
        val KEY_PHOTO_CLOCK_BOLD = booleanPreferencesKey("photo_clock_bold")
        val KEY_VIDEO_CLOCK_BOLD = booleanPreferencesKey("video_clock_bold")
        val KEY_VIDEO_FILL_SCREEN = booleanPreferencesKey("video_fill_screen")
        val KEY_VIDEO_CLOCK_COLOR_MODE = stringPreferencesKey("video_clock_color_mode")
        val KEY_WATCHFACE_FONT_PATH = stringPreferencesKey("watchface_font_path")
        val KEY_PHOTO_CLOCK_STYLE = stringPreferencesKey("photo_clock_style")
        val KEY_VIDEO_CLOCK_STYLE = stringPreferencesKey("video_clock_style")
        val KEY_PHOTO_MD3E_SHAPE = stringPreferencesKey("photo_md3e_shape")
        val KEY_VIDEO_MD3E_SHAPE = stringPreferencesKey("video_md3e_shape")
        val KEY_PHOTO_USE_THEME_TEXT_COLOR = booleanPreferencesKey("photo_use_theme_text_color")
        val KEY_VIDEO_USE_THEME_TEXT_COLOR = booleanPreferencesKey("video_use_theme_text_color")
        val KEY_PHOTO_TEXT_COLOR = intPreferencesKey("photo_text_color")
        val KEY_VIDEO_TEXT_COLOR = intPreferencesKey("video_text_color")
        val KEY_PHOTO_MD3E_AUTO_COLORS = booleanPreferencesKey("photo_md3e_auto_colors")
        val KEY_VIDEO_MD3E_AUTO_COLORS = booleanPreferencesKey("video_md3e_auto_colors")
        val KEY_PHOTO_MD3E_TEXT_COLOR = intPreferencesKey("photo_md3e_text_color")
        val KEY_VIDEO_MD3E_TEXT_COLOR = intPreferencesKey("video_md3e_text_color")
        val KEY_PHOTO_MD3E_FACE_COLOR = intPreferencesKey("photo_md3e_face_color")
        val KEY_VIDEO_MD3E_FACE_COLOR = intPreferencesKey("video_md3e_face_color")
        val KEY_PHOTO_MD3E_HOUR_COLOR = intPreferencesKey("photo_md3e_hour_color")
        val KEY_VIDEO_MD3E_HOUR_COLOR = intPreferencesKey("video_md3e_hour_color")
        val KEY_PHOTO_MD3E_MINUTE_COLOR = intPreferencesKey("photo_md3e_minute_color")
        val KEY_VIDEO_MD3E_MINUTE_COLOR = intPreferencesKey("video_md3e_minute_color")
        val KEY_PHOTO_MD3E_SECOND_COLOR = intPreferencesKey("photo_md3e_second_color")
        val KEY_VIDEO_MD3E_SECOND_COLOR = intPreferencesKey("video_md3e_second_color")
        val KEY_PHOTO_SHOW_SECONDS = booleanPreferencesKey("photo_show_seconds")
        val KEY_VIDEO_SHOW_SECONDS = booleanPreferencesKey("video_show_seconds")
        val KEY_PHOTO_CUSTOM_TEXT = stringPreferencesKey("photo_custom_text")
        val KEY_VIDEO_CUSTOM_TEXT = stringPreferencesKey("video_custom_text")
        val KEY_BUILTIN_MANAGER_THUMBNAILS = booleanPreferencesKey("builtin_manager_thumbnails")
        val KEY_HIDE_FROM_RECENTS = booleanPreferencesKey("hide_from_recents")
        val KEY_WATCH_STORE_SEGMENTED_DOWNLOAD = booleanPreferencesKey("watch_store_segmented_download")
        val KEY_APP_LANGUAGE = stringPreferencesKey("app_language")
        val KEY_GLASS_HIGHLIGHT = booleanPreferencesKey("glass_highlight_enabled")
        val KEY_WIDGET_GLASS_HIGHLIGHT = booleanPreferencesKey("widget_glass_highlight_enabled")
        val KEY_SIDE_SCREEN_WIDGETS = stringPreferencesKey("side_screen_widgets")
        val KEY_SIDE_SCREEN_SHORTCUT_ROWS = intPreferencesKey("side_screen_shortcut_rows")
        val KEY_SIDE_SCREEN_SHORTCUT_COLS = intPreferencesKey("side_screen_shortcut_cols")
        private const val SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY = 12
        private const val APP_LIST_LEFT_SAFE_INSET_MAX_PERCENT = 50

        private fun normalizeEdgeBlurTenths(value: Int): Int {
            return ((value.coerceIn(5, 50) / 5f).roundToInt() * 5).coerceIn(5, 50)
        }

        private fun normalizeEdgeBlurTenths(value: Float): Int {
            return ((value.coerceIn(0.5f, 5f) * 2f).roundToInt() * 5).coerceIn(5, 50)
        }

        private fun normalizeLeftSafeInsetPercent(value: Int): Int {
            return ((value.coerceIn(0, APP_LIST_LEFT_SAFE_INSET_MAX_PERCENT) / 5f).roundToInt() * 5)
                .coerceIn(0, APP_LIST_LEFT_SAFE_INSET_MAX_PERCENT)
        }

        private fun normalizeAppListScalePercent(value: Int): Int {
            val clamped = value.coerceIn(50, 200)
            if (clamped == 200) return 200
            return ((clamped / 10) * 10).coerceIn(50, 200)
        }

        private fun normalizeGlobalUiScalePercent(value: Int): Int {
            return ((value.coerceIn(50, 150) / 5f).roundToInt() * 5).coerceIn(50, 150)
        }

    }

    private val store = application.dataStore
    private val repositories = FlueApplication.repositories(application)
    private val appRepository = repositories.appRepository

    val allApps: StateFlow<List<AppInfo>> = appRepository.allApps
    val allSelectableApps: StateFlow<List<AppInfo>> = appRepository.allSelectableApps
    val apps: StateFlow<List<AppInfo>> = appRepository.apps
    private val _openFolder = MutableStateFlow<AppInfo?>(null)
    val openFolder: StateFlow<AppInfo?> = _openFolder.asStateFlow()
    private val _openFolderItems = MutableStateFlow<List<AppInfo>>(emptyList())
    val openFolderItems: StateFlow<List<AppInfo>> = _openFolderItems.asStateFlow()
    private val _screenState = MutableStateFlow(ScreenState.Face)
    /** 导航来的上一个界面：返回键逐级回退用。 */
    private val screenBackStack = ArrayDeque<ScreenState>()
    val screenState: StateFlow<ScreenState> = _screenState.asStateFlow()
    private val _launcherInteractive = MutableStateFlow(true)
    val launcherInteractive: StateFlow<Boolean> = _launcherInteractive.asStateFlow()

    private val _layoutMode = MutableStateFlow(LayoutMode.Honeycomb)
    val layoutMode: StateFlow<LayoutMode> = _layoutMode.asStateFlow()
    private val _themeMode = repositories.sharedState.themeMode
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _widgetCardColorMode = MutableStateFlow(0)
    val widgetCardColorMode: StateFlow<Int> = _widgetCardColorMode.asStateFlow()

    fun setWidgetCardColorMode(mode: Int) {
        val value = mode.coerceIn(0, 3)
        if (_widgetCardColorMode.value == value) return
        _widgetCardColorMode.value = value
        persist { store.edit { it[KEY_WIDGET_CARD_COLOR_MODE] = value } }
    }

    private val _settingsThemeMode = MutableStateFlow(ThemeMode.LIGHT)
    val settingsThemeMode: StateFlow<ThemeMode> = _settingsThemeMode.asStateFlow()

    fun setSettingsThemeMode(mode: ThemeMode) {
        if (_settingsThemeMode.value == mode) return
        _settingsThemeMode.value = mode
        repositories.applicationScope.launch {
            store.edit { it[KEY_SETTINGS_THEME_MODE] = mode.name }
        }
    }
    private val _transitionMotion = MutableStateFlow(FlueTransitionMotion.Default)
    val transitionMotion: StateFlow<FlueTransitionMotion> = _transitionMotion.asStateFlow()
    private val _uiStyle = repositories.sharedState.uiStyle
    val uiStyle: StateFlow<UiStyle> = _uiStyle.asStateFlow()

    private val _themePalette = repositories.sharedState.themePalette
    val themePalette: StateFlow<ThemePalette> = _themePalette.asStateFlow()
    private val _sideScreenEnabled = MutableStateFlow(true)
    val sideScreenEnabled: StateFlow<Boolean> = _sideScreenEnabled.asStateFlow()
    private val _sideScreenShortcutRows = MutableStateFlow(2)
    val sideScreenShortcutRows: StateFlow<Int> = _sideScreenShortcutRows.asStateFlow()
    private val _sideScreenShortcutCols = MutableStateFlow(4)
    val sideScreenShortcutCols: StateFlow<Int> = _sideScreenShortcutCols.asStateFlow()
    private val _sideScreenShortcuts = MutableStateFlow(List(SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY) { null as String? })
    val sideScreenShortcuts: StateFlow<List<String?>> = _sideScreenShortcuts.asStateFlow()

    private val _sideScreenWidgetSlots = MutableStateFlow(emptyList<String?>())
    val sideScreenWidgetSlots: StateFlow<List<String?>> = _sideScreenWidgetSlots.asStateFlow()

    fun setWidgetSlot(slotIndex: Int, slotValue: String?) {
        if (slotIndex < 0) return
        val normalizedValue = slotValue?.takeIf { it.isNotBlank() }
        val next = _sideScreenWidgetSlots.value.toMutableList()
        when {
            slotIndex < next.size && normalizedValue == null -> next.removeAt(slotIndex)
            slotIndex < next.size -> next[slotIndex] = normalizedValue
            slotIndex == next.size && normalizedValue != null -> next.add(normalizedValue)
            else -> return
        }
        updateSideScreenWidgets(next)
    }

    fun removeWidgetSlot(slotIndex: Int) {
        if (slotIndex !in _sideScreenWidgetSlots.value.indices) return
        val next = _sideScreenWidgetSlots.value.toMutableList().apply { removeAt(slotIndex) }
        updateSideScreenWidgets(next)
    }

    fun swapWidgetSlots(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        val current = _sideScreenWidgetSlots.value
        if (fromIndex !in current.indices || toIndex !in 0..current.size) return
        val next = current.toMutableList()
        val item = next.removeAt(fromIndex)
        val insertIndex = if (toIndex > fromIndex) toIndex - 1 else toIndex
        next.add(insertIndex.coerceIn(0, next.size), item)
        updateSideScreenWidgets(next)
    }

    private fun updateSideScreenWidgets(widgets: List<String?>) {
        val normalized = widgets.mapNotNull { value -> value?.takeIf { it.isNotBlank() } }
        _sideScreenWidgetSlots.value = normalized
        persist {
            store.edit { prefs ->
                val serialized = serializeSideScreenWidgets(normalized)
                if (serialized.isEmpty()) {
                    prefs.remove(KEY_SIDE_SCREEN_WIDGETS)
                } else {
                    prefs[KEY_SIDE_SCREEN_WIDGETS] = serialized
                }
            }
        }
    }

    fun setSideScreenShortcutRows(rows: Int) {
        _sideScreenShortcutRows.value = rows.coerceIn(1, 3)
        val savedValue = _sideScreenShortcutRows.value
        persistDebounced("side_screen_shortcut_rows") { store.edit { it[KEY_SIDE_SCREEN_SHORTCUT_ROWS] = savedValue } }
    }

    fun setSideScreenShortcutCols(cols: Int) {
        _sideScreenShortcutCols.value = cols.coerceIn(2, 4)
        val savedValue = _sideScreenShortcutCols.value
        persistDebounced("side_screen_shortcut_cols") { store.edit { it[KEY_SIDE_SCREEN_SHORTCUT_COLS] = savedValue } }
    }

    private val _blurEnabled = MutableStateFlow(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
    val blurEnabled: StateFlow<Boolean> = _blurEnabled.asStateFlow()

    private val _edgeBlurEnabled = MutableStateFlow(false)
    val edgeBlurEnabled: StateFlow<Boolean> = _edgeBlurEnabled.asStateFlow()

    private val _lowResIcons = MutableStateFlow(false)
    val lowResIcons: StateFlow<Boolean> = _lowResIcons.asStateFlow()

    private val _animationOverrideEnabled = MutableStateFlow(true)
    val animationOverrideEnabled: StateFlow<Boolean> = _animationOverrideEnabled.asStateFlow()

    private val _splashDelay = MutableStateFlow(500)
    val splashDelay: StateFlow<Int> = _splashDelay.asStateFlow()
    private val _directLaunchAppListEnabled = MutableStateFlow(false)
    val directLaunchAppListEnabled: StateFlow<Boolean> = _directLaunchAppListEnabled.asStateFlow()
    private val _directLaunchAppListPreferenceLoaded = MutableStateFlow(false)
    val directLaunchAppListPreferenceLoaded: StateFlow<Boolean> =
        _directLaunchAppListPreferenceLoaded.asStateFlow()

    private val _appOrder = MutableStateFlow<List<String>>(emptyList())
    val appOrder: StateFlow<List<String>> = _appOrder.asStateFlow()

    private val _honeycombCols = MutableStateFlow(3)
    val honeycombCols: StateFlow<Int> = _honeycombCols.asStateFlow()
    private val _legacyCircularIcons = MutableStateFlow(true)
    val legacyCircularIcons: StateFlow<Boolean> = _legacyCircularIcons.asStateFlow()

    private val _honeycombTopBlur = MutableStateFlow(4)
    val honeycombTopBlur: StateFlow<Int> = _honeycombTopBlur.asStateFlow()

    private val _honeycombBottomBlur = MutableStateFlow(4)
    val honeycombBottomBlur: StateFlow<Int> = _honeycombBottomBlur.asStateFlow()
    private val _honeycombEdgeBlurRadius = MutableStateFlow(4f)
    val honeycombEdgeBlurRadius: StateFlow<Float> = _honeycombEdgeBlurRadius.asStateFlow()

    // 顶部渐隐范围出厂 0dp（老师要求默认不渐隐）。
    private val _honeycombTopFade = MutableStateFlow(0)
    val honeycombTopFade: StateFlow<Int> = _honeycombTopFade.asStateFlow()

    // 底部渐隐范围出厂 0dp。
    private val _honeycombBottomFade = MutableStateFlow(0)
    val honeycombBottomFade: StateFlow<Int> = _honeycombBottomFade.asStateFlow()

    private val _appListFisheyeEnabled = MutableStateFlow(true)
    val appListFisheyeEnabled: StateFlow<Boolean> = _appListFisheyeEnabled.asStateFlow()
    // MD3 顶部鱼眼是额外效果，默认关闭；底部鱼眼仍由总开关控制。
    private val _materialHoneycombTopFisheyeEnabled = MutableStateFlow(false)
    val materialHoneycombTopFisheyeEnabled: StateFlow<Boolean> = _materialHoneycombTopFisheyeEnabled.asStateFlow()
    private val _appListFisheyeRangeRows = MutableStateFlow(3)
    val appListFisheyeRangeRows: StateFlow<Int> = _appListFisheyeRangeRows.asStateFlow()
    private val _appListFisheyeStrengthPercent = MutableStateFlow(140)
    val appListFisheyeStrengthPercent: StateFlow<Int> = _appListFisheyeStrengthPercent.asStateFlow()
    private val _appListEdgeSpacingCompressionEnabled = MutableStateFlow(true)
    val appListEdgeSpacingCompressionEnabled: StateFlow<Boolean> =
        _appListEdgeSpacingCompressionEnabled.asStateFlow()
    private val _appListLeftSafeInsetPercent = MutableStateFlow(0)
    val appListLeftSafeInsetPercent: StateFlow<Int> = _appListLeftSafeInsetPercent.asStateFlow()

    // ---- 布局档案（鱼眼六项 + 心流两项，按布局分开存）------------------------
    //
    // 上面那六个 flow **不再是**真值所在，它们现在是「当前生效档案」的投影：
    // 读取点有一百多处（LauncherActivity / SettingsActivity / 原生列表配置），
    // 全改成读档案对象要动一大片，而投影让它们一行都不用改。
    // 写入一律走 updateActiveLayoutProfile()，然后由 applyActiveLayoutProfile()
    // 把值推回投影 —— 单向流，不存在两份真值互相打架。
    private val _layoutProfiles = MutableStateFlow(FlueLayoutProfiles.builtIns)
    val layoutProfiles: StateFlow<List<FlueLayoutProfile>> = _layoutProfiles.asStateFlow()
    private var activeLayoutProfileIds: Map<LayoutMode, String> =
        FlueLayoutProfiles.builtIns.associate { it.layoutMode to it.id }
    private val _activeLayoutProfile = MutableStateFlow(FlueLayoutProfiles.Honeycomb)
    val activeLayoutProfile: StateFlow<FlueLayoutProfile> = _activeLayoutProfile.asStateFlow()
    /** 心流月牙弧度（占上限鼓出量的百分比）。投影自当前档案。 */
    private val _appListFlowCrescentBulgePercent =
        MutableStateFlow(FlueLayoutProfiles.Flow.crescentBulgePercent)
    val appListFlowCrescentBulgePercent: StateFlow<Int> =
        _appListFlowCrescentBulgePercent.asStateFlow()
    /** 心流月牙是否朝右。投影自当前档案。 */
    private val _appListFlowCrescentToRight = MutableStateFlow(true)
    val appListFlowCrescentToRight: StateFlow<Boolean> =
        _appListFlowCrescentToRight.asStateFlow()
    /**
     * 应用列表背景配置。整份一起存、一起读（见 [KEY_APP_LIST_BACKGROUND]）。
     *
     * 默认 [AppListBackgroundConfig.Default] 就是「纯色跟随系统」，与这个功能加进来之前
     * 逐位相同 —— 加选项不改默认观感。
     */
    private val _appListBackground = MutableStateFlow(AppListBackgroundConfig.Default)
    val appListBackground: StateFlow<AppListBackgroundConfig> = _appListBackground.asStateFlow()
    private val _appListScalePercent = MutableStateFlow(120)
    val appListScalePercent: StateFlow<Int> = _appListScalePercent.asStateFlow()
    private val _globalUiScalePercent = MutableStateFlow(100)
    val globalUiScalePercent: StateFlow<Int> = _globalUiScalePercent.asStateFlow()
    private val _overlayMaskCornerRadiusDp = MutableStateFlow(DEFAULT_OVERLAY_MASK_CORNER_RADIUS_DP)
    val overlayMaskCornerRadiusDp: StateFlow<Int> = _overlayMaskCornerRadiusDp.asStateFlow()
    private val _edgeGlowCornerRadiusDp = MutableStateFlow(DEFAULT_EDGE_GLOW_CORNER_RADIUS_DP)
    val edgeGlowCornerRadiusDp: StateFlow<Int> = _edgeGlowCornerRadiusDp.asStateFlow()

    /** 手写字母 → 应用组件（"pkg/activity"）。 */
    private val _handwritingMap = MutableStateFlow<Map<Char, String>>(emptyMap())
    val handwritingMap: StateFlow<Map<Char, String>> = _handwritingMap.asStateFlow()

    // 出厂：F9 单击 = 菜单，F9 双击 = 光效（和之前的侧键习惯一致）。
    private val _menuTriggerKeycode = MutableStateFlow(android.view.KeyEvent.KEYCODE_F9)
    val menuTriggerKeycode: StateFlow<Int> = _menuTriggerKeycode.asStateFlow()

    private val _effectTriggerKeycode = MutableStateFlow(android.view.KeyEvent.KEYCODE_F9)
    val effectTriggerKeycode: StateFlow<Int> = _effectTriggerKeycode.asStateFlow()

    private val _lockEnabled = MutableStateFlow(false)
    val lockEnabled: StateFlow<Boolean> = _lockEnabled.asStateFlow()
    private val _lockType = MutableStateFlow(com.flue.launcher.ui.lock.LockType.PIN)
    val lockType: StateFlow<com.flue.launcher.ui.lock.LockType> = _lockType.asStateFlow()
    private val _lockSecretHash = MutableStateFlow("")
    /** 是否已经设过密码（用来决定「启用」开关能不能打开）。 */
    private val _lockConfigured = MutableStateFlow(false)
    val lockConfigured: StateFlow<Boolean> = _lockConfigured.asStateFlow()
    /** B 密码的哈希（空 = 没启用 B 密码）。 */
    private val _lockSecretB = MutableStateFlow("")
    private val _lockSecretBConfigured = MutableStateFlow(false)
    val lockSecretBConfigured: StateFlow<Boolean> = _lockSecretBConfigured.asStateFlow()

    /** B 界面要隐藏的应用包名。 */
    private val _bHiddenApps = MutableStateFlow<Set<String>>(emptySet())
    val bHiddenApps: StateFlow<Set<String>> = _bHiddenApps.asStateFlow()
    /** 当前是否处于 B 密码解锁后的「精简界面」。 */
    private val _bModeActive = MutableStateFlow(false)
    val bModeActive: StateFlow<Boolean> = _bModeActive.asStateFlow()

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    /** 输错密码的那一下（UI 用来抖一下并提示）。 */
    private val _lockErrorPulse = MutableStateFlow(false)
    val lockErrorPulse: StateFlow<Boolean> = _lockErrorPulse.asStateFlow()

    /** 从锁屏界面提交明文；成功返回 true。 */
    fun tryUnlock(input: String): Boolean {
        val ok = unlock(input)
        _lockErrorPulse.value = !ok
        return ok
    }

    private val _menuTriggerGesture = MutableStateFlow(TriggerGesture.DOUBLE)
    val menuTriggerGesture: StateFlow<TriggerGesture> = _menuTriggerGesture.asStateFlow()

    private val _effectTriggerGesture = MutableStateFlow(TriggerGesture.LONG)
    val effectTriggerGesture: StateFlow<TriggerGesture> = _effectTriggerGesture.asStateFlow()

    /** 充电动画用圆形描边样式（false = 原来的花形）。 */
    private val _chargingRingStyle = MutableStateFlow(false)
    val chargingRingStyle: StateFlow<Boolean> = _chargingRingStyle.asStateFlow()

    /** 首次启动的「新版本已发布」提示。 */
    private val _showUpdatePrompt = MutableStateFlow(false)
    val showUpdatePrompt: StateFlow<Boolean> = _showUpdatePrompt.asStateFlow()
    private val _appListWatchFaceColors = MutableStateFlow(false)
    val appListWatchFaceColors: StateFlow<Boolean> = _appListWatchFaceColors.asStateFlow()
    private val _appListRowBorderEnabled = MutableStateFlow(false)
    val appListRowBorderEnabled: StateFlow<Boolean> = _appListRowBorderEnabled.asStateFlow()
    // 新安装默认关闭；已有 DataStore 值仍按用户选择读取。
    private val _appListGridIconPlateEnabled = MutableStateFlow(false)
    val appListGridIconPlateEnabled: StateFlow<Boolean> = _appListGridIconPlateEnabled.asStateFlow()
    private val _appListFoldersEnabled = MutableStateFlow(true)
    val appListFoldersEnabled: StateFlow<Boolean> = _appListFoldersEnabled.asStateFlow()
    /** 屏幕右侧滑动进度指示器。老师指定默认开。 */
    private val _appListScrollIndicatorEnabled = MutableStateFlow(false)
    val appListScrollIndicatorEnabled: StateFlow<Boolean> =
        _appListScrollIndicatorEnabled.asStateFlow()
    /** 贴边对齐：新安装默认关闭，避免悄悄改变既有观感。 */
    private val _appListEdgeAlignEnabled = MutableStateFlow(true)
    val appListEdgeAlignEnabled: StateFlow<Boolean> = _appListEdgeAlignEnabled.asStateFlow()
    private val _musicTextSwitchAnimation = MutableStateFlow(MusicTextSwitchAnimations.DEFAULT_ID)
    val musicTextSwitchAnimation: StateFlow<String> = _musicTextSwitchAnimation.asStateFlow()
    private val _iconShadowEnabled = MutableStateFlow(true)
    val iconShadowEnabled: StateFlow<Boolean> = _iconShadowEnabled.asStateFlow()
    private val _appListReturnShrinkEnabled = MutableStateFlow(true)
    val appListReturnShrinkEnabled: StateFlow<Boolean> = _appListReturnShrinkEnabled.asStateFlow()
    // 表盘收缩效果默认开启；用户仍可在显示设置中独立关闭。
    private val _faceReturnShrinkEnabled = MutableStateFlow(true)
    val faceReturnShrinkEnabled: StateFlow<Boolean> = _faceReturnShrinkEnabled.asStateFlow()
    // 还原 watchOS 三段式之前的老转场（表盘 2.5 倍冲脸 / 列表缩点退场）。
    private val _legacyAppListTransitionEnabled = MutableStateFlow(true)
    val legacyAppListTransitionEnabled: StateFlow<Boolean> = _legacyAppListTransitionEnabled.asStateFlow()
    // 从应用返回应用列表时重播逐行上浮入场。默认关；仅在关闭
    // 「应用列表收缩动画」时在设置里展示（老师指定的联动规则）。
    private val _appListReturnIconFloatEnabled = MutableStateFlow(false)
    val appListReturnIconFloatEnabled: StateFlow<Boolean> = _appListReturnIconFloatEnabled.asStateFlow()
    private val _reduceDynamicEffects = MutableStateFlow(false)
    val reduceDynamicEffects: StateFlow<Boolean> = _reduceDynamicEffects.asStateFlow()
    private val _screenShapeOverride = MutableStateFlow(FlueScreenShape.SQUARE)
    val screenShapeOverride: StateFlow<FlueScreenShape> = _screenShapeOverride.asStateFlow()
    // 甩尾入场默认关闭；已有 DataStore 值仍按用户选择读取。
    private val _appListEntrySpeedPercent = MutableStateFlow(DEFAULT_APP_LIST_ENTRY_SPEED_PERCENT)
    val appListEntrySpeedPercent: StateFlow<Int> = _appListEntrySpeedPercent.asStateFlow()

    private val _appListStaggerEnabled = MutableStateFlow(true)
    private val _gravityTiltScrollEnabled = MutableStateFlow(true)
    val gravityTiltScrollEnabled: StateFlow<Boolean> = _gravityTiltScrollEnabled.asStateFlow()

    fun setGravityTiltScrollEnabled(enabled: Boolean) {
        if (_gravityTiltScrollEnabled.value == enabled) return
        _gravityTiltScrollEnabled.value = enabled
        persist { store.edit { it[KEY_GRAVITY_TILT_SCROLL_ENABLED] = enabled } }
    }

    private val _gravityInverted = MutableStateFlow(false)
    val gravityInverted: StateFlow<Boolean> = _gravityInverted.asStateFlow()

    fun setGravityInverted(inverted: Boolean) {
        if (_gravityInverted.value == inverted) return
        _gravityInverted.value = inverted
        persist { store.edit { it[KEY_GRAVITY_INVERTED] = inverted } }
    }

    private val _gravityTiltHoldMs = MutableStateFlow(DEFAULT_GRAVITY_TILT_HOLD_MS)
    val gravityTiltHoldMs: StateFlow<Int> = _gravityTiltHoldMs.asStateFlow()

    fun setGravityTiltHoldMs(ms: Int) {
        val value = ms.coerceIn(MIN_GRAVITY_TILT_HOLD_MS, MAX_GRAVITY_TILT_HOLD_MS)
        if (_gravityTiltHoldMs.value == value) return
        _gravityTiltHoldMs.value = value
        persist { store.edit { it[KEY_GRAVITY_TILT_HOLD_MS] = value } }
    }

    private val _appListEntryOvershootMs = MutableStateFlow(DEFAULT_APP_LIST_ENTRY_OVERSHOOT_MS)
    val appListEntryOvershootMs: StateFlow<Int> = _appListEntryOvershootMs.asStateFlow()

    fun setAppListEntryOvershootMs(ms: Int) {
        val value = ms.coerceIn(0, MAX_APP_LIST_ENTRY_OVERSHOOT_MS)
        if (_appListEntryOvershootMs.value == value) return
        _appListEntryOvershootMs.value = value
        persist { store.edit { it[KEY_APP_LIST_ENTRY_OVERSHOOT_MS] = value } }
    }

    private val _appListEntryOvershootPercent = MutableStateFlow(DEFAULT_APP_LIST_ENTRY_OVERSHOOT_PERCENT)
    val appListEntryOvershootPercent: StateFlow<Int> = _appListEntryOvershootPercent.asStateFlow()

    fun setAppListEntryOvershootPercent(percent: Int) {
        val value = percent.coerceIn(0, 500)
        if (_appListEntryOvershootPercent.value == value) return
        _appListEntryOvershootPercent.value = value
        persist { store.edit { it[KEY_APP_LIST_ENTRY_OVERSHOOT] = value } }
    }

    private val _appListEdgeShrinkEnabled = MutableStateFlow(true)
    val appListEdgeShrinkEnabled: StateFlow<Boolean> = _appListEdgeShrinkEnabled.asStateFlow()
    private val _appListEdgeShrinkDp = MutableStateFlow(DEFAULT_APP_LIST_EDGE_SHRINK_DP)
    val appListEdgeShrinkDp: StateFlow<Int> = _appListEdgeShrinkDp.asStateFlow()
    private val _iconOverlayLayouts = MutableStateFlow<Set<String>>(emptySet())
    val iconOverlayLayouts: StateFlow<Set<String>> = _iconOverlayLayouts.asStateFlow()

    /** 按布局单独开关图标装饰。 */
    fun setIconOverlayForLayout(layout: String, enabled: Boolean) {
        val next = if (enabled) _iconOverlayLayouts.value + layout else _iconOverlayLayouts.value - layout
        if (next == _iconOverlayLayouts.value) return
        _iconOverlayLayouts.value = next
        persist { store.edit { it[KEY_ICON_OVERLAY_LAYOUTS] = next } }
    }

    private val _appListEdgeShrinkEndDp = MutableStateFlow(DEFAULT_APP_LIST_EDGE_SHRINK_END_DP)
    val appListEdgeShrinkEndDp: StateFlow<Int> = _appListEdgeShrinkEndDp.asStateFlow()
    private val _appListEdgeTailTop = MutableStateFlow(DEFAULT_APP_LIST_EDGE_TAIL_PERCENT)
    val appListEdgeTailTop: StateFlow<Int> = _appListEdgeTailTop.asStateFlow()
    private val _appListEdgeTailBottom = MutableStateFlow(DEFAULT_APP_LIST_EDGE_TAIL_PERCENT)
    val appListEdgeTailBottom: StateFlow<Int> = _appListEdgeTailBottom.asStateFlow()

    fun setAppListEdgeTailTop(percent: Int) {
        val value = percent.coerceIn(0, MAX_APP_LIST_EDGE_TAIL_PERCENT)
        if (_appListEdgeTailTop.value == value) return
        _appListEdgeTailTop.value = value
        persist { store.edit { it[KEY_APP_LIST_EDGE_TAIL_TOP] = value } }
    }

    fun setAppListEdgeTailBottom(percent: Int) {
        val value = percent.coerceIn(0, MAX_APP_LIST_EDGE_TAIL_PERCENT)
        if (_appListEdgeTailBottom.value == value) return
        _appListEdgeTailBottom.value = value
        persist { store.edit { it[KEY_APP_LIST_EDGE_TAIL_BOTTOM] = value } }
    }

    fun setAppListEdgeShrinkEndDp(dp: Int) {
        val value = dp.coerceIn(MIN_APP_LIST_EDGE_SHRINK_END_DP, MAX_APP_LIST_EDGE_SHRINK_END_DP)
        if (_appListEdgeShrinkEndDp.value == value) return
        _appListEdgeShrinkEndDp.value = value
        persist { store.edit { it[KEY_APP_LIST_EDGE_SHRINK_END_DP] = value } }
    }

    fun setAppListEdgeShrinkEnabled(enabled: Boolean) {
        if (_appListEdgeShrinkEnabled.value == enabled) return
        _appListEdgeShrinkEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_EDGE_SHRINK] = enabled } }
    }

    fun setAppListEdgeShrinkDp(dp: Int) {
        val value = dp.coerceIn(MIN_APP_LIST_EDGE_SHRINK_DP, MAX_APP_LIST_EDGE_SHRINK_DP)
        if (_appListEdgeShrinkDp.value == value) return
        _appListEdgeShrinkDp.value = value
        persist { store.edit { it[KEY_APP_LIST_EDGE_SHRINK_DP] = value } }
    }

    private val _appListStaggerStrengthPercent = MutableStateFlow(DEFAULT_APP_LIST_STAGGER_STRENGTH_PERCENT)
    val appListStaggerStrengthPercent: StateFlow<Int> = _appListStaggerStrengthPercent.asStateFlow()
    private val _appListEntryEasing =
        MutableStateFlow(com.flue.launcher.applist.nativeview.NativeEntryEasing.PROFILE)
    val appListEntryEasing: StateFlow<com.flue.launcher.applist.nativeview.NativeEntryEasing> =
        _appListEntryEasing.asStateFlow()

    fun setAppListStaggerStrengthPercent(percent: Int) {
        val value = percent.coerceIn(0, 900)
        if (_appListStaggerStrengthPercent.value == value) return
        _appListStaggerStrengthPercent.value = value
        persist { store.edit { it[KEY_APP_LIST_STAGGER_STRENGTH] = value } }
    }

    fun setAppListEntryEasing(easing: com.flue.launcher.applist.nativeview.NativeEntryEasing) {
        if (_appListEntryEasing.value == easing) return
        _appListEntryEasing.value = easing
        persist { store.edit { it[KEY_APP_LIST_ENTRY_EASING] = easing.name } }
    }
    val appListStaggerEnabled: StateFlow<Boolean> = _appListStaggerEnabled.asStateFlow()
    // 默认档是「柔和」（Gentle），所有 UI 风格共用同一条曲线 —— 以前这里是「跟随风格」，
    // 初值要看当前风格，那一档已按老师要求删掉。
    private val _motionProfiles = MutableStateFlow(FlueMotionProfiles.builtIns)
    val motionProfiles: StateFlow<List<FlueMotionProfile>> = _motionProfiles.asStateFlow()
    private val _activeMotionProfile = MutableStateFlow(FlueMotionProfiles.Gentle)
    val activeMotionProfile: StateFlow<FlueMotionProfile> = _activeMotionProfile.asStateFlow()
    // 老师指定：步数显示默认关。
    private val _showStepCount = MutableStateFlow(false)
    val showStepCount: StateFlow<Boolean> = _showStepCount.asStateFlow()

    private val _splashIcon = MutableStateFlow(true)
    val splashIcon: StateFlow<Boolean> = _splashIcon.asStateFlow()

    private val _showNotification = MutableStateFlow(true)
    val showNotification: StateFlow<Boolean> = _showNotification.asStateFlow()
    private val _showOngoingNotifications = MutableStateFlow(false)
    val showOngoingNotifications: StateFlow<Boolean> = _showOngoingNotifications.asStateFlow()
    private val _watchFaceTapHapticsEnabled = MutableStateFlow(true)
    val watchFaceTapHapticsEnabled: StateFlow<Boolean> = _watchFaceTapHapticsEnabled.asStateFlow()

    private val _rotaryHapticsEnabled = MutableStateFlow(true)
    val rotaryHapticsEnabled: StateFlow<Boolean> = _rotaryHapticsEnabled.asStateFlow()
    private val _showWidgetPage = MutableStateFlow(true)
    val showWidgetPage: StateFlow<Boolean> = _showWidgetPage.asStateFlow()
    private val _showControlCenter = MutableStateFlow(true)
    val showControlCenter: StateFlow<Boolean> = _showControlCenter.asStateFlow()
    private val _showMusicControls = MutableStateFlow(true)
    val showMusicControls: StateFlow<Boolean> = _showMusicControls.asStateFlow()
    private val _showMediaCustomActions = MutableStateFlow(true)
    val showMediaCustomActions: StateFlow<Boolean> = _showMediaCustomActions.asStateFlow()
    private val _swapMusicNotificationComponents = MutableStateFlow(true)
    val swapMusicNotificationComponents: StateFlow<Boolean> = _swapMusicNotificationComponents.asStateFlow()
    private val _doubleTapLockScreenEnabled = MutableStateFlow(false)
    val doubleTapLockScreenEnabled: StateFlow<Boolean> = _doubleTapLockScreenEnabled.asStateFlow()

    /**
     * 表盘不响应返回键（米兔手表适配）。
     *
     * 米兔手表把「从左往右滑」这个手势直接映射成系统返回键。而这正是 Flue 拉开负一屏
     * 的手势，于是每次划开负一屏，刚拉出来就被那一记返回给关掉了 —— 手势和按键是同一
     * 个物理动作，在应用层分不开。唯一能做的是让表盘侧忽略这记返回。
     *
     * 默认关：只有米兔这类会做手势→按键映射的机型需要，其他机型开了反而让返回键失灵。
     */
    private val _lightBackgroundDarknessPercent = MutableStateFlow(0)
    val lightBackgroundDarknessPercent: StateFlow<Int> =
        _lightBackgroundDarknessPercent.asStateFlow()

    fun setLightBackgroundDarknessPercent(percent: Int) {
        val value = percent.coerceIn(0, 100)
        if (_lightBackgroundDarknessPercent.value == value) return
        _lightBackgroundDarknessPercent.value = value
        persist { store.edit { it[KEY_LIGHT_BG_DARKNESS_PERCENT] = value } }
    }

    private val _diveExitDurationMs = MutableStateFlow(DEFAULT_DIVE_EXIT_DURATION_MS)
    val diveExitDurationMs: StateFlow<Int> = _diveExitDurationMs.asStateFlow()

    fun setDiveExitDurationMs(ms: Int) {
        val value = ms.coerceIn(MIN_DIVE_EXIT_DURATION_MS, MAX_DIVE_EXIT_DURATION_MS)
        if (_diveExitDurationMs.value == value) return
        _diveExitDurationMs.value = value
        persist { store.edit { it[KEY_DIVE_EXIT_DURATION_MS] = value } }
    }

    private val _diveTransitionEnabled = MutableStateFlow(false)
    val diveTransitionEnabled: StateFlow<Boolean> = _diveTransitionEnabled.asStateFlow()

    fun setDiveTransitionEnabled(enabled: Boolean) {
        if (_diveTransitionEnabled.value == enabled) return
        _diveTransitionEnabled.value = enabled
        persist { store.edit { it[KEY_DIVE_TRANSITION_ENABLED] = enabled } }
    }

    private val _faceIgnoresBackKey = MutableStateFlow(false)
    val faceIgnoresBackKey: StateFlow<Boolean> = _faceIgnoresBackKey.asStateFlow()
    private val _powerMenuButtonEnabled = MutableStateFlow(false)
    val powerMenuButtonEnabled: StateFlow<Boolean> = _powerMenuButtonEnabled.asStateFlow()
    private val _watchFaceChargingPowerText = MutableStateFlow(true)
    val watchFaceChargingPowerText: StateFlow<Boolean> = _watchFaceChargingPowerText.asStateFlow()

    private val _chargingAnimationEnabled = MutableStateFlow(false)
    val chargingAnimationEnabled: StateFlow<Boolean> = _chargingAnimationEnabled.asStateFlow()

    private val _chargingBlurPercent = MutableStateFlow(DEFAULT_CHARGING_BLUR_PERCENT)
    val chargingBlurPercent: StateFlow<Int> = _chargingBlurPercent.asStateFlow()

    private val _chargingPercentSize = MutableStateFlow(DEFAULT_CHARGING_PERCENT_SIZE)
    val chargingPercentSize: StateFlow<Int> = _chargingPercentSize.asStateFlow()

    private val _overlayPanelTint = MutableStateFlow(DEFAULT_OVERLAY_PANEL_TINT_PERCENT)
    val overlayPanelTint: StateFlow<Int> = _overlayPanelTint.asStateFlow()

    fun setOverlayPanelTint(percent: Int) {
        val value = percent.coerceIn(0, 100)
        if (_overlayPanelTint.value == value) return
        _overlayPanelTint.value = value
        persist { store.edit { it[KEY_OVERLAY_PANEL_TINT] = value } }
    }

    private val _overlayButtonBrightness = MutableStateFlow(DEFAULT_OVERLAY_BUTTON_BRIGHTNESS_PERCENT)
    val overlayButtonBrightness: StateFlow<Int> = _overlayButtonBrightness.asStateFlow()

    fun setOverlayButtonBrightness(percent: Int) {
        val value = percent.coerceIn(20, 100)
        if (_overlayButtonBrightness.value == value) return
        _overlayButtonBrightness.value = value
        persist { store.edit { it[KEY_OVERLAY_BUTTON_BRIGHTNESS] = value } }
    }

    private val _overlayButtonTranslucency =
        MutableStateFlow(DEFAULT_OVERLAY_BUTTON_TRANSLUCENCY_PERCENT)
    val overlayButtonTranslucency: StateFlow<Int> = _overlayButtonTranslucency.asStateFlow()

    fun setOverlayButtonTranslucency(percent: Int) {
        val value = percent.coerceIn(0, 100)
        if (_overlayButtonTranslucency.value == value) return
        _overlayButtonTranslucency.value = value
        persist { store.edit { it[KEY_OVERLAY_BUTTON_TRANSLUCENCY] = value } }
    }

    private val _overlayBlurPercent = MutableStateFlow(DEFAULT_OVERLAY_BLUR_PERCENT)
    val overlayBlurPercent: StateFlow<Int> = _overlayBlurPercent.asStateFlow()

    fun setOverlayBlurPercent(percent: Int) {
        val value = percent.coerceIn(0, MAX_OVERLAY_BLUR_PERCENT)
        if (_overlayBlurPercent.value == value) return
        _overlayBlurPercent.value = value
        persist { store.edit { it[KEY_OVERLAY_BLUR_PERCENT] = value } }
    }

    private val _quickMenuBlurPercent = MutableStateFlow(DEFAULT_QUICK_MENU_BLUR_PERCENT)
    val quickMenuBlurPercent: StateFlow<Int> = _quickMenuBlurPercent.asStateFlow()

    private val _quickMenuEnabled = MutableStateFlow(true)
    val quickMenuEnabled: StateFlow<Boolean> = _quickMenuEnabled.asStateFlow()

    private val _quickMenuIconPercent = MutableStateFlow(DEFAULT_QUICK_MENU_ICON_PERCENT)
    val quickMenuIconPercent: StateFlow<Int> = _quickMenuIconPercent.asStateFlow()

    private val _quickMenuFlyMs = MutableStateFlow(DEFAULT_QUICK_MENU_FLY_MS)
    val quickMenuFlyMs: StateFlow<Int> = _quickMenuFlyMs.asStateFlow()

    private val _quickMenuSlotApps = MutableStateFlow<Map<Int, String>>(emptyMap())
    val quickMenuSlotApps: StateFlow<Map<Int, String>> = _quickMenuSlotApps.asStateFlow()

    /** slot: 0=上 1=右上 2=右下 3=下 4=左下 5=左上；componentKey 为空 = 恢复默认。 */
    fun setQuickMenuSlotApp(slot: Int, componentKey: String) {
        if (slot !in 0..5) return
        val key = componentKey.trim()
        val next = _quickMenuSlotApps.value.toMutableMap()
        if (key.isEmpty()) next.remove(slot) else next[slot] = key
        if (next == _quickMenuSlotApps.value) return
        _quickMenuSlotApps.value = next
        persist { store.edit { it[KEY_QUICK_MENU_SLOT_APPS] = encodeQuickMenuSlotApps(next) } }
    }

    private val _quickMenuCenterApp = MutableStateFlow("")
    val quickMenuCenterApp: StateFlow<String> = _quickMenuCenterApp.asStateFlow()

    private val _onboardingCompleted = MutableStateFlow(true)
    val onboardingCompleted: StateFlow<Boolean> = _onboardingCompleted.asStateFlow()

    private val _singleButtonMode = MutableStateFlow(false)
    val singleButtonMode: StateFlow<Boolean> = _singleButtonMode.asStateFlow()

    private val _floatingMenuBall = MutableStateFlow(true)
    val floatingMenuBall: StateFlow<Boolean> = _floatingMenuBall.asStateFlow()

    fun completeOnboarding(singleButton: Boolean) {
        _singleButtonMode.value = singleButton
        _onboardingCompleted.value = true
        persist {
            store.edit {
                it[KEY_ONBOARDING_COMPLETED] = true
                it[KEY_SINGLE_BUTTON_MODE] = singleButton
                // 只有一个键的设备，悬浮球默认关；想用去设置里打开。
                it[KEY_FLOATING_MENU_BALL] = true
            }
        }
    }

    fun setFloatingMenuBall(enabled: Boolean) {
        if (_floatingMenuBall.value == enabled) return
        _floatingMenuBall.value = enabled
        persist { store.edit { it[KEY_FLOATING_MENU_BALL] = enabled } }
    }

    private val _quickMenuCenterIsBack = MutableStateFlow(false)
    val quickMenuCenterIsBack: StateFlow<Boolean> = _quickMenuCenterIsBack.asStateFlow()

    fun setQuickMenuCenterIsBack(enabled: Boolean) {
        if (_quickMenuCenterIsBack.value == enabled) return
        _quickMenuCenterIsBack.value = enabled
        persist { store.edit { it[KEY_QUICK_MENU_CENTER_IS_BACK] = enabled } }
    }

    private val _quickMenuButtonAlphaPercent =
        MutableStateFlow(DEFAULT_QUICK_MENU_BUTTON_ALPHA_PERCENT)
    val quickMenuButtonAlphaPercent: StateFlow<Int> = _quickMenuButtonAlphaPercent.asStateFlow()

    fun setQuickMenuButtonAlphaPercent(percent: Int) {
        val value = percent.coerceIn(0, 100)
        if (_quickMenuButtonAlphaPercent.value == value) return
        _quickMenuButtonAlphaPercent.value = value
        persist { store.edit { it[KEY_QUICK_MENU_BUTTON_ALPHA_PERCENT] = value } }
    }

    private val _quickMenuBouncePercent = MutableStateFlow(DEFAULT_QUICK_MENU_BOUNCE_PERCENT)
    val quickMenuBouncePercent: StateFlow<Int> = _quickMenuBouncePercent.asStateFlow()

    private val _quickMenuOvershootPercent = MutableStateFlow(DEFAULT_QUICK_MENU_OVERSHOOT_PERCENT)
    val quickMenuOvershootPercent: StateFlow<Int> = _quickMenuOvershootPercent.asStateFlow()
    private val _watchFaceTextEntryAnimation = MutableStateFlow(true)
    val watchFaceTextEntryAnimation: StateFlow<Boolean> = _watchFaceTextEntryAnimation.asStateFlow()
    private val _watchFaceTextExitAnimation = MutableStateFlow(true)
    val watchFaceTextExitAnimation: StateFlow<Boolean> = _watchFaceTextExitAnimation.asStateFlow()
    private val _watchFaceStatusIndicators = MutableStateFlow(true)
    val watchFaceStatusIndicators: StateFlow<Boolean> = _watchFaceStatusIndicators.asStateFlow()
    private val _watchFaceDndIndicator = MutableStateFlow(true)
    val watchFaceDndIndicator: StateFlow<Boolean> = _watchFaceDndIndicator.asStateFlow()
    // 表盘底部渐隐遮罩默认关闭；用户可在“更多表盘选项”里手动开启。
    private val _watchFaceBottomFadeEnabled = MutableStateFlow(false)
    val watchFaceBottomFadeEnabled: StateFlow<Boolean> = _watchFaceBottomFadeEnabled.asStateFlow()
    private val _watchFaceLongPressMode = MutableStateFlow(WatchFaceLongPressMode.CARDS)
    val watchFaceLongPressMode: StateFlow<WatchFaceLongPressMode> = _watchFaceLongPressMode.asStateFlow()
    /** App 级画布默认。没配过每表盘覆盖的表盘都用它。 */
    private val _watchfaceCanvasDefault = MutableStateFlow(WatchCanvasSettings.GLOBAL_DEFAULT)
    val watchfaceCanvasDefault: StateFlow<WatchCanvasSettings> = _watchfaceCanvasDefault.asStateFlow()

    /** 每表盘覆盖表。**键存在即代表该表盘不跟随全局默认**。 */
    private val _watchfaceCanvasOverrides = MutableStateFlow<Map<String, WatchCanvasSettings>>(emptyMap())
    val watchfaceCanvasOverrides: StateFlow<Map<String, WatchCanvasSettings>> =
        _watchfaceCanvasOverrides.asStateFlow()
    /** 重力景深默认开启（老师要求）：装了就能看到晃动效果，不用先进设置翻开关。 */
    private val _watchfaceGravityParallaxEnabled = MutableStateFlow(true)
    val watchfaceGravityParallaxEnabled: StateFlow<Boolean> = _watchfaceGravityParallaxEnabled.asStateFlow()
    /** 底部模糊背景层默认关闭；已有设置继续按用户选择读取。 */
    private val _watchfaceGravityBackdropBlurEnabled = MutableStateFlow(false)
    val watchfaceGravityBackdropBlurEnabled: StateFlow<Boolean> =
        _watchfaceGravityBackdropBlurEnabled.asStateFlow()
    // 表盘日期语言：system/zh/en/ja 四档，默认跟随系统。
    private val _watchfaceDateLocale = MutableStateFlow(WatchDateLocale.PREFERENCE_SYSTEM)
    val watchfaceDateLocale: StateFlow<String> = _watchfaceDateLocale.asStateFlow()
    private val _notificationAccessGranted = MutableStateFlow(false)
    val notificationAccessGranted: StateFlow<Boolean> = _notificationAccessGranted.asStateFlow()
    private val _expandedNotificationGroups = MutableStateFlow<Set<String>>(emptySet())
    private val _pendingDismissedNotificationKeys = MutableStateFlow<Set<String>>(emptySet())
    private val _sideScreenPreviewGroups = MutableStateFlow<List<NotificationGroupUi>>(emptyList())
    val sideScreenPreviewGroups: StateFlow<List<NotificationGroupUi>> = _sideScreenPreviewGroups.asStateFlow()
    private val _notificationGroups = MutableStateFlow<List<NotificationGroupUi>>(emptyList())
    val notificationGroups: StateFlow<List<NotificationGroupUi>> = _notificationGroups.asStateFlow()
    private val _revealedNotificationTarget = MutableStateFlow<NotificationRevealTarget?>(null)
    val revealedNotificationTarget: StateFlow<NotificationRevealTarget?> = _revealedNotificationTarget.asStateFlow()
    private val _backPressRequests = MutableStateFlow(0L)
    val backPressRequests: StateFlow<Long> = _backPressRequests.asStateFlow()
    private val _homePressRequests = MutableStateFlow(0L)
    val homePressRequests: StateFlow<Long> = _homePressRequests.asStateFlow()

    private val _hiddenApps = MutableStateFlow<Set<String>>(emptySet())
    /** 设置里「隐藏应用」原本隐藏的包（不含 B 模式合并的）。 */
    val hiddenAppsBase: StateFlow<Set<String>> = _hiddenApps.asStateFlow()
    /** 对外的隐藏集：B 密码解锁后自动并入 B 界面隐藏的应用。 */
    val hiddenApps: StateFlow<Set<String>> = combine(
        _hiddenApps,
        _bModeActive,
        _bHiddenApps,
    ) { base, bActive, bHidden ->
        if (bActive) base + bHidden else base
    }.stateIn(viewModelScope, SharingStarted.Eagerly, _hiddenApps.value)

    private val _availableIconPacks = MutableStateFlow<List<IconPackDescriptor>>(emptyList())
    val availableIconPacks: StateFlow<List<IconPackDescriptor>> = _availableIconPacks.asStateFlow()

    private val _selectedIconPackPackage = MutableStateFlow<String?>(null)
    val selectedIconPackPackage: StateFlow<String?> = _selectedIconPackPackage.asStateFlow()

    private val _customIconKeys = MutableStateFlow<Set<String>>(emptySet())

    /** 已设置自定义图标的组件键，设置页据此回显开关。 */
    val customIconKeys: StateFlow<Set<String>> = _customIconKeys.asStateFlow()

    private val _availableWatchFaces = MutableStateFlow(
        cachedWatchFaces?.let { WatchFaceDescriptors.localizeBuiltIns(application, it) }
            ?: WatchFaceDescriptors.builtInDescriptors(application),
    )
    val availableWatchFaces: StateFlow<List<WatchFaceDescriptor>> = _availableWatchFaces.asStateFlow()

    private val _selectedWatchFaceId = MutableStateFlow(BUILT_IN_WATCHFACE_ID)
    val selectedWatchFaceId: StateFlow<String> = _selectedWatchFaceId.asStateFlow()
    private var debugForceMissingWatchFace: Boolean = false

    private val _selectedWatchFace = MutableStateFlow(
        WatchFaceDescriptors.builtInDescriptor(application, BUILT_IN_WATCHFACE_ID),
    )
    val selectedWatchFace: StateFlow<WatchFaceDescriptor> = _selectedWatchFace.asStateFlow()

    private val _watchFaceSelectionReady = MutableStateFlow(false)
    val watchFaceSelectionReady: StateFlow<Boolean> = _watchFaceSelectionReady.asStateFlow()

    /**
     * 表盘重载令牌——**进程级共享**，不是 per-ViewModel。
     *
     * ViewModel 按 Activity 作用域各存一份，编辑器（WatchEditorActivity）里
     * bump 自己那份，桌面（LauncherActivity）那份纹丝不动，
     * WatchmakerWatchFaceView.bind() 的
     * `descriptorKey 相同 && refreshToken 相同` 短路就永远命中：改完保存返回
     * 看到的还是旧渲染，必须切到别的表盘再切回来（换了 descriptorKey 才绕过
     * 短路）才显示新效果——老师报的就是这个。挂到 companion 上让同进程内
     * 所有实例共享同一个流。
     */
    private val _watchFaceRefreshToken = sharedWatchFaceRefreshToken
    val watchFaceRefreshToken: StateFlow<Int> = _watchFaceRefreshToken.asStateFlow()

    private val _watchFaceLastError = MutableStateFlow<String?>(null)
    val watchFaceLastError: StateFlow<String?> = _watchFaceLastError.asStateFlow()

    private val _builtInPhotoPath = MutableStateFlow<String?>(null)
    val builtInPhotoPath: StateFlow<String?> = _builtInPhotoPath.asStateFlow()

    private val _builtInVideoPath = MutableStateFlow<String?>(null)
    val builtInVideoPath: StateFlow<String?> = _builtInVideoPath.asStateFlow()

    private val _builtInPhotoClockPosition = MutableStateFlow(WatchClockPosition.CENTER)
    val builtInPhotoClockPosition: StateFlow<WatchClockPosition> = _builtInPhotoClockPosition.asStateFlow()

    private val _builtInVideoClockPosition = MutableStateFlow(WatchClockPosition.CENTER)
    val builtInVideoClockPosition: StateFlow<WatchClockPosition> = _builtInVideoClockPosition.asStateFlow()

    private val _builtInPhotoClockSize = MutableStateFlow(64)
    val builtInPhotoClockSize: StateFlow<Int> = _builtInPhotoClockSize.asStateFlow()

    private val _builtInVideoClockSize = MutableStateFlow(64)
    val builtInVideoClockSize: StateFlow<Int> = _builtInVideoClockSize.asStateFlow()

    private val _builtInPhotoClockBold = MutableStateFlow(false)
    val builtInPhotoClockBold: StateFlow<Boolean> = _builtInPhotoClockBold.asStateFlow()

    private val _builtInVideoClockBold = MutableStateFlow(false)
    val builtInVideoClockBold: StateFlow<Boolean> = _builtInVideoClockBold.asStateFlow()

    private val _builtInVideoFillScreen = MutableStateFlow(true)
    val builtInVideoFillScreen: StateFlow<Boolean> = _builtInVideoFillScreen.asStateFlow()
    private val _builtInVideoClockColorMode = MutableStateFlow(WatchClockColorMode.AUTO)
    val builtInVideoClockColorMode: StateFlow<WatchClockColorMode> = _builtInVideoClockColorMode.asStateFlow()

    private val _builtInWatchFaceFontPath = MutableStateFlow<String?>(null)
    val builtInWatchFaceFontPath: StateFlow<String?> = _builtInWatchFaceFontPath.asStateFlow()

    private val _builtInPhotoClockStyle = MutableStateFlow(WatchFaceClockStyle.DIGITAL)
    val builtInPhotoClockStyle: StateFlow<WatchFaceClockStyle> = _builtInPhotoClockStyle.asStateFlow()

    private val _builtInVideoClockStyle = MutableStateFlow(WatchFaceClockStyle.DIGITAL)
    val builtInVideoClockStyle: StateFlow<WatchFaceClockStyle> = _builtInVideoClockStyle.asStateFlow()

    private val _builtInPhotoMd3eShape = MutableStateFlow(WatchFaceMd3eShape.COOKIE)
    val builtInPhotoMd3eShape: StateFlow<WatchFaceMd3eShape> = _builtInPhotoMd3eShape.asStateFlow()

    private val _builtInVideoMd3eShape = MutableStateFlow(WatchFaceMd3eShape.COOKIE)
    val builtInVideoMd3eShape: StateFlow<WatchFaceMd3eShape> = _builtInVideoMd3eShape.asStateFlow()

    private val _builtInPhotoUseThemeTextColor = MutableStateFlow(true)
    val builtInPhotoUseThemeTextColor: StateFlow<Boolean> = _builtInPhotoUseThemeTextColor.asStateFlow()

    private val _builtInVideoUseThemeTextColor = MutableStateFlow(true)
    val builtInVideoUseThemeTextColor: StateFlow<Boolean> = _builtInVideoUseThemeTextColor.asStateFlow()

    private val _builtInPhotoTextColorArgb = MutableStateFlow(0xFFFFFFFF.toInt())
    val builtInPhotoTextColorArgb: StateFlow<Int> = _builtInPhotoTextColorArgb.asStateFlow()

    private val _builtInVideoTextColorArgb = MutableStateFlow(0xFFFFFFFF.toInt())
    val builtInVideoTextColorArgb: StateFlow<Int> = _builtInVideoTextColorArgb.asStateFlow()

    private val _builtInPhotoMd3eAutoColors = MutableStateFlow(true)
    val builtInPhotoMd3eAutoColors: StateFlow<Boolean> = _builtInPhotoMd3eAutoColors.asStateFlow()

    private val _builtInVideoMd3eAutoColors = MutableStateFlow(true)
    val builtInVideoMd3eAutoColors: StateFlow<Boolean> = _builtInVideoMd3eAutoColors.asStateFlow()

    private val _builtInPhotoMd3eTextColorArgb = MutableStateFlow(0xFF202938.toInt())
    val builtInPhotoMd3eTextColorArgb: StateFlow<Int> = _builtInPhotoMd3eTextColorArgb.asStateFlow()

    private val _builtInVideoMd3eTextColorArgb = MutableStateFlow(0xFF202938.toInt())
    val builtInVideoMd3eTextColorArgb: StateFlow<Int> = _builtInVideoMd3eTextColorArgb.asStateFlow()

    private val _builtInPhotoMd3eFaceColorArgb = MutableStateFlow(0xFFEAF1FF.toInt())
    val builtInPhotoMd3eFaceColorArgb: StateFlow<Int> = _builtInPhotoMd3eFaceColorArgb.asStateFlow()

    private val _builtInVideoMd3eFaceColorArgb = MutableStateFlow(0xFFEAF1FF.toInt())
    val builtInVideoMd3eFaceColorArgb: StateFlow<Int> = _builtInVideoMd3eFaceColorArgb.asStateFlow()

    private val _builtInPhotoMd3eHourColorArgb = MutableStateFlow(0xFF334155.toInt())
    val builtInPhotoMd3eHourColorArgb: StateFlow<Int> = _builtInPhotoMd3eHourColorArgb.asStateFlow()

    private val _builtInVideoMd3eHourColorArgb = MutableStateFlow(0xFF334155.toInt())
    val builtInVideoMd3eHourColorArgb: StateFlow<Int> = _builtInVideoMd3eHourColorArgb.asStateFlow()

    private val _builtInPhotoMd3eMinuteColorArgb = MutableStateFlow(0xFF5F84B6.toInt())
    val builtInPhotoMd3eMinuteColorArgb: StateFlow<Int> = _builtInPhotoMd3eMinuteColorArgb.asStateFlow()

    private val _builtInVideoMd3eMinuteColorArgb = MutableStateFlow(0xFF5F84B6.toInt())
    val builtInVideoMd3eMinuteColorArgb: StateFlow<Int> = _builtInVideoMd3eMinuteColorArgb.asStateFlow()

    private val _builtInPhotoMd3eSecondColorArgb = MutableStateFlow(0xFF806EA4.toInt())
    val builtInPhotoMd3eSecondColorArgb: StateFlow<Int> = _builtInPhotoMd3eSecondColorArgb.asStateFlow()

    private val _builtInVideoMd3eSecondColorArgb = MutableStateFlow(0xFF806EA4.toInt())
    val builtInVideoMd3eSecondColorArgb: StateFlow<Int> = _builtInVideoMd3eSecondColorArgb.asStateFlow()

    private val _builtInPhotoShowSeconds = MutableStateFlow(false)
    val builtInPhotoShowSeconds: StateFlow<Boolean> = _builtInPhotoShowSeconds.asStateFlow()

    private val _builtInVideoShowSeconds = MutableStateFlow(false)
    val builtInVideoShowSeconds: StateFlow<Boolean> = _builtInVideoShowSeconds.asStateFlow()

    private val _builtInPhotoCustomText = MutableStateFlow("")
    val builtInPhotoCustomText: StateFlow<String> = _builtInPhotoCustomText.asStateFlow()

    private val _builtInVideoCustomText = MutableStateFlow("")
    val builtInVideoCustomText: StateFlow<String> = _builtInVideoCustomText.asStateFlow()

    private val _builtInManagerThumbnails = MutableStateFlow(true)
    val builtInManagerThumbnails: StateFlow<Boolean> = _builtInManagerThumbnails.asStateFlow()
    private val _hideFromRecents = MutableStateFlow(true)
    val hideFromRecents: StateFlow<Boolean> = _hideFromRecents.asStateFlow()
    private val _watchStoreSegmentedDownload = MutableStateFlow(true)
    val watchStoreSegmentedDownload: StateFlow<Boolean> = _watchStoreSegmentedDownload.asStateFlow()
    // 启动语言真源是 SharedPreferences；DataStore 只保存镜像，不能回灌旧值。
    private val _appLanguage = MutableStateFlow(
        com.flue.launcher.i18n.FlueLocaleManager.getSavedLanguage(application)
    )
    val appLanguage: StateFlow<String> = _appLanguage.asStateFlow()
    private val _glassHighlightEnabled = MutableStateFlow(true)
    val glassHighlightEnabled: StateFlow<Boolean> = _glassHighlightEnabled.asStateFlow()
    private val _widgetGlassHighlightEnabled = MutableStateFlow(true)
    val widgetGlassHighlightEnabled: StateFlow<Boolean> = _widgetGlassHighlightEnabled.asStateFlow()

    private val _appOpenOrigin = MutableStateFlow(Offset(0.5f, 0.5f))
    val appOpenOrigin: StateFlow<Offset> = _appOpenOrigin.asStateFlow()

    private val _currentApp = MutableStateFlow<AppInfo?>(null)
    val currentApp: StateFlow<AppInfo?> = _currentApp.asStateFlow()
    private val _currentLaunchIcon = MutableStateFlow<ImageBitmap?>(null)
    val currentLaunchIcon: StateFlow<ImageBitmap?> = _currentLaunchIcon.asStateFlow()
    private val _launchSourceState = MutableStateFlow(ScreenState.Apps)
    val launchSourceState: StateFlow<ScreenState> = _launchSourceState.asStateFlow()

    private val externalLaunchTracker = ExternalLaunchSessionTracker(SystemClock::elapsedRealtime)
    private val _externalLaunchState =
        MutableStateFlow<ExternalLaunchState>(ExternalLaunchState.Idle)
    val externalLaunchState: StateFlow<ExternalLaunchState> = _externalLaunchState.asStateFlow()
    private var launchJob: Job? = null
    private var returnResolutionJob: Job? = null
    private var watchFacePrefsHydrated = false
    private var watchFaceScanHydrated = false
    private var lastWatchFaceRefreshAt = 0L

    /** 最近一次全量表盘扫描的墙钟时刻；配合 [watchFaceDiskChangedSince] 做廉价变化探测。 */
    private var lastWatchFaceScanWallClockMs = 0L
    private var watchFaceRefreshJob: Job? = null
    private val pendingWriteJobs = ConcurrentHashMap<String, Job>()
    private val appOrderWriteCoordinator = AppOrderWriteCoordinator()
    private val pendingAppOrder =
        AtomicReference<AppOrderWriteCoordinator.Ticket?>(null)
    private var appOrderWriteJob: Job? = null
    private var pendingNotificationClearJob: Job? = null
    private var refreshIconsJob: Job? = null
    init {
        viewModelScope.launch {
            FlueAccessibilityService.lastExternalForegroundEvidence.collect { evidence ->
                evidence ?: return@collect
                externalLaunchTracker.recordEvidence(evidence)
                publishExternalLaunchState()
            }
        }
        refreshNotificationAccess()
        viewModelScope.launch {
            combine(
                WLauncherNotificationListener.notifications,
                _expandedNotificationGroups,
                _pendingDismissedNotificationKeys,
                _showOngoingNotifications
            ) { notifications, expandedPackages, pendingDismissedKeys, showOngoing ->
                val visibleNotifications = notifications.filter { shouldShowNotification(it, showOngoing) }
                val filteredNotifications = visibleNotifications.filterNot { it.key in pendingDismissedKeys }
                val activeNotificationKeys = notifications.asSequence().map { it.key }.toSet()
                Triple(
                    buildNotificationGroups(filteredNotifications, emptySet()),
                    buildNotificationGroups(filteredNotifications, expandedPackages),
                    pendingDismissedKeys.intersect(activeNotificationKeys)
                )
            }.collect { (previewGroups, groups, remainingPendingDismissedKeys) ->
                updateStableNotificationGroups(previewGroups, groups)
                if (_pendingDismissedNotificationKeys.value != remainingPendingDismissedKeys) {
                    _pendingDismissedNotificationKeys.value = remainingPendingDismissedKeys
                }
                _expandedNotificationGroups.value =
                    _expandedNotificationGroups.value.intersect(groups.map(NotificationGroupUi::packageName).toSet())
                val currentRevealTarget = _revealedNotificationTarget.value
                val validRevealTarget = when (currentRevealTarget) {
                    is NotificationRevealTarget.Group -> groups.any { it.packageName == currentRevealTarget.packageName }
                    is NotificationRevealTarget.Entry -> groups.any { group -> group.entries.any { it.key == currentRevealTarget.key } }
                    null -> true
                }
                if (!validRevealTarget) {
                    _revealedNotificationTarget.value = null
                }
            }
        }
        refreshIconPacks()
        viewModelScope.launch(Dispatchers.IO) {
            _customIconKeys.value = CustomIconStore.keys(getApplication())
        }
        viewModelScope.launch(Dispatchers.IO) {
            store.data.collect { prefs ->
                val loadedLayout = prefs[KEY_LAYOUT]?.let {
                    try {
                        LayoutMode.valueOf(it)
                    } catch (_: Exception) {
                        LayoutMode.Honeycomb
                    }
                } ?: LayoutMode.Honeycomb
                if (_layoutMode.value != loadedLayout) _layoutMode.value = loadedLayout

                // 默认深色（老师定，见 [DEFAULT_THEME_MODE]）。存过值的老用户不受影响 ——
                // 只有**没存过**或存了认不出的值才落到这个默认。
                val loadedThemeMode = prefs[KEY_THEME_MODE]?.let {
                    try {
                        ThemeMode.valueOf(it)
                    } catch (_: Exception) {
                        DEFAULT_THEME_MODE
                    }
                } ?: DEFAULT_THEME_MODE
                if (_themeMode.value != loadedThemeMode) _themeMode.value = loadedThemeMode
                val loadedWidgetCardColorMode = (prefs[KEY_WIDGET_CARD_COLOR_MODE] ?: 0).coerceIn(0, 3)
                if (_widgetCardColorMode.value != loadedWidgetCardColorMode) {
                    _widgetCardColorMode.value = loadedWidgetCardColorMode
                }
                val loadedSettingsThemeMode = prefs[KEY_SETTINGS_THEME_MODE]?.let {
                    try {
                        ThemeMode.valueOf(it)
                    } catch (_: Exception) {
                        ThemeMode.LIGHT
                    }
                } ?: ThemeMode.LIGHT
                if (_settingsThemeMode.value != loadedSettingsThemeMode) {
                    _settingsThemeMode.value = loadedSettingsThemeMode
                }

                val loadedMotion = FlueTransitionMotion.fromPreference(prefs[KEY_TRANSITION_MOTION]?.toString())
                if (_transitionMotion.value != loadedMotion) _transitionMotion.value = loadedMotion

                val loadedUiStyle = uiStyleFromPreference(prefs[KEY_UI_STYLE])
                if (_uiStyle.value != loadedUiStyle) _uiStyle.value = loadedUiStyle

                val loadedPalette = themePaletteFromPreference(prefs[KEY_THEME_PALETTE]?.toString())
                if (_themePalette.value != loadedPalette) _themePalette.value = loadedPalette

                val loadedSideScreenEnabled = prefs[KEY_SIDE_SCREEN_ENABLED] ?: true
                if (_sideScreenEnabled.value != loadedSideScreenEnabled) _sideScreenEnabled.value = loadedSideScreenEnabled

                val loadedShortcutRows = (prefs[KEY_SIDE_SCREEN_SHORTCUT_ROWS] ?: 2).coerceIn(1, 3)
                if (_sideScreenShortcutRows.value != loadedShortcutRows) {
                    _sideScreenShortcutRows.value = loadedShortcutRows
                }

                val loadedShortcutCols = (prefs[KEY_SIDE_SCREEN_SHORTCUT_COLS] ?: 4).coerceIn(2, 4)
                if (_sideScreenShortcutCols.value != loadedShortcutCols) {
                    _sideScreenShortcutCols.value = loadedShortcutCols
                }

                val loadedSideScreenShortcuts = parseSideScreenShortcuts(prefs[KEY_SIDE_SCREEN_SHORTCUTS])
                if (_sideScreenShortcuts.value != loadedSideScreenShortcuts) {
                    _sideScreenShortcuts.value = loadedSideScreenShortcuts
                }

                val loadedWidgets = parseSideScreenWidgets(prefs[KEY_SIDE_SCREEN_WIDGETS])
                if (_sideScreenWidgetSlots.value != loadedWidgets) {
                    _sideScreenWidgetSlots.value = loadedWidgets
                }

                val loadedBlur = prefs[KEY_BLUR] ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                if (_blurEnabled.value != loadedBlur) _blurEnabled.value = loadedBlur

                val loadedEdgeBlur = prefs[KEY_EDGE_BLUR] ?: false
                if (_edgeBlurEnabled.value != loadedEdgeBlur) _edgeBlurEnabled.value = loadedEdgeBlur

                val loadedLowRes = prefs[KEY_LOW_RES] ?: false
                if (_lowResIcons.value != loadedLowRes) {
                    _lowResIcons.value = loadedLowRes
                    // 首次加载而非用户切换：初始扫描还在延迟等待时只改参数，
                    // 避免冷启动连跑两轮全量扫描（图标包加载同理，见下文）。
                    appRepository.setIconRenderingOptionsDeferrable(
                        iconSize = if (loadedLowRes) 64 else 128
                    )
                }

                val loadedLegacyCircularIcons = true
                if (_legacyCircularIcons.value != loadedLegacyCircularIcons) {
                    _legacyCircularIcons.value = loadedLegacyCircularIcons
                    appRepository.setLegacyCircularIconsEnabled(loadedLegacyCircularIcons)
                }
                if (prefs[KEY_LEGACY_CIRCULAR_ICONS] != true) {
                    store.edit { it[KEY_LEGACY_CIRCULAR_ICONS] = true }
                }

                val loadedAnimationOverride = prefs[KEY_ANIMATION_OVERRIDE] ?: true
                if (_animationOverrideEnabled.value != loadedAnimationOverride) {
                    _animationOverrideEnabled.value = loadedAnimationOverride
                }

                val loadedSplashIcon = prefs[KEY_SPLASH_ICON] ?: true
                if (_splashIcon.value != loadedSplashIcon) _splashIcon.value = loadedSplashIcon

                val loadedSplashDelay = (prefs[KEY_SPLASH_DELAY] ?: 500).coerceIn(300, 1500)
                if (_splashDelay.value != loadedSplashDelay) _splashDelay.value = loadedSplashDelay
                val loadedDirectLaunchAppList = prefs[KEY_DIRECT_LAUNCH_APP_LIST] ?: false
                if (_directLaunchAppListEnabled.value != loadedDirectLaunchAppList) {
                    _directLaunchAppListEnabled.value = loadedDirectLaunchAppList
                }
                if (!_directLaunchAppListPreferenceLoaded.value) {
                    _directLaunchAppListPreferenceLoaded.value = true
                }

                val loadedOrder = prefs[KEY_APP_ORDER]
                    ?.takeIf { it.isNotEmpty() }
                    ?.split(",")
                    ?: emptyList()
                val pendingOrderTicket = pendingAppOrder.get()
                if (pendingOrderTicket != null) {
                    if (loadedOrder == pendingOrderTicket.order) {
                        pendingAppOrder.compareAndSet(pendingOrderTicket, null)
                    }
                } else if (_appOrder.value != loadedOrder) {
                    _appOrder.value = loadedOrder
                    appRepository.setCustomOrder(loadedOrder)
                }

                val devicePresetApplied = prefs[KEY_DEVICE_PRESET_APPLIED] ?: false
                val shouldApplyDevicePreset = !devicePresetApplied && isXiaomi17ProSeriesDevice()
                val hasSavedHoneycombCols = prefs[KEY_HONEYCOMB_COLS] != null
                val honeycombColsDefault = 3

                val loadedHoneycombCols = (prefs[KEY_HONEYCOMB_COLS] ?: honeycombColsDefault).coerceIn(1, 5)
                if (_honeycombCols.value != loadedHoneycombCols) _honeycombCols.value = loadedHoneycombCols
                val loadedAppListScale = normalizeAppListScalePercent(prefs[KEY_APP_LIST_SCALE_PERCENT] ?: 120)
                if (_appListScalePercent.value != loadedAppListScale) {
                    _appListScalePercent.value = loadedAppListScale
                }

                val loadedTopBlur = (prefs[KEY_HONEYCOMB_TOP_BLUR] ?: 4).coerceIn(0, 48)
                if (_honeycombTopBlur.value != loadedTopBlur) _honeycombTopBlur.value = loadedTopBlur

                val loadedBottomBlur = (prefs[KEY_HONEYCOMB_BOTTOM_BLUR] ?: 4).coerceIn(0, 48)
                if (_honeycombBottomBlur.value != loadedBottomBlur) _honeycombBottomBlur.value = loadedBottomBlur

                val loadedEdgeBlurTenths = (prefs[KEY_HONEYCOMB_EDGE_BLUR_TENTHS]
                    ?: (((loadedTopBlur + loadedBottomBlur) / 2f) * 10f).roundToInt())
                    .let(::normalizeEdgeBlurTenths)
                val loadedEdgeBlurRadius = loadedEdgeBlurTenths / 10f
                if (_honeycombEdgeBlurRadius.value != loadedEdgeBlurRadius) {
                    _honeycombEdgeBlurRadius.value = loadedEdgeBlurRadius
                }

                val loadedTopFade = (prefs[KEY_HONEYCOMB_TOP_FADE] ?: 0).coerceIn(0, 160)
                if (_honeycombTopFade.value != loadedTopFade) _honeycombTopFade.value = loadedTopFade

                val loadedBottomFade = (prefs[KEY_HONEYCOMB_BOTTOM_FADE] ?: 0).coerceIn(0, 160)
                if (_honeycombBottomFade.value != loadedBottomFade) _honeycombBottomFade.value = loadedBottomFade

                // ---- 布局档案 ----------------------------------------------
                // 先读档案库；读不到（首次升级上来）就从旧的六个扁平偏好迁一次。
                // 扁平键此后**只读不写**，保留一个版本周期 —— 万一降级回旧版，
                // 旧版仍能读到最后一次旧值，不至于一片默认。
                val hasSavedLeftSafeInset = prefs[KEY_APP_LIST_LEFT_SAFE_INSET_PERCENT] != null
                val flatLeftSafeInsetPercent = prefs[KEY_APP_LIST_LEFT_SAFE_INSET_PERCENT]
                    ?: if (
                        shouldApplyDevicePreset &&
                        !hasSavedLeftSafeInset &&
                        isXiaomi17ProSeriesDevice()
                    ) {
                        20
                    } else {
                        null
                    }
                val storedLayoutProfiles = prefs[KEY_LAYOUT_PROFILES]?.let { payload ->
                    decodeLayoutProfileLibraryCached(payload)
                }
                val loadedLayoutProfiles = FlueLayoutProfiles.withMissingBuiltIns(
                    storedLayoutProfiles ?: migratedLayoutProfiles(
                        fisheyeEnabled = prefs[KEY_APP_LIST_FISHEYE],
                        topRowExtraFisheyeEnabled = prefs[KEY_MATERIAL_HONEYCOMB_TOP_FISHEYE],
                        edgeSpacingCompressionEnabled =
                            prefs[KEY_APP_LIST_EDGE_SPACING_COMPRESSION],
                        fisheyeRangeRows = prefs[KEY_APP_LIST_FISHEYE_RANGE_ROWS],
                        fisheyeStrengthPercent = prefs[KEY_APP_LIST_FISHEYE_STRENGTH_PERCENT],
                        leftSafeInsetPercent =
                            flatLeftSafeInsetPercent?.let(::normalizeLeftSafeInsetPercent),
                        narrowColumns = loadedHoneycombCols,
                        appListScalePercent = loadedAppListScale,
                    ),
                )
                if (_layoutProfiles.value != loadedLayoutProfiles) {
                    _layoutProfiles.value = loadedLayoutProfiles
                }
                activeLayoutProfileIds =
                    decodeActiveLayoutProfileIds(prefs[KEY_ACTIVE_LAYOUT_PROFILE_IDS])
                applyActiveLayoutProfile()
                if (storedLayoutProfiles == null || prefs[KEY_FLOW_SPACING_DISABLED] != true) {
                    // 迁移结果立刻落盘，否则每次冷启动都要重算一遍迁移。
                    persistLayoutProfiles(loadedLayoutProfiles)
                    persist { store.edit { it[KEY_FLOW_SPACING_DISABLED] = true } }
                }

                val loadedAppListBackground =
                    AppListBackgroundJson.decodeOrDefault(prefs[KEY_APP_LIST_BACKGROUND])
                if (_appListBackground.value != loadedAppListBackground) {
                    _appListBackground.value = loadedAppListBackground
                }

                // CD900：默认「全局 UI 大小」为 100%（一次性写入，不影响其它设备与其它设置）。
                if (isCd900Device() && prefs[KEY_CD900_SCALE_DEFAULT_APPLIED] != true) {
                    persist {
                        store.edit {
                            it[KEY_GLOBAL_UI_SCALE_PERCENT] = 100
                            it[KEY_CD900_SCALE_DEFAULT_APPLIED] = true
                        }
                    }
                }
                val loadedGlobalUiScale = normalizeGlobalUiScalePercent(
                    prefs[KEY_GLOBAL_UI_SCALE_PERCENT] ?: 100
                )
                if (_globalUiScalePercent.value != loadedGlobalUiScale) {
                    _globalUiScalePercent.value = loadedGlobalUiScale
                }

                val loadedOverlayMaskCornerRadius = normalizeOverlayMaskCornerRadiusDp(
                    prefs[KEY_OVERLAY_MASK_CORNER_RADIUS_DP] ?: DEFAULT_OVERLAY_MASK_CORNER_RADIUS_DP,
                )
                if (_overlayMaskCornerRadiusDp.value != loadedOverlayMaskCornerRadius) {
                    _overlayMaskCornerRadiusDp.value = loadedOverlayMaskCornerRadius
                }
                val loadedEdgeGlowCornerRadius = normalizeOverlayMaskCornerRadiusDp(
                    prefs[KEY_EDGE_GLOW_CORNER_RADIUS_DP] ?: DEFAULT_EDGE_GLOW_CORNER_RADIUS_DP,
                )
                if (_edgeGlowCornerRadiusDp.value != loadedEdgeGlowCornerRadius) {
                    _edgeGlowCornerRadiusDp.value = loadedEdgeGlowCornerRadius
                }
                val loadedMenuKey = prefs[KEY_MENU_TRIGGER_KEYCODE]
                    ?: android.view.KeyEvent.KEYCODE_F9
                if (_menuTriggerKeycode.value != loadedMenuKey) _menuTriggerKeycode.value = loadedMenuKey
                val loadedEffectKey = prefs[KEY_EFFECT_TRIGGER_KEYCODE]
                    ?: android.view.KeyEvent.KEYCODE_F9
                if (_effectTriggerKeycode.value != loadedEffectKey) _effectTriggerKeycode.value = loadedEffectKey
                val loadedLockEnabled = prefs[KEY_LOCK_ENABLED] ?: false
                val loadedLockSecret = prefs[KEY_LOCK_SECRET].orEmpty()
                val loadedLockType = prefs[KEY_LOCK_TYPE]
                    ?.let { raw -> runCatching { com.flue.launcher.ui.lock.LockType.valueOf(raw) }.getOrNull() }
                    ?: com.flue.launcher.ui.lock.LockType.PIN
                _lockSecretHash.value = loadedLockSecret
                _lockConfigured.value = loadedLockSecret.isNotEmpty()
                val loadedLockSecretB = prefs[KEY_LOCK_SECRET_B].orEmpty()
                _lockSecretB.value = loadedLockSecretB
                _lockSecretBConfigured.value = loadedLockSecretB.isNotEmpty()
                _bHiddenApps.value = prefs[KEY_B_HIDDEN_APPS].orEmpty()
                    .split(',')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .toSet()
                _bModeActive.value = false
                _lockType.value = loadedLockType
                _lockEnabled.value = loadedLockEnabled && loadedLockSecret.isNotEmpty()
                // 冷启动 / 重启后只要启用过密码就先进锁屏。
                _locked.value = _lockEnabled.value
                val loadedMenuGesture = prefs[KEY_MENU_TRIGGER_GESTURE]
                    ?.let { raw -> runCatching { TriggerGesture.valueOf(raw) }.getOrNull() }
                    ?: TriggerGesture.DOUBLE
                if (_menuTriggerGesture.value != loadedMenuGesture) _menuTriggerGesture.value = loadedMenuGesture
                val loadedEffectGesture = prefs[KEY_EFFECT_TRIGGER_GESTURE]
                    ?.let { raw -> runCatching { TriggerGesture.valueOf(raw) }.getOrNull() }
                    ?: TriggerGesture.LONG
                if (_effectTriggerGesture.value != loadedEffectGesture) _effectTriggerGesture.value = loadedEffectGesture
                val loadedRingStyle = prefs[KEY_CHARGING_RING_STYLE] ?: false
                if (_chargingRingStyle.value != loadedRingStyle) _chargingRingStyle.value = loadedRingStyle
                val loadedHandwriting = decodeHandwritingMap(prefs[KEY_HANDWRITING_MAP])
                if (_handwritingMap.value != loadedHandwriting) {
                    _handwritingMap.value = loadedHandwriting
                }
                // 「应用已更新」弹窗：每个版本第一次启动时弹一次（锁 4 秒）。
                // 但**初次使用**（从来没存过这个键）不弹 —— 那是全新安装，不是「已更新」。
                // 静默把当前版本记下来，下次真正升级才弹。
                val promptShownVersion = prefs[KEY_UPDATE_PROMPT_SHOWN_VERSION]
                if (promptShownVersion == null) {
                    _showUpdatePrompt.value = false
                    persist {
                        store.edit {
                            it[KEY_UPDATE_PROMPT_SHOWN_VERSION] =
                                com.flue.launcher.BuildConfig.VERSION_CODE
                        }
                    }
                } else {
                    _showUpdatePrompt.value =
                        promptShownVersion < com.flue.launcher.BuildConfig.VERSION_CODE
                }

                val loadedAppListWatchFaceColors = prefs[KEY_APP_LIST_WATCHFACE_COLORS] ?: false
                if (_appListWatchFaceColors.value != loadedAppListWatchFaceColors) {
                    _appListWatchFaceColors.value = loadedAppListWatchFaceColors
                }

                val loadedAppListRowBorder = prefs[KEY_APP_LIST_ROW_BORDER] ?: false
                if (_appListRowBorderEnabled.value != loadedAppListRowBorder) {
                    _appListRowBorderEnabled.value = loadedAppListRowBorder
                }

                val loadedAppListGridIconPlate = prefs[KEY_APP_LIST_GRID_ICON_PLATE] ?: false
                if (_appListGridIconPlateEnabled.value != loadedAppListGridIconPlate) {
                    _appListGridIconPlateEnabled.value = loadedAppListGridIconPlate
                }

                // 合成文件夹默认关闭。老用户库里已经写过这个键的照旧读自己的值，
                // 只有从没碰过这项的（含全新安装）才吃到新默认。
                val loadedAppListFoldersEnabled = prefs[KEY_APP_LIST_FOLDERS_ENABLED] ?: true
                if (_appListFoldersEnabled.value != loadedAppListFoldersEnabled) {
                    _appListFoldersEnabled.value = loadedAppListFoldersEnabled
                }

                val loadedAppListScrollIndicator = prefs[KEY_APP_LIST_SCROLL_INDICATOR] ?: false
                if (_appListScrollIndicatorEnabled.value != loadedAppListScrollIndicator) {
                    _appListScrollIndicatorEnabled.value = loadedAppListScrollIndicator
                }

                val loadedAppListEdgeAlign = prefs[KEY_APP_LIST_EDGE_ALIGN] ?: true
                if (_appListEdgeAlignEnabled.value != loadedAppListEdgeAlign) {
                    _appListEdgeAlignEnabled.value = loadedAppListEdgeAlign
                }

                // One-way migration: old builds may have persisted this key,
                // but fast-flow no longer has a runtime state or UI surface.
                if (prefs[KEY_REMOVED_FAST_FLOW_ANIMATION] != null) {
                    persist { store.edit { it.remove(KEY_REMOVED_FAST_FLOW_ANIMATION) } }
                }

                val loadedMusicTextSwitchAnimation = MusicTextSwitchAnimations.normalizeId(
                    prefs[KEY_MUSIC_TEXT_SWITCH_ANIMATION]
                )
                if (_musicTextSwitchAnimation.value != loadedMusicTextSwitchAnimation) {
                    _musicTextSwitchAnimation.value = loadedMusicTextSwitchAnimation
                }

                // 同上，双色图标已经整体下架，旧库里残留的开关值一并清掉。
                if (prefs[KEY_REMOVED_TWO_TONE_ICONS] != null) {
                    persist { store.edit { it.remove(KEY_REMOVED_TWO_TONE_ICONS) } }
                }

                val loadedIconShadow = prefs[KEY_ICON_SHADOW] ?: true
                if (_iconShadowEnabled.value != loadedIconShadow) {
                    _iconShadowEnabled.value = loadedIconShadow
                }

                val loadedAppListReturnShrink = prefs[KEY_APP_LIST_RETURN_SHRINK] ?: true
                if (_appListReturnShrinkEnabled.value != loadedAppListReturnShrink) {
                    _appListReturnShrinkEnabled.value = loadedAppListReturnShrink
                }

                val loadedLegacyAppListTransition = prefs[KEY_LEGACY_APP_LIST_TRANSITION] ?: true
                if (_legacyAppListTransitionEnabled.value != loadedLegacyAppListTransition) {
                    _legacyAppListTransitionEnabled.value = loadedLegacyAppListTransition
                }

                val loadedAppListReturnIconFloat = prefs[KEY_APP_LIST_RETURN_ICON_FLOAT] ?: false
                if (_appListReturnIconFloatEnabled.value != loadedAppListReturnIconFloat) {
                    _appListReturnIconFloatEnabled.value = loadedAppListReturnIconFloat
                }

                val loadedFaceReturnShrink = prefs[KEY_FACE_RETURN_SHRINK] ?: true
                if (_faceReturnShrinkEnabled.value != loadedFaceReturnShrink) {
                    _faceReturnShrinkEnabled.value = loadedFaceReturnShrink
                }

                val loadedReduceDynamic = prefs[KEY_REDUCE_DYNAMIC_EFFECTS] ?: false
                if (_reduceDynamicEffects.value != loadedReduceDynamic) {
                    _reduceDynamicEffects.value = loadedReduceDynamic
                }

                val loadedScreenShape = prefs[KEY_SCREEN_SHAPE_OVERRIDE]?.let { raw ->
                    runCatching { FlueScreenShape.valueOf(raw) }.getOrNull()
                } ?: FlueScreenShape.SQUARE
                if (_screenShapeOverride.value != loadedScreenShape) {
                    _screenShapeOverride.value = loadedScreenShape
                }

                val loadedEntrySpeed =
                    (prefs[KEY_APP_LIST_ENTRY_SPEED_PERCENT] ?: DEFAULT_APP_LIST_ENTRY_SPEED_PERCENT)
                        .coerceIn(MIN_APP_LIST_ENTRY_SPEED_PERCENT, MAX_APP_LIST_ENTRY_SPEED_PERCENT)
                if (_appListEntrySpeedPercent.value != loadedEntrySpeed) {
                    _appListEntrySpeedPercent.value = loadedEntrySpeed
                }
                val loadedGravityTiltScroll = prefs[KEY_GRAVITY_TILT_SCROLL_ENABLED] ?: true
                if (_gravityTiltScrollEnabled.value != loadedGravityTiltScroll) {
                    _gravityTiltScrollEnabled.value = loadedGravityTiltScroll
                }
                val loadedGravityInverted = prefs[KEY_GRAVITY_INVERTED] ?: false
                if (_gravityInverted.value != loadedGravityInverted) {
                    _gravityInverted.value = loadedGravityInverted
                }
                val loadedGravityTiltHoldMs =
                    (prefs[KEY_GRAVITY_TILT_HOLD_MS] ?: DEFAULT_GRAVITY_TILT_HOLD_MS)
                        .coerceIn(MIN_GRAVITY_TILT_HOLD_MS, MAX_GRAVITY_TILT_HOLD_MS)
                if (_gravityTiltHoldMs.value != loadedGravityTiltHoldMs) {
                    _gravityTiltHoldMs.value = loadedGravityTiltHoldMs
                }
                val loadedEntryOvershootMs =
                    (prefs[KEY_APP_LIST_ENTRY_OVERSHOOT_MS] ?: DEFAULT_APP_LIST_ENTRY_OVERSHOOT_MS)
                        .coerceIn(0, MAX_APP_LIST_ENTRY_OVERSHOOT_MS)
                if (_appListEntryOvershootMs.value != loadedEntryOvershootMs) {
                    _appListEntryOvershootMs.value = loadedEntryOvershootMs
                }
                val loadedEntryOvershoot =
                    (prefs[KEY_APP_LIST_ENTRY_OVERSHOOT] ?: DEFAULT_APP_LIST_ENTRY_OVERSHOOT_PERCENT)
                        .coerceIn(0, 500)
                if (_appListEntryOvershootPercent.value != loadedEntryOvershoot) {
                    _appListEntryOvershootPercent.value = loadedEntryOvershoot
                }
                val loadedEdgeShrink = prefs[KEY_APP_LIST_EDGE_SHRINK] ?: true
                if (_appListEdgeShrinkEnabled.value != loadedEdgeShrink) {
                    _appListEdgeShrinkEnabled.value = loadedEdgeShrink
                }
                val loadedTailTop = (prefs[KEY_APP_LIST_EDGE_TAIL_TOP] ?: DEFAULT_APP_LIST_EDGE_TAIL_PERCENT)
                    .coerceIn(0, MAX_APP_LIST_EDGE_TAIL_PERCENT)
                if (_appListEdgeTailTop.value != loadedTailTop) _appListEdgeTailTop.value = loadedTailTop
                val loadedTailBottom =
                    (prefs[KEY_APP_LIST_EDGE_TAIL_BOTTOM] ?: DEFAULT_APP_LIST_EDGE_TAIL_PERCENT)
                        .coerceIn(0, MAX_APP_LIST_EDGE_TAIL_PERCENT)
                if (_appListEdgeTailBottom.value != loadedTailBottom) {
                    _appListEdgeTailBottom.value = loadedTailBottom
                }
                // 默认所有布局的图标装饰都关闭（含蜂窝）。
                val loadedOverlayLayouts = prefs[KEY_ICON_OVERLAY_LAYOUTS] ?: emptySet()
                if (_iconOverlayLayouts.value != loadedOverlayLayouts) {
                    _iconOverlayLayouts.value = loadedOverlayLayouts
                }
                val loadedEdgeShrinkEndDp =
                    (prefs[KEY_APP_LIST_EDGE_SHRINK_END_DP] ?: DEFAULT_APP_LIST_EDGE_SHRINK_END_DP)
                        .coerceIn(MIN_APP_LIST_EDGE_SHRINK_END_DP, MAX_APP_LIST_EDGE_SHRINK_END_DP)
                if (_appListEdgeShrinkEndDp.value != loadedEdgeShrinkEndDp) {
                    _appListEdgeShrinkEndDp.value = loadedEdgeShrinkEndDp
                }
                val loadedEdgeShrinkDp =
                    (prefs[KEY_APP_LIST_EDGE_SHRINK_DP] ?: DEFAULT_APP_LIST_EDGE_SHRINK_DP)
                        .coerceIn(MIN_APP_LIST_EDGE_SHRINK_DP, MAX_APP_LIST_EDGE_SHRINK_DP)
                if (_appListEdgeShrinkDp.value != loadedEdgeShrinkDp) {
                    _appListEdgeShrinkDp.value = loadedEdgeShrinkDp
                }
                val loadedStaggerStrength =
                    (prefs[KEY_APP_LIST_STAGGER_STRENGTH] ?: DEFAULT_APP_LIST_STAGGER_STRENGTH_PERCENT)
                        .coerceIn(0, 900)
                if (_appListStaggerStrengthPercent.value != loadedStaggerStrength) {
                    _appListStaggerStrengthPercent.value = loadedStaggerStrength
                }
                val loadedEntryEasing = prefs[KEY_APP_LIST_ENTRY_EASING]
                    ?.let { raw ->
                        runCatching {
                            com.flue.launcher.applist.nativeview.NativeEntryEasing.valueOf(raw)
                        }.getOrNull()
                    }
                    ?: com.flue.launcher.applist.nativeview.NativeEntryEasing.PROFILE
                if (_appListEntryEasing.value != loadedEntryEasing) {
                    _appListEntryEasing.value = loadedEntryEasing
                }
                val loadedStagger = prefs[KEY_APP_LIST_STAGGER] ?: true
                if (_appListStaggerEnabled.value != loadedStagger) {
                    _appListStaggerEnabled.value = loadedStagger
                }

                val customMotionProfiles = prefs[KEY_CUSTOM_MOTION_PROFILES]
                    ?.let { payload -> decodeMotionProfileLibraryCached(payload) }
                    .orEmpty()
                    .filterNot { FlueMotionProfiles.isBuiltIn(it.id) }
                val loadedMotionProfiles =
                    FlueMotionProfiles.builtIns + customMotionProfiles
                if (_motionProfiles.value != loadedMotionProfiles) {
                    _motionProfiles.value = loadedMotionProfiles
                }
                val loadedMotionProfile = FlueMotionProfiles.resolve(
                    id = prefs[KEY_MOTION_PROFILE_ID],
                    customProfiles = customMotionProfiles,
                )
                if (_activeMotionProfile.value != loadedMotionProfile) {
                    _activeMotionProfile.value = loadedMotionProfile
                }

                val loadedShowStepCount = prefs[KEY_SHOW_STEP_COUNT] ?: false
                if (_showStepCount.value != loadedShowStepCount) {
                    _showStepCount.value = loadedShowStepCount
                }

                val loadedChargingAnimation = prefs[KEY_CHARGING_ANIMATION] ?: false
                if (_chargingAnimationEnabled.value != loadedChargingAnimation) {
                    _chargingAnimationEnabled.value = loadedChargingAnimation
                }
                val loadedChargingBlur = (prefs[KEY_CHARGING_BLUR_PERCENT] ?: DEFAULT_CHARGING_BLUR_PERCENT)
                    .coerceIn(0, MAX_CHARGING_BLUR_PERCENT)
                if (_chargingBlurPercent.value != loadedChargingBlur) {
                    _chargingBlurPercent.value = loadedChargingBlur
                }
                val loadedChargingPercentSize = (prefs[KEY_CHARGING_PERCENT_SIZE] ?: DEFAULT_CHARGING_PERCENT_SIZE)
                    .coerceIn(MIN_CHARGING_PERCENT_SIZE, MAX_CHARGING_PERCENT_SIZE)
                if (_chargingPercentSize.value != loadedChargingPercentSize) {
                    _chargingPercentSize.value = loadedChargingPercentSize
                }
                val loadedPanelTint =
                    (prefs[KEY_OVERLAY_PANEL_TINT] ?: DEFAULT_OVERLAY_PANEL_TINT_PERCENT)
                        .coerceIn(0, 100)
                if (_overlayPanelTint.value != loadedPanelTint) _overlayPanelTint.value = loadedPanelTint
                val loadedButtonBrightness =
                    (prefs[KEY_OVERLAY_BUTTON_BRIGHTNESS] ?: DEFAULT_OVERLAY_BUTTON_BRIGHTNESS_PERCENT)
                        .coerceIn(20, 100)
                if (_overlayButtonBrightness.value != loadedButtonBrightness) {
                    _overlayButtonBrightness.value = loadedButtonBrightness
                }
                val loadedButtonTranslucency =
                    (prefs[KEY_OVERLAY_BUTTON_TRANSLUCENCY]
                        ?: DEFAULT_OVERLAY_BUTTON_TRANSLUCENCY_PERCENT).coerceIn(0, 100)
                if (_overlayButtonTranslucency.value != loadedButtonTranslucency) {
                    _overlayButtonTranslucency.value = loadedButtonTranslucency
                }
                val loadedOverlayBlur =
                    (prefs[KEY_OVERLAY_BLUR_PERCENT] ?: DEFAULT_OVERLAY_BLUR_PERCENT)
                        .coerceIn(0, MAX_OVERLAY_BLUR_PERCENT)
                if (_overlayBlurPercent.value != loadedOverlayBlur) {
                    _overlayBlurPercent.value = loadedOverlayBlur
                }
                val loadedQuickMenuBlur = (prefs[KEY_QUICK_MENU_BLUR_PERCENT] ?: DEFAULT_QUICK_MENU_BLUR_PERCENT)
                    .coerceIn(0, 100)
                if (_quickMenuBlurPercent.value != loadedQuickMenuBlur) {
                    _quickMenuBlurPercent.value = loadedQuickMenuBlur
                }
                val loadedQuickMenuEnabled = prefs[KEY_QUICK_MENU_ENABLED] ?: true
                if (_quickMenuEnabled.value != loadedQuickMenuEnabled) {
                    _quickMenuEnabled.value = loadedQuickMenuEnabled
                }
                val loadedQuickMenuIcon = (prefs[KEY_QUICK_MENU_ICON_PERCENT] ?: DEFAULT_QUICK_MENU_ICON_PERCENT)
                    .coerceIn(MIN_QUICK_MENU_ICON_PERCENT, MAX_QUICK_MENU_ICON_PERCENT)
                if (_quickMenuIconPercent.value != loadedQuickMenuIcon) {
                    _quickMenuIconPercent.value = loadedQuickMenuIcon
                }
                val loadedQuickMenuFly = (prefs[KEY_QUICK_MENU_FLY_MS] ?: DEFAULT_QUICK_MENU_FLY_MS)
                    .coerceIn(MIN_QUICK_MENU_FLY_MS, MAX_QUICK_MENU_FLY_MS)
                if (_quickMenuFlyMs.value != loadedQuickMenuFly) {
                    _quickMenuFlyMs.value = loadedQuickMenuFly
                }
                val loadedQuickMenuButtonAlpha =
                    (prefs[KEY_QUICK_MENU_BUTTON_ALPHA_PERCENT] ?: DEFAULT_QUICK_MENU_BUTTON_ALPHA_PERCENT)
                        .coerceIn(0, 100)
                if (_quickMenuButtonAlphaPercent.value != loadedQuickMenuButtonAlpha) {
                    _quickMenuButtonAlphaPercent.value = loadedQuickMenuButtonAlpha
                }
                val loadedQuickMenuBounce = (prefs[KEY_QUICK_MENU_BOUNCE_PERCENT] ?: DEFAULT_QUICK_MENU_BOUNCE_PERCENT)
                    .coerceIn(0, 100)
                if (_quickMenuBouncePercent.value != loadedQuickMenuBounce) {
                    _quickMenuBouncePercent.value = loadedQuickMenuBounce
                }
                val loadedQuickMenuOvershoot =
                    (prefs[KEY_QUICK_MENU_OVERSHOOT_PERCENT] ?: DEFAULT_QUICK_MENU_OVERSHOOT_PERCENT)
                        .coerceIn(0, 100)
                if (_quickMenuOvershootPercent.value != loadedQuickMenuOvershoot) {
                    _quickMenuOvershootPercent.value = loadedQuickMenuOvershoot
                }
                val loadedOnboarding = prefs[KEY_ONBOARDING_COMPLETED] ?: false
                if (_onboardingCompleted.value != loadedOnboarding) {
                    _onboardingCompleted.value = loadedOnboarding
                }
                val loadedSingleButton = prefs[KEY_SINGLE_BUTTON_MODE] ?: false
                if (_singleButtonMode.value != loadedSingleButton) {
                    _singleButtonMode.value = loadedSingleButton
                }
                val loadedFloatingBall = prefs[KEY_FLOATING_MENU_BALL] ?: true
                if (_floatingMenuBall.value != loadedFloatingBall) {
                    _floatingMenuBall.value = loadedFloatingBall
                }
                val loadedCenterIsBack = prefs[KEY_QUICK_MENU_CENTER_IS_BACK] ?: false
                if (_quickMenuCenterIsBack.value != loadedCenterIsBack) {
                    _quickMenuCenterIsBack.value = loadedCenterIsBack
                }
                val loadedQuickMenuSlotApps =
                    decodeQuickMenuSlotApps(prefs[KEY_QUICK_MENU_SLOT_APPS])
                if (_quickMenuSlotApps.value != loadedQuickMenuSlotApps) {
                    _quickMenuSlotApps.value = loadedQuickMenuSlotApps
                }
                val loadedQuickMenuCenter = prefs[KEY_QUICK_MENU_CENTER_APP].orEmpty()
                if (_quickMenuCenterApp.value != loadedQuickMenuCenter) {
                    _quickMenuCenterApp.value = loadedQuickMenuCenter
                }

                val loadedWatchFaceChargingPowerText = prefs[KEY_WATCHFACE_CHARGING_POWER_TEXT] ?: true
                if (_watchFaceChargingPowerText.value != loadedWatchFaceChargingPowerText) {
                    _watchFaceChargingPowerText.value = loadedWatchFaceChargingPowerText
                }

                val loadedWatchFaceTextEntryAnimation = prefs[KEY_WATCHFACE_TEXT_ENTRY_ANIMATION] ?: true
                if (_watchFaceTextEntryAnimation.value != loadedWatchFaceTextEntryAnimation) {
                    _watchFaceTextEntryAnimation.value = loadedWatchFaceTextEntryAnimation
                }
                val loadedWatchFaceTextExitAnimation = prefs[KEY_WATCHFACE_TEXT_EXIT_ANIMATION] ?: true
                if (_watchFaceTextExitAnimation.value != loadedWatchFaceTextExitAnimation) {
                    _watchFaceTextExitAnimation.value = loadedWatchFaceTextExitAnimation
                }

                val loadedWatchFaceStatusIndicators = prefs[KEY_WATCHFACE_STATUS_INDICATORS] ?: true
                if (_watchFaceStatusIndicators.value != loadedWatchFaceStatusIndicators) {
                    _watchFaceStatusIndicators.value = loadedWatchFaceStatusIndicators
                }

                val loadedWatchFaceDndIndicator = prefs[KEY_WATCHFACE_DND_INDICATOR] ?: true
                if (_watchFaceDndIndicator.value != loadedWatchFaceDndIndicator) {
                    _watchFaceDndIndicator.value = loadedWatchFaceDndIndicator
                }

                val loadedWatchFaceBottomFade = prefs[KEY_WATCHFACE_BOTTOM_FADE] ?: false
                if (_watchFaceBottomFadeEnabled.value != loadedWatchFaceBottomFade) {
                    _watchFaceBottomFadeEnabled.value = loadedWatchFaceBottomFade
                }

                val loadedWatchFaceLongPressMode =
                    WatchFaceLongPressMode.decode(prefs[KEY_WATCHFACE_LONG_PRESS_MODE])
                if (_watchFaceLongPressMode.value != loadedWatchFaceLongPressMode) {
                    _watchFaceLongPressMode.value = loadedWatchFaceLongPressMode
                }

                // 画布默认优先级：新键 → 存量 force_fill 开关（用户**显式**动过才算）
                // → 出厂默认（铺满）。中间那一层保住升级用户自己的选择；
                // 从没配置过的（含全新安装）才吃出厂值。
                // 不在这里回写新键 —— 读路径每次都能推导出同一个值，回写只会让
                // 一次纯读取变成一次写盘。
                val loadedCanvasDefault = prefs[KEY_WATCHFACE_CANVAS_DEFAULT]
                    ?.let(WatchCanvasSettings::decode)
                    ?: prefs[KEY_WATCHMAKER_FORCE_FILL]?.let(WatchCanvasSettings::fromForceFill)
                    ?: WatchCanvasSettings.GLOBAL_DEFAULT
                if (_watchfaceCanvasDefault.value != loadedCanvasDefault) {
                    _watchfaceCanvasDefault.value = loadedCanvasDefault
                }

                val loadedCanvasOverrides =
                    decodeWatchfaceCanvasOverrides(prefs[KEY_WATCHFACE_CANVAS_OVERRIDES])
                if (_watchfaceCanvasOverrides.value != loadedCanvasOverrides) {
                    _watchfaceCanvasOverrides.value = loadedCanvasOverrides
                }
                val loadedGravityParallax = prefs[KEY_WATCHFACE_GRAVITY_PARALLAX] ?: true
                if (_watchfaceGravityParallaxEnabled.value != loadedGravityParallax) {
                    _watchfaceGravityParallaxEnabled.value = loadedGravityParallax
                }
                val loadedGravityBackdropBlur =
                    prefs[KEY_WATCHFACE_GRAVITY_BACKDROP_BLUR] ?: false
                if (_watchfaceGravityBackdropBlurEnabled.value != loadedGravityBackdropBlur) {
                    _watchfaceGravityBackdropBlurEnabled.value = loadedGravityBackdropBlur
                }

                val loadedWatchfaceDateLocale =
                    prefs[KEY_WATCHFACE_DATE_LOCALE] ?: WatchDateLocale.PREFERENCE_SYSTEM
                if (_watchfaceDateLocale.value != loadedWatchfaceDateLocale) {
                    _watchfaceDateLocale.value = loadedWatchfaceDateLocale
                }
                // 渲染热路径读的是进程级 override，偏好每次落地都同步一次。
                WatchDateLocale.override = WatchDateLocale.fromPreference(loadedWatchfaceDateLocale)

                val notificationSettingMigrated = prefs[KEY_NOTIFICATION_SETTING_MIGRATED] ?: false
                val loadedShowNotification = if (notificationSettingMigrated) {
                    prefs[KEY_SHOW_NOTIFICATION] ?: true
                } else {
                    true
                }
                if (_showNotification.value != loadedShowNotification) _showNotification.value = loadedShowNotification
                if (!notificationSettingMigrated) {
                    store.edit {
                        it[KEY_SHOW_NOTIFICATION] = true
                        it[KEY_NOTIFICATION_SETTING_MIGRATED] = true
                    }
                }

                val loadedShowOngoingNotifications = prefs[KEY_SHOW_ONGOING_NOTIFICATIONS] ?: false
                if (_showOngoingNotifications.value != loadedShowOngoingNotifications) {
                    _showOngoingNotifications.value = loadedShowOngoingNotifications
                }

                _watchFaceTapHapticsEnabled.value = prefs[KEY_WATCHFACE_TAP_HAPTICS_ENABLED] ?: true

                val loadedRotaryHaptics = prefs[KEY_ROTARY_HAPTICS_ENABLED] ?: true
                if (_rotaryHapticsEnabled.value != loadedRotaryHaptics) {
                    _rotaryHapticsEnabled.value = loadedRotaryHaptics
                }

                val loadedShowWidgetPage = prefs[KEY_SHOW_WIDGET_PAGE] ?: true
                if (_showWidgetPage.value != loadedShowWidgetPage) {
                    _showWidgetPage.value = loadedShowWidgetPage
                }

                val loadedShowControlCenter = prefs[KEY_SHOW_CONTROL_CENTER] ?: true
                if (_showControlCenter.value != loadedShowControlCenter) {
                    _showControlCenter.value = loadedShowControlCenter
                }

                val loadedShowMusicControls = prefs[KEY_SHOW_MUSIC_CONTROLS] ?: true
                if (_showMusicControls.value != loadedShowMusicControls) {
                    _showMusicControls.value = loadedShowMusicControls
                }

                val loadedShowMediaCustomActions = prefs[KEY_SHOW_MEDIA_CUSTOM_ACTIONS] ?: true
                if (_showMediaCustomActions.value != loadedShowMediaCustomActions) {
                    _showMediaCustomActions.value = loadedShowMediaCustomActions
                }

                val loadedSwapMusicNotificationComponents = prefs[KEY_SWAP_MUSIC_NOTIFICATION_COMPONENTS] ?: true
                if (_swapMusicNotificationComponents.value != loadedSwapMusicNotificationComponents) {
                    _swapMusicNotificationComponents.value = loadedSwapMusicNotificationComponents
                }

                val loadedDoubleTapLockScreen = prefs[KEY_DOUBLE_TAP_LOCK_SCREEN] ?: false
                if (_doubleTapLockScreenEnabled.value != loadedDoubleTapLockScreen) {
                    _doubleTapLockScreenEnabled.value = loadedDoubleTapLockScreen
                }

                val loadedLightBgDarkness =
                    (prefs[KEY_LIGHT_BG_DARKNESS_PERCENT] ?: 0).coerceIn(0, 100)
                if (_lightBackgroundDarknessPercent.value != loadedLightBgDarkness) {
                    _lightBackgroundDarknessPercent.value = loadedLightBgDarkness
                }
                val loadedDiveExitMs = (prefs[KEY_DIVE_EXIT_DURATION_MS] ?: DEFAULT_DIVE_EXIT_DURATION_MS)
                    .coerceIn(MIN_DIVE_EXIT_DURATION_MS, MAX_DIVE_EXIT_DURATION_MS)
                if (_diveExitDurationMs.value != loadedDiveExitMs) {
                    _diveExitDurationMs.value = loadedDiveExitMs
                }
                val loadedDiveTransitionEnabled =
                    prefs[KEY_DIVE_TRANSITION_ENABLED] ?: false
                if (_diveTransitionEnabled.value != loadedDiveTransitionEnabled) {
                    _diveTransitionEnabled.value = loadedDiveTransitionEnabled
                }
                val loadedFaceIgnoresBackKey = prefs[KEY_FACE_IGNORES_BACK_KEY] ?: false
                if (_faceIgnoresBackKey.value != loadedFaceIgnoresBackKey) {
                    _faceIgnoresBackKey.value = loadedFaceIgnoresBackKey
                }

                val loadedPowerMenuButton = prefs[KEY_POWER_MENU_BUTTON] ?: false
                if (_powerMenuButtonEnabled.value != loadedPowerMenuButton) {
                    _powerMenuButtonEnabled.value = loadedPowerMenuButton
                }

                if (!devicePresetApplied) {
                    store.edit {
                        // 未保存列数的新安装统一使用 3；已有值保持不变。
                        if (shouldApplyDevicePreset && !hasSavedLeftSafeInset) {
                            it[KEY_APP_LIST_LEFT_SAFE_INSET_PERCENT] = 20
                        }
                        it[KEY_DEVICE_PRESET_APPLIED] = true
                    }
                }

                val hidden = prefs[KEY_HIDDEN_APPS]
                    ?.split(",")
                    ?.filter(String::isNotBlank)
                    ?.toSet()
                    ?: emptySet()
                if (_hiddenApps.value != hidden) {
                    _hiddenApps.value = hidden
                    appRepository.setHiddenComponents(hidden)
                }

                val selectedPack = prefs[KEY_ICON_PACK_PACKAGE]
                if (_selectedIconPackPackage.value != selectedPack) {
                    _selectedIconPackPackage.value = selectedPack
                    // 首次加载走可延迟路径：若初始扫描还没开跑，把图标包并入
                    // 那一轮，不单独再扫一次（用户运行时切换仍走即时重扫）。
                    appRepository.setIconRenderingOptionsDeferrable(packageName = selectedPack)
                }

                val loadedWatchFaceId = prefs[KEY_SELECTED_WATCHFACE_ID] ?: BUILT_IN_WATCHFACE_ID
                if (_selectedWatchFaceId.value != loadedWatchFaceId) _selectedWatchFaceId.value = loadedWatchFaceId
                debugForceMissingWatchFace = prefs[KEY_DEBUG_FORCE_MISSING_WATCHFACE] ?: false

                val loadedWatchFaceError = prefs[KEY_LAST_WATCHFACE_ERROR]
                if (_watchFaceLastError.value != loadedWatchFaceError) _watchFaceLastError.value = loadedWatchFaceError

                val loadedPhotoPath = prefs[KEY_BUILTIN_PHOTO_PATH]
                if (_builtInPhotoPath.value != loadedPhotoPath) _builtInPhotoPath.value = loadedPhotoPath

                val loadedVideoPath = prefs[KEY_BUILTIN_VIDEO_PATH]
                if (_builtInVideoPath.value != loadedVideoPath) _builtInVideoPath.value = loadedVideoPath

                val loadedPhotoClockPosition = prefs[KEY_PHOTO_CLOCK_POSITION]
                    ?.let(::parseClockPosition)
                    ?: WatchClockPosition.CENTER
                if (_builtInPhotoClockPosition.value != loadedPhotoClockPosition) {
                    _builtInPhotoClockPosition.value = loadedPhotoClockPosition
                }

                val loadedVideoClockPosition = prefs[KEY_VIDEO_CLOCK_POSITION]
                    ?.let(::parseClockPosition)
                    ?: WatchClockPosition.CENTER
                if (_builtInVideoClockPosition.value != loadedVideoClockPosition) {
                    _builtInVideoClockPosition.value = loadedVideoClockPosition
                }

                val loadedPhotoClockSize = (prefs[KEY_PHOTO_CLOCK_SIZE] ?: 64).coerceIn(28, 92)
                if (_builtInPhotoClockSize.value != loadedPhotoClockSize) _builtInPhotoClockSize.value = loadedPhotoClockSize

                val loadedVideoClockSize = (prefs[KEY_VIDEO_CLOCK_SIZE] ?: 64).coerceIn(28, 92)
                if (_builtInVideoClockSize.value != loadedVideoClockSize) _builtInVideoClockSize.value = loadedVideoClockSize

                val loadedPhotoClockBold = prefs[KEY_PHOTO_CLOCK_BOLD] ?: false
                if (_builtInPhotoClockBold.value != loadedPhotoClockBold) _builtInPhotoClockBold.value = loadedPhotoClockBold

                val loadedVideoClockBold = prefs[KEY_VIDEO_CLOCK_BOLD] ?: false
                if (_builtInVideoClockBold.value != loadedVideoClockBold) _builtInVideoClockBold.value = loadedVideoClockBold

                val loadedVideoFillScreen = prefs[KEY_VIDEO_FILL_SCREEN] ?: true
                if (_builtInVideoFillScreen.value != loadedVideoFillScreen) _builtInVideoFillScreen.value = loadedVideoFillScreen
                val loadedVideoClockColorMode = prefs[KEY_VIDEO_CLOCK_COLOR_MODE]
                    ?.let(::parseClockColorMode)
                    ?: WatchClockColorMode.AUTO
                if (_builtInVideoClockColorMode.value != loadedVideoClockColorMode) {
                    _builtInVideoClockColorMode.value = loadedVideoClockColorMode
                }

                val loadedWatchFaceFontPath = prefs[KEY_WATCHFACE_FONT_PATH]
                if (_builtInWatchFaceFontPath.value != loadedWatchFaceFontPath) {
                    _builtInWatchFaceFontPath.value = loadedWatchFaceFontPath
                }

                val loadedPhotoClockStyle = prefs[KEY_PHOTO_CLOCK_STYLE]
                    ?.let(::parseClockStyle)
                    ?: WatchFaceClockStyle.DIGITAL
                if (_builtInPhotoClockStyle.value != loadedPhotoClockStyle) {
                    _builtInPhotoClockStyle.value = loadedPhotoClockStyle
                }

                val loadedVideoClockStyle = prefs[KEY_VIDEO_CLOCK_STYLE]
                    ?.let(::parseClockStyle)
                    ?: WatchFaceClockStyle.DIGITAL
                if (_builtInVideoClockStyle.value != loadedVideoClockStyle) {
                    _builtInVideoClockStyle.value = loadedVideoClockStyle
                }

                val loadedPhotoMd3eShape = prefs[KEY_PHOTO_MD3E_SHAPE]
                    ?.let(::parseMd3eShape)
                    ?: WatchFaceMd3eShape.COOKIE
                if (_builtInPhotoMd3eShape.value != loadedPhotoMd3eShape) {
                    _builtInPhotoMd3eShape.value = loadedPhotoMd3eShape
                }

                val loadedVideoMd3eShape = prefs[KEY_VIDEO_MD3E_SHAPE]
                    ?.let(::parseMd3eShape)
                    ?: WatchFaceMd3eShape.COOKIE
                if (_builtInVideoMd3eShape.value != loadedVideoMd3eShape) {
                    _builtInVideoMd3eShape.value = loadedVideoMd3eShape
                }

                val loadedPhotoUseThemeTextColor = prefs[KEY_PHOTO_USE_THEME_TEXT_COLOR] ?: true
                if (_builtInPhotoUseThemeTextColor.value != loadedPhotoUseThemeTextColor) {
                    _builtInPhotoUseThemeTextColor.value = loadedPhotoUseThemeTextColor
                }

                val loadedVideoUseThemeTextColor = prefs[KEY_VIDEO_USE_THEME_TEXT_COLOR] ?: true
                if (_builtInVideoUseThemeTextColor.value != loadedVideoUseThemeTextColor) {
                    _builtInVideoUseThemeTextColor.value = loadedVideoUseThemeTextColor
                }

                val loadedPhotoTextColor = prefs[KEY_PHOTO_TEXT_COLOR] ?: 0xFFFFFFFF.toInt()
                if (_builtInPhotoTextColorArgb.value != loadedPhotoTextColor) {
                    _builtInPhotoTextColorArgb.value = loadedPhotoTextColor
                }

                val loadedVideoTextColor = prefs[KEY_VIDEO_TEXT_COLOR] ?: 0xFFFFFFFF.toInt()
                if (_builtInVideoTextColorArgb.value != loadedVideoTextColor) {
                    _builtInVideoTextColorArgb.value = loadedVideoTextColor
                }

                val loadedPhotoMd3eAutoColors = prefs[KEY_PHOTO_MD3E_AUTO_COLORS] ?: true
                if (_builtInPhotoMd3eAutoColors.value != loadedPhotoMd3eAutoColors) {
                    _builtInPhotoMd3eAutoColors.value = loadedPhotoMd3eAutoColors
                }

                val loadedVideoMd3eAutoColors = prefs[KEY_VIDEO_MD3E_AUTO_COLORS] ?: true
                if (_builtInVideoMd3eAutoColors.value != loadedVideoMd3eAutoColors) {
                    _builtInVideoMd3eAutoColors.value = loadedVideoMd3eAutoColors
                }

                val loadedPhotoMd3eTextColor = prefs[KEY_PHOTO_MD3E_TEXT_COLOR] ?: 0xFF202938.toInt()
                if (_builtInPhotoMd3eTextColorArgb.value != loadedPhotoMd3eTextColor) {
                    _builtInPhotoMd3eTextColorArgb.value = loadedPhotoMd3eTextColor
                }

                val loadedVideoMd3eTextColor = prefs[KEY_VIDEO_MD3E_TEXT_COLOR] ?: 0xFF202938.toInt()
                if (_builtInVideoMd3eTextColorArgb.value != loadedVideoMd3eTextColor) {
                    _builtInVideoMd3eTextColorArgb.value = loadedVideoMd3eTextColor
                }

                val loadedPhotoMd3eFaceColor = prefs[KEY_PHOTO_MD3E_FACE_COLOR] ?: 0xFFEAF1FF.toInt()
                if (_builtInPhotoMd3eFaceColorArgb.value != loadedPhotoMd3eFaceColor) {
                    _builtInPhotoMd3eFaceColorArgb.value = loadedPhotoMd3eFaceColor
                }

                val loadedVideoMd3eFaceColor = prefs[KEY_VIDEO_MD3E_FACE_COLOR] ?: 0xFFEAF1FF.toInt()
                if (_builtInVideoMd3eFaceColorArgb.value != loadedVideoMd3eFaceColor) {
                    _builtInVideoMd3eFaceColorArgb.value = loadedVideoMd3eFaceColor
                }

                val loadedPhotoMd3eHourColor = prefs[KEY_PHOTO_MD3E_HOUR_COLOR] ?: 0xFF334155.toInt()
                if (_builtInPhotoMd3eHourColorArgb.value != loadedPhotoMd3eHourColor) {
                    _builtInPhotoMd3eHourColorArgb.value = loadedPhotoMd3eHourColor
                }

                val loadedVideoMd3eHourColor = prefs[KEY_VIDEO_MD3E_HOUR_COLOR] ?: 0xFF334155.toInt()
                if (_builtInVideoMd3eHourColorArgb.value != loadedVideoMd3eHourColor) {
                    _builtInVideoMd3eHourColorArgb.value = loadedVideoMd3eHourColor
                }

                val loadedPhotoMd3eMinuteColor = prefs[KEY_PHOTO_MD3E_MINUTE_COLOR] ?: 0xFF5F84B6.toInt()
                if (_builtInPhotoMd3eMinuteColorArgb.value != loadedPhotoMd3eMinuteColor) {
                    _builtInPhotoMd3eMinuteColorArgb.value = loadedPhotoMd3eMinuteColor
                }

                val loadedVideoMd3eMinuteColor = prefs[KEY_VIDEO_MD3E_MINUTE_COLOR] ?: 0xFF5F84B6.toInt()
                if (_builtInVideoMd3eMinuteColorArgb.value != loadedVideoMd3eMinuteColor) {
                    _builtInVideoMd3eMinuteColorArgb.value = loadedVideoMd3eMinuteColor
                }

                val loadedPhotoMd3eSecondColor = prefs[KEY_PHOTO_MD3E_SECOND_COLOR] ?: 0xFF806EA4.toInt()
                if (_builtInPhotoMd3eSecondColorArgb.value != loadedPhotoMd3eSecondColor) {
                    _builtInPhotoMd3eSecondColorArgb.value = loadedPhotoMd3eSecondColor
                }

                val loadedVideoMd3eSecondColor = prefs[KEY_VIDEO_MD3E_SECOND_COLOR] ?: 0xFF806EA4.toInt()
                if (_builtInVideoMd3eSecondColorArgb.value != loadedVideoMd3eSecondColor) {
                    _builtInVideoMd3eSecondColorArgb.value = loadedVideoMd3eSecondColor
                }

                val loadedPhotoShowSeconds = prefs[KEY_PHOTO_SHOW_SECONDS] ?: false
                if (_builtInPhotoShowSeconds.value != loadedPhotoShowSeconds) {
                    _builtInPhotoShowSeconds.value = loadedPhotoShowSeconds
                }

                val loadedVideoShowSeconds = prefs[KEY_VIDEO_SHOW_SECONDS] ?: false
                if (_builtInVideoShowSeconds.value != loadedVideoShowSeconds) {
                    _builtInVideoShowSeconds.value = loadedVideoShowSeconds
                }

                val loadedPhotoCustomText = prefs[KEY_PHOTO_CUSTOM_TEXT].orEmpty()
                if (_builtInPhotoCustomText.value != loadedPhotoCustomText) {
                    _builtInPhotoCustomText.value = loadedPhotoCustomText
                }

                val loadedVideoCustomText = prefs[KEY_VIDEO_CUSTOM_TEXT].orEmpty()
                if (_builtInVideoCustomText.value != loadedVideoCustomText) {
                    _builtInVideoCustomText.value = loadedVideoCustomText
                }

                val loadedManagerThumbnails = prefs[KEY_BUILTIN_MANAGER_THUMBNAILS] ?: true
                if (_builtInManagerThumbnails.value != loadedManagerThumbnails) _builtInManagerThumbnails.value = loadedManagerThumbnails

                val loadedHideFromRecents = prefs[KEY_HIDE_FROM_RECENTS] ?: true
                if (_hideFromRecents.value != loadedHideFromRecents) _hideFromRecents.value = loadedHideFromRecents
                // RecentsVisibility 的读方遍布各 Activity 的 onCreate/onResume，
                // 靠这条收集器推送保持缓存与 DataStore 一致，读方就不必阻塞读盘。
                RecentsVisibility.updateCache(loadedHideFromRecents)

                val loadedSegmentedDownload = prefs[KEY_WATCH_STORE_SEGMENTED_DOWNLOAD] ?: true
                if (_watchStoreSegmentedDownload.value != loadedSegmentedDownload) {
                    _watchStoreSegmentedDownload.value = loadedSegmentedDownload
                }
                // 传输层是在 Composable 的 remember 里 new 出来的，拿不到 ViewModel，
                // 只能靠这个进程级引用把开关递过去。
                FlueDownloadTuning.segmentedDownloads = loadedSegmentedDownload

                // Locale is needed synchronously from Application/Activity.attachBaseContext,
                // so SharedPreferences is the sole authority. DataStore keeps a mirror for
                // backup/settings export only and must never overwrite the boot value.
                val loadedAppLanguage = com.flue.launcher.i18n.FlueLocaleManager
                    .getSavedLanguage(getApplication())
                if (_appLanguage.value != loadedAppLanguage) _appLanguage.value = loadedAppLanguage

                val loadedGlassHighlight = prefs[KEY_GLASS_HIGHLIGHT] ?: true
                if (_glassHighlightEnabled.value != loadedGlassHighlight) _glassHighlightEnabled.value = loadedGlassHighlight

                val loadedWidgetGlassHighlight = prefs[KEY_WIDGET_GLASS_HIGHLIGHT] ?: true
                if (_widgetGlassHighlightEnabled.value != loadedWidgetGlassHighlight) {
                    _widgetGlassHighlightEnabled.value = loadedWidgetGlassHighlight
                }

                watchFacePrefsHydrated = true
                syncSelectedWatchFace()
            }
        }
        refreshWatchFaces()
    }

    fun setState(state: ScreenState) {
        // B 密码解锁后的精简界面：只留表盘，其它任何页面都不允许进入（含滑动切换）。
        if (_bModeActive.value && state != ScreenState.Face) return
        val target = when {
            state == ScreenState.Notifications && !_sideScreenEnabled.value -> ScreenState.Face
            state == ScreenState.Notifications && !_showNotification.value -> ScreenState.Stack
            state == ScreenState.Widgets && !_showWidgetPage.value -> ScreenState.Face
            state == ScreenState.ControlCenter && !_showControlCenter.value -> ScreenState.Face
            else -> state
        }
        val current = _screenState.value
        // 记住来处，返回键才能回到「上一个界面」。App 态不记（返回应用走的是
        // externalLaunch 的取消流程，不在这条导航栈里）。
        if (target != current && current != ScreenState.App) {
            if (screenBackStack.lastOrNull() == current) screenBackStack.removeLast()
            screenBackStack.addLast(current)
            if (screenBackStack.size > 16) screenBackStack.removeFirst()
        }
        _screenState.value = target
        // 不再在这里直接 closeFolder()。
        // LauncherActivity 观测到 screenState 离开 Apps 后，会通过
        // dismissRequestToken 通知 AppFolderOverlay 播放190ms淡出动画，
        // 动画结束时 overlay 自己调 onDismiss() → closeFolder()。
        // 保留：如果压根没有 folder 打开，就是个 noop，不影响其他逻辑。
        _revealedNotificationTarget.value = null
    }

    fun setLauncherInteractive(interactive: Boolean) {
        _launcherInteractive.value = interactive
    }

    fun openApp(
        appInfo: AppInfo,
        origin: Offset = Offset(0.5f, 0.5f),
        launchDelayMs: Long = _splashDelay.value.toLong(),
        returnState: ScreenState = ScreenState.Apps
    ) {
        if (appInfo.isFolder) {
            openFolder(appInfo)
            return
        }
        if (!appInfo.isAppListShortcut && appInfo.packageName == getApplication<Application>().packageName) {
            Toast.makeText(getApplication(), "已阻止启动自身应用", Toast.LENGTH_SHORT).show()
            return
        }
        cancelPendingReturnResolution()
        val sessionId = externalLaunchTracker.begin(
            ExternalLaunchRequest(
                targetKey = appInfo.componentKey,
                expectedPackage = appInfo.packageName.takeIf {
                    !appInfo.isBuiltInSettingsEntry && it.isNotBlank()
                },
                sourceState = returnState,
                origin = origin.toNormalizedPoint(),
            ),
        )
        publishExternalLaunchState()
        _launchSourceState.value = returnState
        _currentApp.value = appInfo
        val useFlueTransition = _animationOverrideEnabled.value
        _currentLaunchIcon.value = if (useFlueTransition) {
            appInfo.iconForDisplay()
        } else {
            null
        }
        _appOpenOrigin.value = origin
        _screenState.value = if (useFlueTransition) ScreenState.App else returnState
        _revealedNotificationTarget.value = null

        launchJob?.cancel()
        launchJob = viewModelScope.launch {
            delay(launchDelayMs)
            val launched = appRepository.launchApp(appInfo)
            externalLaunchTracker.onDispatchResult(sessionId, launched)
            publishExternalLaunchState()
            applyExternalLaunchState(showFailureToast = !launched)
        }
    }

    fun openNotification(
        key: String,
        origin: Offset = Offset(0.5f, 0.5f),
        returnState: ScreenState = ScreenState.Stack,
        launchDelayMs: Long = _splashDelay.value.toLong()
    ): Boolean {
        val targetEntry = _notificationGroups.value
            .asSequence()
            .flatMap { it.entries.asSequence() }
            .firstOrNull { it.key == key }
            ?: return false
        cancelPendingReturnResolution()
        val sessionId = externalLaunchTracker.begin(
            ExternalLaunchRequest(
                targetKey = "notification:$key",
                expectedPackage = targetEntry.packageName.takeIf(String::isNotBlank),
                sourceState = returnState,
                origin = origin.toNormalizedPoint(),
            ),
        )
        publishExternalLaunchState()
        _launchSourceState.value = returnState
        _currentApp.value = null
        val useFlueTransition = _animationOverrideEnabled.value
        _currentLaunchIcon.value = targetEntry.icon.takeIf { useFlueTransition }
        _appOpenOrigin.value = origin
        _screenState.value = if (useFlueTransition) ScreenState.App else returnState
        _revealedNotificationTarget.value = null

        launchJob?.cancel()
        launchJob = viewModelScope.launch {
            delay(launchDelayMs)
            val opened = WLauncherNotificationListener.openNotification(key)
            externalLaunchTracker.onDispatchResult(sessionId, opened)
            publishExternalLaunchState()
            applyExternalLaunchState(showFailureToast = !opened)
        }
        return true
    }

    fun onLauncherCreated(restored: Boolean, homeIntent: Boolean) {
        if (restored && externalLaunchTracker.state !is ExternalLaunchState.Idle) {
            externalLaunchTracker.invalidateProcessRestore()
            publishExternalLaunchState()
            applyExternalLaunchState()
        }
        if (homeIntent && externalLaunchTracker.state !is ExternalLaunchState.Idle) {
            onLauncherHomeIntent()
        }
    }

    fun onLauncherPaused() {
        cancelPendingReturnResolution()
        externalLaunchTracker.onPaused()
        publishExternalLaunchState()
        applyExternalLaunchState()
    }

    fun onLauncherStopped() {
        externalLaunchTracker.onStopped()
        publishExternalLaunchState()
    }

    fun onLauncherResumed() {
        cancelPendingReturnResolution()
        val backgrounded = externalLaunchTracker.state as? ExternalLaunchState.Backgrounded
        if (
            backgrounded != null &&
            !backgrounded.session.homeIntentPending &&
            backgrounded.session.lastExternalEvidence == null &&
            FlueAccessibilityService.isConnected()
        ) {
            val session = backgrounded.session
            returnResolutionJob = viewModelScope.launch {
                val dispatchTime = session.dispatchedAtElapsedMs ?: Long.MAX_VALUE
                val baselineSequence = session.lastExternalEvidence?.sequence ?: -1L
                val evidence = withTimeoutOrNull(EXTERNAL_RETURN_EVIDENCE_WAIT_MS) {
                    FlueAccessibilityService.lastExternalForegroundEvidence
                        .filterNotNull()
                        .first { candidate ->
                            candidate.observedAtElapsedMs > dispatchTime &&
                                candidate.sequence > baselineSequence
                        }
                }
                evidence?.let(externalLaunchTracker::recordEvidence)
                val latestState = externalLaunchTracker.state
                if (
                    latestState is ExternalLaunchState.Backgrounded &&
                    latestState.session.id == session.id
                ) {
                    externalLaunchTracker.onResumed()
                    publishExternalLaunchState()
                    applyExternalLaunchState()
                }
                returnResolutionJob = null
            }
            return
        }

        FlueAccessibilityService.latestExternalForegroundEvidence()?.let(
            externalLaunchTracker::recordEvidence,
        )
        externalLaunchTracker.onResumed()
        publishExternalLaunchState()
        applyExternalLaunchState()
    }

    fun onLauncherHomeIntent() {
        if (externalLaunchTracker.state is ExternalLaunchState.Idle) {
            requestHomePress()
            return
        }
        if (
            (externalLaunchTracker.state as? ExternalLaunchState.Invalidated)
                ?.session == null
        ) {
            cancelPendingReturnResolution()
            _currentApp.value = null
            _currentLaunchIcon.value = null
            _screenState.value = ScreenState.Face
            _revealedNotificationTarget.value = null
            return
        }
        resolveHomeIntent()
    }

    fun onLauncherAodForeground() {
        cancelPendingReturnResolution()
        launchJob?.cancel()
        launchJob = null
        externalLaunchTracker.finishWithoutReturnAnimation()
        publishExternalLaunchState()
        _currentApp.value = null
        _currentLaunchIcon.value = null
        _revealedNotificationTarget.value = null
        _screenState.value = ScreenState.Face
    }

    private fun resolveHomeIntent() {
        cancelPendingReturnResolution()
        externalLaunchTracker.onHomeIntent()
        if (
            externalLaunchTracker.state is ExternalLaunchState.LaunchDispatched ||
            externalLaunchTracker.state is ExternalLaunchState.Backgrounded
        ) {
            externalLaunchTracker.onResumed()
        }
        publishExternalLaunchState()
        applyExternalLaunchState()
    }

    private fun cancelPendingReturnResolution() {
        returnResolutionJob?.cancel()
        returnResolutionJob = null
    }

    fun acknowledgeExternalLaunch(sessionId: Long) {
        externalLaunchTracker.acknowledge(sessionId)
        publishExternalLaunchState()
        if (externalLaunchTracker.state is ExternalLaunchState.Idle) {
            _currentApp.value = null
            _currentLaunchIcon.value = null
        }
    }

    private fun publishExternalLaunchState() {
        _externalLaunchState.value = externalLaunchTracker.state
    }

    private fun applyExternalLaunchState(showFailureToast: Boolean = false) {
        when (val state = externalLaunchTracker.state) {
            is ExternalLaunchState.Returning -> {
                launchJob = null
                _currentApp.value = null
                if (!state.retainsLaunchIcon) {
                    _currentLaunchIcon.value = null
                }
                // 从应用返回：回到当初发起它的界面（从应用列表打开就回应用列表）。
                _screenState.value = if (state.kind == ReturnKind.HomeReentry) {
                    ScreenState.Face
                } else {
                    state.session.sourceState
                }
                _revealedNotificationTarget.value = null
            }

            is ExternalLaunchState.Failed -> {
                launchJob = null
                _currentApp.value = null
                _currentLaunchIcon.value = null
                _screenState.value = ScreenState.Face
                _revealedNotificationTarget.value = null
                if (showFailureToast) {
                    Toast.makeText(
                        getApplication(),
                        "应用无法启动，已刷新列表",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }

            is ExternalLaunchState.Cancelled -> {
                launchJob?.cancel()
                launchJob = null
                _currentApp.value = null
                _currentLaunchIcon.value = null
                _screenState.value = ScreenState.Face
                _revealedNotificationTarget.value = null
            }

            is ExternalLaunchState.Invalidated -> {
                launchJob?.cancel()
                launchJob = null
                _currentApp.value = null
                _currentLaunchIcon.value = null
                if (_screenState.value == ScreenState.App) {
                    _screenState.value = ScreenState.Face
                }
                _revealedNotificationTarget.value = null
            }

            ExternalLaunchState.Idle,
            is ExternalLaunchState.MaskEntering,
            is ExternalLaunchState.LaunchDispatched,
            is ExternalLaunchState.Backgrounded,
            -> Unit
        }
    }

    private fun cancelCurrentExternalLaunch(reason: CancelReason) {
        val session = externalLaunchTracker.state.sessionOrNull() ?: return
        externalLaunchTracker.cancel(session.id, reason)
        publishExternalLaunchState()
        applyExternalLaunchState()
    }

    fun handleHomePress() {
        if (_bModeActive.value) {
            _screenState.value = ScreenState.Face
            return
        }
        when (_screenState.value) {
            ScreenState.Face -> _screenState.value = ScreenState.Apps
            ScreenState.Apps -> _screenState.value = ScreenState.Face
            ScreenState.App -> {
                cancelCurrentExternalLaunch(CancelReason.HomeBeforeDispatch)
            }
            else -> _screenState.value = ScreenState.Face
        }
    }

    fun requestHomePress() {
        _homePressRequests.value = _homePressRequests.value + 1L
    }

    fun requestBackPress() {
        _backPressRequests.value = _backPressRequests.value + 1L
    }

    fun handleBackPress() {
        // BACK 是最高优先级的「返回上一级」：先把叠在界面上的菜单 / 文件夹收掉，
        // 再逐级弹出导航栈（dispatchKeyEvent 直接调这里，不再等 Compose BackHandler）。
        if (_quickMenuVisible.value) {
            hideQuickMenu()
            return
        }
        if (_openFolder.value != null) {
            closeFolder()
            return
        }
        when (_screenState.value) {
            ScreenState.Face -> Unit
            ScreenState.Apps -> popBackToPrevious(ScreenState.Face)
            ScreenState.App -> {
                cancelCurrentExternalLaunch(CancelReason.UserBack)
            }
            else -> popBackToPrevious(ScreenState.Face)
        }
    }

    /** 返回到上一个界面；没有上一页就回退到 [fallback]。 */
    private fun popBackToPrevious(fallback: ScreenState) {
        var previous = screenBackStack.removeLastOrNull()
        while (previous == _screenState.value) previous = screenBackStack.removeLastOrNull()
        _screenState.value = previous ?: fallback
    }

    fun setLayoutMode(mode: LayoutMode) {
        val previous = _layoutMode.value
        _layoutMode.value = mode
        // 网格布局默认 4 行（列）；从网格切回其它风格改回 3。
        val targetCols = when {
            mode == LayoutMode.Grid -> 4
            previous == LayoutMode.Grid -> 3
            else -> null
        }
        if (targetCols != null && _honeycombCols.value != targetCols) {
            _honeycombCols.value = targetCols
            persist { store.edit { it[KEY_HONEYCOMB_COLS] = targetCols } }
        }
        // 鱼眼参数按布局分开存，所以换布局要立刻把对应档案的值推进投影，
        // 否则新布局会先用上一种布局的参数渲染一帧。
        applyActiveLayoutProfile()
        persist { store.edit { it[KEY_LAYOUT] = mode.name } }
    }

    fun setThemeMode(mode: ThemeMode) {
        if (_themeMode.value == mode) return
        _themeMode.value = mode
        repositories.applicationScope.launch { store.edit { it[KEY_THEME_MODE] = mode.name } }
    }

    fun setTransitionMotion(motion: FlueTransitionMotion) {
        if (_transitionMotion.value == motion) return
        _transitionMotion.value = motion
        repositories.applicationScope.launch { store.edit { it[KEY_TRANSITION_MOTION] = motion.name } }
    }

    fun setUiStyle(style: UiStyle) {
        if (_uiStyle.value == style) return
        _uiStyle.value = style
        repositories.applicationScope.launch { store.edit { it[KEY_UI_STYLE] = style.name } }
    }

    fun setThemePalette(palette: ThemePalette) {
        if (_themePalette.value == palette) return
        _themePalette.value = palette
        repositories.applicationScope.launch { store.edit { it[KEY_THEME_PALETTE] = palette.name } }
    }

    fun setSideScreenEnabled(enabled: Boolean) {
        _sideScreenEnabled.value = enabled
        if (!enabled && (_screenState.value == ScreenState.Stack || _screenState.value == ScreenState.Notifications)) {
            _screenState.value = ScreenState.Face
        }
        persist { store.edit { it[KEY_SIDE_SCREEN_ENABLED] = enabled } }
    }

    fun setBlurEnabled(enabled: Boolean) {
        _blurEnabled.value = enabled
        persist {
            store.edit {
                it[KEY_BLUR] = enabled
            }
        }
    }

    fun setEdgeBlurEnabled(enabled: Boolean) {
        _edgeBlurEnabled.value = enabled
        persist { store.edit { it[KEY_EDGE_BLUR] = enabled } }
    }

    fun setLowResIcons(enabled: Boolean) {
        _lowResIcons.value = enabled
        refreshIcons()
        persist { store.edit { it[KEY_LOW_RES] = enabled } }
    }

    fun setLegacyCircularIconsEnabled(enabled: Boolean) {
        _legacyCircularIcons.value = enabled
        appRepository.setLegacyCircularIconsEnabled(enabled)
        persist { store.edit { it[KEY_LEGACY_CIRCULAR_ICONS] = enabled } }
    }

    fun setAnimationOverrideEnabled(enabled: Boolean) {
        _animationOverrideEnabled.value = enabled
        persist { store.edit { it[KEY_ANIMATION_OVERRIDE] = enabled } }
    }

    fun setSplashIcon(enabled: Boolean) {
        _splashIcon.value = enabled
        persist { store.edit { it[KEY_SPLASH_ICON] = enabled } }
    }

    fun setSplashDelay(ms: Int) {
        _splashDelay.value = ms.coerceIn(300, 1500)
        val value = _splashDelay.value
        persistDebounced("splash_delay") { store.edit { it[KEY_SPLASH_DELAY] = value } }
    }

    fun setDirectLaunchAppListEnabled(enabled: Boolean) {
        _directLaunchAppListEnabled.value = enabled
        _directLaunchAppListPreferenceLoaded.value = true
        persist { store.edit { it[KEY_DIRECT_LAUNCH_APP_LIST] = enabled } }
    }

    fun setAppOrder(order: List<String>) {
        val orderSnapshot = order.toList()
        val ticket = appOrderWriteCoordinator.issue(orderSnapshot)
        pendingAppOrder.set(ticket)
        _appOrder.value = orderSnapshot
        // All UI calls arrive on the main thread, so the in-memory repository is updated
        // synchronously and can never be overwritten later by an older IO coroutine.
        appRepository.setCustomOrder(orderSnapshot)
        appOrderWriteJob?.cancel()
        appOrderWriteJob = viewModelScope.launch(Dispatchers.IO) {
            delay(APP_ORDER_WRITE_DEBOUNCE_MS)
            runCatching {
                appOrderWriteCoordinator.commit(
                    ticket = ticket,
                    updateRepository = {},
                    persist = { latestOrder ->
                        store.edit { preferences ->
                            preferences[KEY_APP_ORDER] = latestOrder.joinToString(",")
                        }
                    },
                )
            }
            pendingAppOrder.compareAndSet(ticket, null)
        }
    }

    fun openFolder(folder: AppInfo) {
        if (!folder.isFolder) return
        _openFolder.value = folder
        _openFolderItems.value = appRepository.folderItems(folder.componentKey)
    }

    fun closeFolder() {
        _openFolder.value = null
        _openFolderItems.value = emptyList()
    }

    fun createFolder(command: AppListCommand.CreateFolder): String? {
        if (command.source == command.target) return null
        val current = apps.value
        if (current.map(AppInfo::componentKey).distinct().size != current.size) return null
        val sourceIndex = current.indexOfFirst { it.componentKey == command.source.value }
        val targetIndex = current.indexOfFirst { it.componentKey == command.target.value }
        if (sourceIndex == -1 || targetIndex == -1 || sourceIndex == targetIndex) return null
        val source = current[sourceIndex]
        val target = current[targetIndex]
        val folderKey = appRepository.createFolder(source.componentKey, target.componentKey) ?: return null
        val insertIndex = minOf(sourceIndex, targetIndex)
        val nextOrder = current
            .filterIndexed { index, _ -> index != sourceIndex && index != targetIndex }
            .map { it.componentKey }
            .toMutableList()
        nextOrder.add(insertIndex.coerceIn(0, nextOrder.size), folderKey)
        setAppOrder(nextOrder)
        return folderKey
    }

    fun removeAppListShortcut(shortcut: AppInfo) {
        if (!shortcut.isAppListShortcut) return
        if (appRepository.removeShortcut(shortcut.componentKey)) {
            setAppOrder(_appOrder.value.filterNot { it == shortcut.componentKey })
            closeFolder()
        }
    }

    fun renameFolder(folder: AppInfo, name: String) {
        if (!folder.isFolder) return
        if (appRepository.renameFolder(folder.componentKey, name)) {
            val renamed = folder.copy(
                label = name.ifBlank { getApplication<Application>().getString(R.string.app_list_folder_default_name) },
            )
            _openFolder.value = if (_openFolder.value?.componentKey == folder.componentKey) renamed else _openFolder.value
        }
    }

    fun reorderFolderItems(folder: AppInfo, orderedItems: List<AppInfo>) {
        if (!folder.isFolder) return
        val mutation = appRepository.reorderFolderItems(
            folder.componentKey,
            orderedItems.map { it.componentKey }
        )
        if (mutation.succeeded) {
            _openFolderItems.value = appRepository.itemsForKeys(mutation.itemKeys)
        }
    }

    fun dissolveFolder(folder: AppInfo) {
        if (!folder.isFolder) return
        val childKeys = appRepository.dissolveFolder(folder.componentKey)
        if (childKeys.isEmpty()) return
        val currentOrder = apps.value.map { it.componentKey }.toMutableList()
        val folderIndex = currentOrder.indexOf(folder.componentKey)
        currentOrder.remove(folder.componentKey)
        currentOrder.addAll(folderIndex.coerceIn(0, currentOrder.size), childKeys)
        setAppOrder(currentOrder)
        closeFolder()
    }

    fun moveItemOutOfFolder(folder: AppInfo, item: AppInfo) {
        if (!folder.isFolder) return
        // Capture the authoritative pre-mutation position. The repository now
        // publishes the moved item synchronously so the closing overlay cannot
        // reveal the stale folder preview underneath; reading apps afterwards
        // would lose the old folder slot and append the item in the wrong place.
        val currentOrder = apps.value.map { it.componentKey }.toMutableList()
        val folderIndex = currentOrder.indexOf(folder.componentKey).takeIf { it >= 0 }
            ?: currentOrder.size
        val mutation = appRepository.moveItemOutOfFolder(folder.componentKey, item.componentKey)
        if (!mutation.succeeded) return
        val remainingKeys = mutation.itemKeys
        val remainingItems = appRepository.itemsForKeys(remainingKeys)
        val dissolvesFolder = remainingKeys.size <= 1
        if (dissolvesFolder) {
            currentOrder.remove(folder.componentKey)
            val insertAt = folderIndex.coerceIn(0, currentOrder.size)
            remainingItems.forEachIndexed { offset, remaining ->
                if (remaining.componentKey !in currentOrder) {
                    currentOrder.add((insertAt + offset).coerceIn(0, currentOrder.size), remaining.componentKey)
                }
            }
        }
        val insertAt = folderIndex.coerceIn(0, currentOrder.size)
        if (item.componentKey !in currentOrder) {
            val offset = if (dissolvesFolder) remainingItems.size else 1
            currentOrder.add((insertAt + offset).coerceIn(0, currentOrder.size), item.componentKey)
        }
        setAppOrder(currentOrder)
        // The overlay owns its 180 ms exit animation and calls closeFolder()
        // afterwards. Clearing openFolder here unmounted it in the same frame,
        // leaving the stale composed folder preview visible in the backdrop.
        _openFolderItems.value = remainingItems
    }

    fun addItemsToFolder(folder: AppInfo, items: List<AppInfo>) {
        if (!folder.isFolder || items.isEmpty()) return
        val addedKeys = items
            .asSequence()
            .filterNot { it.isFolder }
            .map { it.componentKey }
            .filter { it != folder.componentKey }
            .distinct()
            .toList()
        if (addedKeys.isEmpty()) return
        val mutation = appRepository.addItemsToFolder(folder.componentKey, addedKeys)
        if (!mutation.succeeded) return
        val nextKeys = mutation.itemKeys
        val addedKeySet = addedKeys.toSet()
        val currentOrder = apps.value.map { it.componentKey }.toMutableList()
        // A source folder with one remaining item is dissolved atomically by the
        // storage layer. Restore its surviving child at the old folder position
        // before removing the newly transferred keys from top-level order.
        mutation.dissolvedFolders.forEach { (dissolvedFolderKey, keptKeys) ->
            val folderIndex = currentOrder.indexOf(dissolvedFolderKey)
            if (folderIndex < 0) return@forEach
            currentOrder.removeAt(folderIndex)
            keptKeys.filterNot { it in addedKeySet }.forEachIndexed { offset, key ->
                if (key !in currentOrder) {
                    currentOrder.add((folderIndex + offset).coerceIn(0, currentOrder.size), key)
                }
            }
        }
        currentOrder.removeAll(addedKeySet)
        setAppOrder(currentOrder)
        _openFolderItems.value = appRepository.itemsForKeys(nextKeys)
    }

    fun setFolderItems(folder: AppInfo, items: List<AppInfo>) {
        if (!folder.isFolder) return
        val originalKeys = appRepository.folderItemKeys(folder.componentKey)
        val folderSnapshot = appRepository.folderMembershipSnapshot()
        val selectedKeys = items
            .asSequence()
            .filterNot { it.isFolder }
            .map { it.componentKey }
            .filter { it != folder.componentKey }
            .distinct()
            .toList()
        val selectedKeySet = selectedKeys.toSet()
        val dissolvedOtherFolderItems = folderSnapshot
            .filterKeys { it != folder.componentKey }
            .mapNotNull { (otherFolderKey, otherKeys) ->
                val keptKeys = otherKeys.filterNot { it in selectedKeySet }
                if (keptKeys != otherKeys && keptKeys.size <= 1) {
                    otherFolderKey to keptKeys.filter { appRepository.itemForKey(it) != null }
                } else {
                    null
                }
            }
        val mutation = appRepository.setFolderItems(folder.componentKey, selectedKeys)
        if (!mutation.succeeded) return
        val nextKeys = mutation.itemKeys
        val currentTopLevelKeys = apps.value.map { it.componentKey }.toMutableList()
        val folderIndex = currentTopLevelKeys.indexOf(folder.componentKey).takeIf { it >= 0 }
        val removedKeys = originalKeys
            .filter { it !in selectedKeySet }
            .filter { appRepository.itemForKey(it) != null }
        currentTopLevelKeys.removeAll(selectedKeySet)
        dissolvedOtherFolderItems.forEach { (otherFolderKey, keptKeys) ->
            val otherFolderIndex = currentTopLevelKeys.indexOf(otherFolderKey).takeIf { it >= 0 }
            val otherInsertAt = (otherFolderIndex ?: currentTopLevelKeys.size).coerceIn(0, currentTopLevelKeys.size)
            currentTopLevelKeys.remove(otherFolderKey)
            keptKeys.forEachIndexed { offset, key ->
                if (key !in currentTopLevelKeys) {
                    currentTopLevelKeys.add((otherInsertAt + offset).coerceIn(0, currentTopLevelKeys.size), key)
                }
            }
        }
        val insertAt = currentTopLevelKeys.indexOf(folder.componentKey).takeIf { it >= 0 }
            ?: (folderIndex ?: currentTopLevelKeys.size).coerceIn(0, currentTopLevelKeys.size)
        if (nextKeys.size <= 1) {
            currentTopLevelKeys.remove(folder.componentKey)
            val restoredKeys = nextKeys + removedKeys.filter { it !in nextKeys }
            restoredKeys.forEachIndexed { offset, key ->
                if (key !in currentTopLevelKeys) {
                    currentTopLevelKeys.add((insertAt + offset).coerceIn(0, currentTopLevelKeys.size), key)
                }
            }
            setAppOrder(currentTopLevelKeys)
            closeFolder()
            return
        }
        removedKeys.forEachIndexed { offset, key ->
            if (key !in currentTopLevelKeys) {
                currentTopLevelKeys.add((insertAt + 1 + offset).coerceIn(0, currentTopLevelKeys.size), key)
            }
        }
        if (folder.componentKey !in currentTopLevelKeys) {
            currentTopLevelKeys.add(insertAt, folder.componentKey)
        }
        setAppOrder(currentTopLevelKeys)
        _openFolderItems.value = appRepository.itemsForKeys(nextKeys)
    }

    fun setHoneycombCols(cols: Int) {
        updateActiveLayoutProfile {
            it.copy(narrowColumns = cols.coerceIn(FLUE_LAYOUT_NARROW_COLUMNS_MIN, FLUE_LAYOUT_NARROW_COLUMNS_MAX))
        }
    }

    fun setHoneycombTopBlur(value: Int) {
        _honeycombTopBlur.value = value.coerceIn(0, 48)
        val savedValue = _honeycombTopBlur.value
        persistDebounced("key_honeycomb_top_blur") { store.edit { it[KEY_HONEYCOMB_TOP_BLUR] = savedValue } }
    }

    fun setHoneycombBottomBlur(value: Int) {
        _honeycombBottomBlur.value = value.coerceIn(0, 48)
        val savedValue = _honeycombBottomBlur.value
        persistDebounced("key_honeycomb_bottom_blur") { store.edit { it[KEY_HONEYCOMB_BOTTOM_BLUR] = savedValue } }
    }

    fun setHoneycombEdgeBlurRadius(value: Float) {
        val savedTenths = normalizeEdgeBlurTenths(value)
        _honeycombEdgeBlurRadius.value = savedTenths / 10f
        persistDebounced("key_honeycomb_edge_blur_tenths") {
            store.edit { it[KEY_HONEYCOMB_EDGE_BLUR_TENTHS] = savedTenths }
        }
    }

    fun setHoneycombTopFade(value: Int) {
        _honeycombTopFade.value = value.coerceIn(0, 160)
        val savedValue = _honeycombTopFade.value
        persistDebounced("key_honeycomb_top_fade") { store.edit { it[KEY_HONEYCOMB_TOP_FADE] = savedValue } }
    }

    fun setHoneycombBottomFade(value: Int) {
        _honeycombBottomFade.value = value.coerceIn(0, 160)
        val savedValue = _honeycombBottomFade.value
        persistDebounced("key_honeycomb_bottom_fade") { store.edit { it[KEY_HONEYCOMB_BOTTOM_FADE] = savedValue } }
    }

    fun setAppListFisheyeEnabled(enabled: Boolean) {
        updateActiveLayoutProfile { it.copy(fisheyeEnabled = enabled) }
    }

    fun setMaterialHoneycombTopFisheyeEnabled(enabled: Boolean) {
        updateActiveLayoutProfile { it.copy(topRowExtraFisheyeEnabled = enabled) }
    }

    fun setAppListFisheyeRangeRows(value: Int) {
        updateActiveLayoutProfile { it.copy(fisheyeRangeRows = value) }
    }

    fun setAppListFisheyeStrengthPercent(value: Int) {
        updateActiveLayoutProfile { it.copy(fisheyeStrengthPercent = value) }
    }

    fun setAppListEdgeSpacingCompressionEnabled(enabled: Boolean) {
        updateActiveLayoutProfile { it.copy(edgeSpacingCompressionEnabled = enabled) }
    }

    fun setAppListLeftSafeInsetPercent(value: Int) {
        updateActiveLayoutProfile {
            it.copy(leftSafeInsetPercent = normalizeLeftSafeInsetPercent(value))
        }
    }

    /** 心流月牙弧度：占上限鼓出量的百分比，0 = 不鼓。 */
    fun setAppListFlowCrescentBulgePercent(value: Int) {
        updateActiveLayoutProfile { it.copy(crescentBulgePercent = value) }
    }

    /** 心流月牙朝向。 */
    fun setAppListFlowCrescentToRight(toRight: Boolean) {
        updateActiveLayoutProfile {
            it.copy(
                crescentDirection = if (toRight) {
                    FlowCrescentDirection.Right
                } else {
                    FlowCrescentDirection.Left
                },
            )
        }
    }

    fun setAppListScalePercent(value: Int) {
        updateActiveLayoutProfile {
            it.copy(appListScalePercent = value.coerceIn(FLUE_LAYOUT_APP_LIST_SCALE_MIN, FLUE_LAYOUT_APP_LIST_SCALE_MAX))
        }
    }

    fun setGlobalUiScalePercent(value: Int) {
        _globalUiScalePercent.value = normalizeGlobalUiScalePercent(value)
        val savedValue = _globalUiScalePercent.value
        persistDebounced("key_global_ui_scale_percent") {
            store.edit { it[KEY_GLOBAL_UI_SCALE_PERCENT] = savedValue }
        }
    }

    /** 关掉首次的更新提示，并记住「不再提示」。 */
    fun dismissUpdatePrompt() {
        if (!_showUpdatePrompt.value) return
        _showUpdatePrompt.value = false
        persist {
            store.edit {
                it[KEY_UPDATE_PROMPT_SHOWN] = true
                it[KEY_UPDATE_PROMPT_SHOWN_VERSION] = com.flue.launcher.BuildConfig.VERSION_CODE
            }
        }
    }

    fun setMenuTriggerKeycode(keyCode: Int) {
        if (keyCode == _menuTriggerKeycode.value) return
        _menuTriggerKeycode.value = keyCode
        resolveTriggerConflict(menuIsOwner = true)
        persistDebounced("key_menu_trigger_keycode") {
            store.edit { it[KEY_MENU_TRIGGER_KEYCODE] = keyCode }
        }
    }

    fun setEffectTriggerKeycode(keyCode: Int) {
        if (keyCode == _effectTriggerKeycode.value) return
        _effectTriggerKeycode.value = keyCode
        resolveTriggerConflict(menuIsOwner = false)
        persistDebounced("key_effect_trigger_keycode") {
            store.edit { it[KEY_EFFECT_TRIGGER_KEYCODE] = keyCode }
        }
    }

    /** 设置 / 修改密码；写入后自动启用。与 B 密码相同时返回 false。 */
    fun setLockSecret(type: com.flue.launcher.ui.lock.LockType, secret: String): Boolean {
        val hash = lockSecretHash(type, secret)
        if (hash.isEmpty()) return false
        // A 与 B 必须不同：否则 B 密码永远进不去精简界面。
        if (_lockSecretBConfigured.value && hash == _lockSecretB.value) return false
        _lockType.value = type
        _lockSecretHash.value = hash
        _lockConfigured.value = true
        _lockEnabled.value = true
        persist {
            store.edit {
                it[KEY_LOCK_ENABLED] = true
                it[KEY_LOCK_TYPE] = type.name
                it[KEY_LOCK_SECRET] = hash
            }
        }
        return true
    }

    /** 切换密码类型：旧哈希是按旧类型算的，直接失效，强制重新设置。 */
    fun setLockType(type: com.flue.launcher.ui.lock.LockType) {
        if (_lockType.value == type) return
        _lockType.value = type
        _lockSecretHash.value = ""
        _lockConfigured.value = false
        _lockEnabled.value = false
        _locked.value = false
        persist {
            store.edit {
                it[KEY_LOCK_TYPE] = type.name
                it[KEY_LOCK_ENABLED] = false
                it.remove(KEY_LOCK_SECRET)
                it.remove(KEY_LOCK_SECRET_B)
                it.remove(KEY_B_HIDDEN_APPS)
            }
        }
    }

    /** 设置 / 修改 B 密码（与 A 同类型）。与 A 密码相同时返回 false。 */
    fun setLockSecretB(secret: String): Boolean {
        val hash = lockSecretHash(_lockType.value, secret)
        if (hash.isEmpty()) return false
        if (hash == _lockSecretHash.value) return false
        _lockSecretB.value = hash
        _lockSecretBConfigured.value = true
        persist { store.edit { it[KEY_LOCK_SECRET_B] = hash } }
        return true
    }

    fun clearLockSecretB() {
        _lockSecretB.value = ""
        _lockSecretBConfigured.value = false
        persist { store.edit { it.remove(KEY_LOCK_SECRET_B) } }
    }

    /** B 界面里隐藏 / 恢复某个应用。 */
    fun toggleBHiddenApp(packageName: String) {
        val next = _bHiddenApps.value.toMutableSet().apply {
            if (!add(packageName)) remove(packageName)
        }
        _bHiddenApps.value = next
        persist { store.edit { it[KEY_B_HIDDEN_APPS] = next.joinToString(",") } }
    }

    fun setLockEnabled(enabled: Boolean) {
        if (enabled && _lockSecretHash.value.isEmpty()) return
        _lockEnabled.value = enabled
        if (!enabled) _locked.value = false
        persist { store.edit { it[KEY_LOCK_ENABLED] = enabled } }
    }

    fun clearLock() {
        _lockEnabled.value = false
        _lockSecretHash.value = ""
        _lockConfigured.value = false
        _locked.value = false
        persist {
            store.edit {
                it[KEY_LOCK_ENABLED] = false
                it.remove(KEY_LOCK_SECRET)
                it.remove(KEY_LOCK_SECRET_B)
                it.remove(KEY_B_HIDDEN_APPS)
            }
        }
    }

    /** 息屏 / 重启后进入锁定态。 */
    fun lock() {
        if (_lockEnabled.value) _locked.value = true
    }

    /** 校验密码；成功则解锁。 */
    fun unlock(input: String): Boolean {
        if (!_lockEnabled.value) {
            _locked.value = false
            return true
        }
        val hash = lockSecretHash(_lockType.value, input)
        // A 密码 → 正常界面；B 密码 → 精简界面（B 列表里的应用被隐藏）。
        if (hash == _lockSecretHash.value) {
            _bModeActive.value = false
            _locked.value = false
            return true
        }
        if (_lockSecretBConfigured.value && hash == _lockSecretB.value) {
            _bModeActive.value = true
            // 进精简界面先回表盘，避免残留在离开时的页面。
            _screenState.value = ScreenState.Face
            _locked.value = false
            return true
        }
        return false
    }

    fun setMenuTriggerGesture(gesture: TriggerGesture) {
        if (_menuTriggerGesture.value == gesture) return
        _menuTriggerGesture.value = gesture
        resolveTriggerConflict(menuIsOwner = true)
        persistDebounced("key_menu_trigger_gesture") {
            store.edit { it[KEY_MENU_TRIGGER_GESTURE] = gesture.name }
        }
    }

    fun setEffectTriggerGesture(gesture: TriggerGesture) {
        if (_effectTriggerGesture.value == gesture) return
        _effectTriggerGesture.value = gesture
        resolveTriggerConflict(menuIsOwner = false)
        persistDebounced("key_effect_trigger_gesture") {
            store.edit { it[KEY_EFFECT_TRIGGER_GESTURE] = gesture.name }
        }
    }

    /**
     * 同一按键上两种手势不能重复（否则一次按键会同时开菜单和亮光效）。
     * 冲突时把**被动那一方**的手势挪到下一个没被占用的档位。
     */
    private fun resolveTriggerConflict(menuIsOwner: Boolean) {
        if (_menuTriggerKeycode.value != _effectTriggerKeycode.value) return
        val ownerGesture = if (menuIsOwner) _menuTriggerGesture.value else _effectTriggerGesture.value
        val other = if (menuIsOwner) _effectTriggerGesture.value else _menuTriggerGesture.value
        if (ownerGesture != other) return
        val next = TriggerGesture.entries.first { it != ownerGesture }
        if (menuIsOwner) {
            _effectTriggerGesture.value = next
            persistDebounced("key_effect_trigger_gesture") {
                store.edit { it[KEY_EFFECT_TRIGGER_GESTURE] = next.name }
            }
        } else {
            _menuTriggerGesture.value = next
            persistDebounced("key_menu_trigger_gesture") {
                store.edit { it[KEY_MENU_TRIGGER_GESTURE] = next.name }
            }
        }
    }

    fun setChargingRingStyle(enabled: Boolean) {
        if (_chargingRingStyle.value == enabled) return
        _chargingRingStyle.value = enabled
        persist { store.edit { it[KEY_CHARGING_RING_STYLE] = enabled } }
    }

    fun setHandwritingApp(letter: Char, componentKey: String) {
        val key = letter.lowercaseChar()
        if (key !in 'a'..'z') return
        val value = componentKey.trim()
        if (value.isEmpty()) return
        val next = _handwritingMap.value.toMutableMap().apply { put(key, value) }
        _handwritingMap.value = next
        persistHandwritingMap(next)
    }

    fun clearHandwritingLetter(letter: Char) {
        val key = letter.lowercaseChar()
        if (key !in _handwritingMap.value) return
        val next = _handwritingMap.value.toMutableMap().apply { remove(key) }
        _handwritingMap.value = next
        persistHandwritingMap(next)
    }

    private fun persistHandwritingMap(map: Map<Char, String>) {
        val encoded = encodeHandwritingMap(map)
        persist { store.edit { it[KEY_HANDWRITING_MAP] = encoded } }
    }

    fun setEdgeGlowCornerRadiusDp(value: Int) {
        _edgeGlowCornerRadiusDp.value = normalizeOverlayMaskCornerRadiusDp(value)
        val savedValue = _edgeGlowCornerRadiusDp.value
        persistDebounced("key_edge_glow_corner_radius_dp") {
            store.edit { it[KEY_EDGE_GLOW_CORNER_RADIUS_DP] = savedValue }
        }
    }

    fun setOverlayMaskCornerRadiusDp(value: Int) {
        _overlayMaskCornerRadiusDp.value = normalizeOverlayMaskCornerRadiusDp(value)
        val savedValue = _overlayMaskCornerRadiusDp.value
        persistDebounced("key_overlay_mask_corner_radius_dp") {
            store.edit { it[KEY_OVERLAY_MASK_CORNER_RADIUS_DP] = savedValue }
        }
    }

    fun setAppListWatchFaceColors(enabled: Boolean) {
        _appListWatchFaceColors.value = enabled
        persist { store.edit { it[KEY_APP_LIST_WATCHFACE_COLORS] = enabled } }
    }

    fun setAppListRowBorderEnabled(enabled: Boolean) {
        _appListRowBorderEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_ROW_BORDER] = enabled } }
    }

    fun setAppListGridIconPlateEnabled(enabled: Boolean) {
        _appListGridIconPlateEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_GRID_ICON_PLATE] = enabled } }
    }

    fun setAppListFoldersEnabled(enabled: Boolean) {
        _appListFoldersEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_FOLDERS_ENABLED] = enabled } }
    }

    fun setAppListScrollIndicatorEnabled(enabled: Boolean) {
        _appListScrollIndicatorEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_SCROLL_INDICATOR] = enabled } }
    }

    fun setAppListEdgeAlignEnabled(enabled: Boolean) {
        _appListEdgeAlignEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_EDGE_ALIGN] = enabled } }
    }

    fun setMusicTextSwitchAnimation(id: String) {
        val normalized = MusicTextSwitchAnimations.normalizeId(id)
        _musicTextSwitchAnimation.value = normalized
        persist { store.edit { it[KEY_MUSIC_TEXT_SWITCH_ANIMATION] = normalized } }
    }

    fun setIconShadowEnabled(enabled: Boolean) {
        _iconShadowEnabled.value = enabled
        persist { store.edit { it[KEY_ICON_SHADOW] = enabled } }
    }

    fun setAppListReturnShrinkEnabled(enabled: Boolean) {
        _appListReturnShrinkEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_RETURN_SHRINK] = enabled } }
    }

    fun setLegacyAppListTransitionEnabled(enabled: Boolean) {
        _legacyAppListTransitionEnabled.value = enabled
        persist { store.edit { it[KEY_LEGACY_APP_LIST_TRANSITION] = enabled } }
    }

    fun setAppListReturnIconFloatEnabled(enabled: Boolean) {
        _appListReturnIconFloatEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_RETURN_ICON_FLOAT] = enabled } }
    }

    fun setFaceReturnShrinkEnabled(enabled: Boolean) {
        _faceReturnShrinkEnabled.value = enabled
        persist { store.edit { it[KEY_FACE_RETURN_SHRINK] = enabled } }
    }

    fun setReduceDynamicEffects(enabled: Boolean) {
        _reduceDynamicEffects.value = enabled
        persist { store.edit { it[KEY_REDUCE_DYNAMIC_EFFECTS] = enabled } }
    }

    fun setScreenShapeOverride(shape: FlueScreenShape) {
        _screenShapeOverride.value = shape
        persist { store.edit { it[KEY_SCREEN_SHAPE_OVERRIDE] = shape.name } }
    }

    fun setAppListEntrySpeedPercent(percent: Int) {
        val value = percent.coerceIn(MIN_APP_LIST_ENTRY_SPEED_PERCENT, MAX_APP_LIST_ENTRY_SPEED_PERCENT)
        if (_appListEntrySpeedPercent.value == value) return
        _appListEntrySpeedPercent.value = value
        persist { store.edit { it[KEY_APP_LIST_ENTRY_SPEED_PERCENT] = value } }
    }

    fun setAppListStaggerEnabled(enabled: Boolean) {
        _appListStaggerEnabled.value = enabled
        persist { store.edit { it[KEY_APP_LIST_STAGGER] = enabled } }
    }

    fun setActiveMotionProfile(id: String): Boolean {
        val profile = _motionProfiles.value.firstOrNull { it.id == id } ?: return false
        _activeMotionProfile.value = profile
        persist { store.edit { it[KEY_MOTION_PROFILE_ID] = profile.id } }
        return true
    }

    fun copyMotionProfile(
        sourceId: String = _activeMotionProfile.value.id,
        name: String? = null,
    ): FlueMotionProfile? {
        val source = _motionProfiles.value.firstOrNull { it.id == sourceId } ?: return null
        // 「副本 副本 副本」是老师报的问题：改成 `名字 2` / `名字 3`，并且避开已占用的名字。
        val name = name ?: flueUniqueProfileName(
            sourceName = source.name,
            existingNames = _motionProfiles.value.map { it.name },
        )
        val copy = runCatching { source.customCopy(customName = name) }.getOrNull() ?: return null
        val next = _motionProfiles.value + copy
        _motionProfiles.value = next
        _activeMotionProfile.value = copy
        persistMotionProfiles(next, copy.id)
        return copy
    }

    fun renameActiveMotionProfile(name: String): Boolean =
        updateActiveMotionProfile { it.copy(name = name.trim().take(48)) }

    fun setMotionBounceEnabled(enabled: Boolean): Boolean =
        updateActiveMotionProfile { it.copy(bounceEnabled = enabled) }

    fun setMotionEdgeStrength(value: Int): Boolean =
        updateActiveMotionProfile { it.copy(edgeStrength = value) }

    fun setMotionPhaseDuration(key: MotionPhaseKey, durationMillis: Int): Boolean =
        updateActiveMotionProfile { profile ->
            profile.withPhase(
                key,
                profile.phase(key).copy(durationMillis = durationMillis),
            )
        }

    fun setMotionPhaseHandoff(key: MotionPhaseKey, handoffMillis: Int): Boolean =
        updateActiveMotionProfile { profile ->
            profile.withPhase(
                key,
                profile.phase(key).copy(handoffMillis = handoffMillis),
            )
        }

    fun setMotionPhaseEasing(key: MotionPhaseKey, easing: MotionEasing): Boolean =
        updateActiveMotionProfile { profile ->
            profile.withPhase(key, profile.phase(key).copy(easing = easing))
        }

    fun deleteMotionProfile(id: String): Boolean {
        if (FlueMotionProfiles.isBuiltIn(id)) return false
        val current = _motionProfiles.value
        if (current.none { it.id == id }) return false
        val next = current.filterNot { it.id == id }
        val nextActive = if (_activeMotionProfile.value.id == id) {
            FlueMotionProfiles.Gentle
        } else {
            _activeMotionProfile.value
        }
        _motionProfiles.value = next
        _activeMotionProfile.value = nextActive
        persistMotionProfiles(next, nextActive.id)
        return true
    }

    fun exportMotionProfileJson(id: String = _activeMotionProfile.value.id): Result<String> =
        runCatching {
            val profile = _motionProfiles.value.firstOrNull { it.id == id }
                ?: error("找不到动画配置")
            FlueMotionProfileJson.encodeProfile(profile)
        }

    fun exportMotionProfileLibraryJson(): Result<String> = runCatching {
        FlueMotionProfileJson.encodeLibrary(
            _motionProfiles.value.filterNot { FlueMotionProfiles.isBuiltIn(it.id) },
        )
    }

    fun importMotionProfileJson(payload: String): Result<List<FlueMotionProfile>> = runCatching {
        val decoded = runCatching { FlueMotionProfileJson.decodeLibrary(payload) }
            .getOrElse { listOf(FlueMotionProfileJson.decodeProfile(payload)) }
        require(decoded.isNotEmpty()) { "配置文件中没有动画曲线" }
        val imported = decoded.map { profile ->
            profile.customCopy(
                customName = profile.name,
            )
        }
        val next = _motionProfiles.value + imported
        val nextActive = imported.last()
        _motionProfiles.value = next
        _activeMotionProfile.value = nextActive
        persistMotionProfiles(next, nextActive.id)
        imported
    }

    private fun updateActiveMotionProfile(
        transform: (FlueMotionProfile) -> FlueMotionProfile,
    ): Boolean {
        val current = _activeMotionProfile.value
        if (FlueMotionProfiles.isBuiltIn(current.id)) return false
        val updated = runCatching { transform(current).requireValid() }.getOrNull() ?: return false
        val next = _motionProfiles.value.map { profile ->
            if (profile.id == current.id) updated else profile
        }
        if (next.none { it.id == updated.id }) return false
        _motionProfiles.value = next
        _activeMotionProfile.value = updated
        persistMotionProfiles(next, updated.id)
        return true
    }

    private fun persistMotionProfiles(
        profiles: List<FlueMotionProfile>,
        activeId: String,
    ) {
        val customPayload = FlueMotionProfileJson.encodeLibrary(
            profiles.filterNot { FlueMotionProfiles.isBuiltIn(it.id) },
        )
        persist {
            store.edit {
                it[KEY_CUSTOM_MOTION_PROFILES] = customPayload
                it[KEY_MOTION_PROFILE_ID] = activeId
            }
        }
    }

    // ---- 布局档案的读写机制 -------------------------------------------------

    /**
     * 把「当前布局 + 当前选中档案」解析出来，推进所有投影 flow。
     *
     * 每次改布局、改档案、切档案之后都要调一次。这是投影的**唯一**写入口 ——
     * 别的地方直接写 `_appListFisheyeEnabled` 就会出现两份真值。
     */
    private fun applyActiveLayoutProfile() {
        val mode = _layoutMode.value
        val profile = FlueLayoutProfiles.resolve(
            id = activeLayoutProfileIds[mode],
            layoutMode = mode,
            profiles = _layoutProfiles.value,
        )
        if (_activeLayoutProfile.value != profile) _activeLayoutProfile.value = profile
        if (_appListFisheyeEnabled.value != profile.fisheyeEnabled) {
            _appListFisheyeEnabled.value = profile.fisheyeEnabled
        }
        if (_materialHoneycombTopFisheyeEnabled.value != profile.topRowExtraFisheyeEnabled) {
            _materialHoneycombTopFisheyeEnabled.value = profile.topRowExtraFisheyeEnabled
        }
        if (_appListEdgeSpacingCompressionEnabled.value != profile.edgeSpacingCompressionEnabled) {
            _appListEdgeSpacingCompressionEnabled.value = profile.edgeSpacingCompressionEnabled
        }
        if (_appListFisheyeRangeRows.value != profile.fisheyeRangeRows) {
            _appListFisheyeRangeRows.value = profile.fisheyeRangeRows
        }
        if (_appListFisheyeStrengthPercent.value != profile.fisheyeStrengthPercent) {
            _appListFisheyeStrengthPercent.value = profile.fisheyeStrengthPercent
        }
        if (_appListLeftSafeInsetPercent.value != profile.leftSafeInsetPercent) {
            _appListLeftSafeInsetPercent.value = profile.leftSafeInsetPercent
        }
        if (_honeycombCols.value != profile.narrowColumns) {
            _honeycombCols.value = profile.narrowColumns
        }
        if (_appListScalePercent.value != profile.appListScalePercent) {
            _appListScalePercent.value = profile.appListScalePercent
        }
        if (_appListFlowCrescentBulgePercent.value != profile.crescentBulgePercent) {
            _appListFlowCrescentBulgePercent.value = profile.crescentBulgePercent
        }
        val toRight = profile.crescentDirection == FlowCrescentDirection.Right
        if (_appListFlowCrescentToRight.value != toRight) {
            _appListFlowCrescentToRight.value = toRight
        }
    }

    /**
     * 改当前生效档案的一个字段。
     *
     * 与动效档案的 `updateActiveMotionProfile` 有意不同：这里**不挡内置档案** ——
     * 鱼眼滑块历来是拖了就生效，要求先复制一份才能调等于把现有交互推翻。
     * 越界值走 [FlueLayoutProfile.sanitized] 夹回来而不是整次修改失败。
     */
    private fun updateActiveLayoutProfile(
        transform: (FlueLayoutProfile) -> FlueLayoutProfile,
    ): Boolean {
        val current = _activeLayoutProfile.value
        val updated = runCatching { transform(current).sanitized().requireValid() }.getOrNull()
            ?: return false
        if (updated == current) return true
        val next = _layoutProfiles.value.map { profile ->
            if (profile.id == current.id) updated else profile
        }
        if (next.none { it.id == updated.id }) return false
        _layoutProfiles.value = next
        applyActiveLayoutProfile()
        persistLayoutProfiles(next)
        return true
    }

    /**
     * 落盘整库 + 每种布局的选中 id。
     *
     * 走防抖：鱼眼那几个滑块拖动时每帧都会调进来，`persist` 会把 DataStore 写成
     * 每帧一次。key 与档案 id 无关（整库一起写），所以只用一个防抖槽。
     */
    private fun persistLayoutProfiles(profiles: List<FlueLayoutProfile>) {
        val payload = runCatching { FlueLayoutProfileJson.encodeLibrary(profiles) }.getOrNull()
            ?: return
        val activeIdsPayload = encodeActiveLayoutProfileIds()
        persistDebounced("key_layout_profiles") {
            store.edit {
                it[KEY_LAYOUT_PROFILES] = payload
                it[KEY_ACTIVE_LAYOUT_PROFILE_IDS] = activeIdsPayload
            }
        }
    }

    private fun encodeActiveLayoutProfileIds(): String {
        val json = org.json.JSONObject()
        activeLayoutProfileIds.forEach { (mode, id) -> json.put(mode.name, id) }
        return json.toString()
    }

    /**
     * 解析每种布局的选中 id。任何一项坏了 / 缺了就退回该布局的默认档，
     * 不让一条脏记录把四种布局的选择全带走。
     */
    private fun decodeActiveLayoutProfileIds(payload: String?): Map<LayoutMode, String> {
        val parsed = payload
            ?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
        return LayoutMode.entries.associateWith { mode ->
            parsed?.optString(mode.name)?.takeIf { it.isNotBlank() }
                ?: FlueLayoutProfiles.builtInFor(mode).id
        }
    }

    // ---- 应用列表背景 -------------------------------------------------------

    /**
     * 改背景配置的**唯一**入口。
     *
     * 所有 setter 都走它：先 `sanitized()` 再落盘，于是「非法值进不了状态」只有一处
     * 需要保证。落盘走去抖 —— 模糊与遮罩两条滑块拖动时每帧都会调进来。
     */
    private fun updateAppListBackground(
        transform: (AppListBackgroundConfig) -> AppListBackgroundConfig,
    ) {
        val next = transform(_appListBackground.value).sanitized()
        if (next == _appListBackground.value) return
        _appListBackground.value = next
        val payload = runCatching { AppListBackgroundJson.encode(next) }.getOrNull() ?: return
        persistDebounced("key_app_list_background") {
            store.edit { it[KEY_APP_LIST_BACKGROUND] = payload }
        }
    }

    fun setAppListBackgroundMode(mode: AppListBackgroundMode) {
        updateAppListBackground { it.copy(mode = mode) }
    }

    fun setAppListBackgroundColor(argb: Int) {
        updateAppListBackground { it.copy(customColorArgb = argb) }
    }

    fun setAppListBackgroundBlurPercent(percent: Int) {
        updateAppListBackground { it.copy(blurPercent = percent) }
    }

    fun setAppListBackgroundScrimPercent(percent: Int) {
        updateAppListBackground { it.copy(scrimPercent = percent) }
    }

    fun setAppListFlowShapeCurve(curve: FlowShapeCurve) {
        updateActiveLayoutProfile { it.copy(flowShapeCurve = curve) }
    }

    fun resetAppListBackgroundEffects() {
        updateAppListBackground {
            it.copy(
                blurPercent = AppListBackgroundConfig.DEFAULT_BLUR_PERCENT,
                scrimPercent = AppListBackgroundConfig.DEFAULT_SCRIM_PERCENT,
            )
        }
    }

    /**
     * 换 / 清自定义背景图。
     *
     * 传 `null` 只清路径、**不动 mode** —— 清了图之后 `effectiveMode` 会自动落回纯色
     * （见 `AppListBackgroundConfig.effectiveMode`），而 mode 留着，老师重新选一张图就
     * 立刻回到自定义图片档，不用再点一次模式行。
     */
    fun setAppListBackgroundImagePath(path: String?) {
        updateAppListBackground { it.copy(imagePath = path) }
    }

    // ---- 布局档案的对外操作 -------------------------------------------------

    /** 给当前布局切一份档案。id 不属于当前布局时不动。 */
    fun setActiveLayoutProfile(id: String): Boolean {
        val mode = _layoutMode.value
        val profile = _layoutProfiles.value
            .firstOrNull { it.id == id && it.layoutMode == mode }
            ?: return false
        activeLayoutProfileIds = activeLayoutProfileIds + (mode to profile.id)
        applyActiveLayoutProfile()
        persistLayoutProfiles(_layoutProfiles.value)
        return true
    }

    /** 复制当前档案并切过去。新档案跟着当前布局。 */
    fun copyLayoutProfile(
        sourceId: String = _activeLayoutProfile.value.id,
        name: String? = null,
    ): FlueLayoutProfile? {
        val source = _layoutProfiles.value.firstOrNull { it.id == sourceId } ?: return null
        // 同上：同一种布局下的档案之间不重名。
        val name = name ?: flueUniqueProfileName(
            sourceName = source.name,
            existingNames = _layoutProfiles.value
                .filter { it.layoutMode == source.layoutMode }
                .map { it.name },
        )
        val copy = runCatching { source.customCopy(customName = name) }.getOrNull() ?: return null
        val next = _layoutProfiles.value + copy
        _layoutProfiles.value = next
        activeLayoutProfileIds = activeLayoutProfileIds + (copy.layoutMode to copy.id)
        applyActiveLayoutProfile()
        persistLayoutProfiles(next)
        return copy
    }

    fun renameActiveLayoutProfile(name: String): Boolean =
        updateActiveLayoutProfile { it.copy(name = name.trim().take(48)) }

    /** 删档案。每种布局的默认档不能删 —— 删了就没有可回落的档。 */
    fun deleteLayoutProfile(id: String): Boolean {
        if (FlueLayoutProfiles.isBuiltIn(id)) return false
        val current = _layoutProfiles.value
        val victim = current.firstOrNull { it.id == id } ?: return false
        val next = current.filterNot { it.id == id }
        _layoutProfiles.value = next
        if (activeLayoutProfileIds[victim.layoutMode] == id) {
            activeLayoutProfileIds = activeLayoutProfileIds +
                (victim.layoutMode to FlueLayoutProfiles.builtInFor(victim.layoutMode).id)
        }
        applyActiveLayoutProfile()
        persistLayoutProfiles(next)
        return true
    }

    /** 把当前档案的参数退回该布局的出厂值（名字与 id 保留）。 */
    fun resetActiveLayoutProfile(): Boolean {
        val current = _activeLayoutProfile.value
        val preset = FlueLayoutProfiles.builtInFor(current.layoutMode)
        return updateActiveLayoutProfile {
            preset.copy(id = current.id, name = current.name, layoutMode = current.layoutMode)
        }
    }

    fun exportLayoutProfileJson(id: String = _activeLayoutProfile.value.id): Result<String> =
        runCatching {
            val profile = _layoutProfiles.value.firstOrNull { it.id == id }
                ?: error("布局档案不存在")
            FlueLayoutProfileJson.encodeProfile(profile)
        }

    fun exportLayoutProfileLibraryJson(): Result<String> = runCatching {
        FlueLayoutProfileJson.encodeLibrary(_layoutProfiles.value)
    }

    /**
     * 导入档案。
     *
     * 与动效导入的一处差别：这里的 id 可能撞上已有的默认档（导出的整库就含默认档），
     * 撞了就**覆盖**同 id 那一份，而不是拒收或者生一个新 id —— 老师的用法是
     * 「导出 → 清数据 → 导入还原」，那条路必须能把默认档的调参也还原回来。
     */
    fun importLayoutProfileJson(payload: String): Result<List<FlueLayoutProfile>> = runCatching {
        val decoded = runCatching { FlueLayoutProfileJson.decodeLibrary(payload) }
            .getOrElse { listOf(FlueLayoutProfileJson.decodeProfile(payload)) }
        require(decoded.isNotEmpty()) { "布局档案为空" }
        val importedById = decoded.associateBy { it.id }
        val merged = _layoutProfiles.value.map { existing ->
            importedById[existing.id] ?: existing
        }
        val existingIds = _layoutProfiles.value.mapTo(mutableSetOf()) { it.id }
        val next = FlueLayoutProfiles.withMissingBuiltIns(
            merged + decoded.filterNot { it.id in existingIds },
        )
        _layoutProfiles.value = next
        decoded.firstOrNull { it.layoutMode == _layoutMode.value }?.let { sameMode ->
            activeLayoutProfileIds = activeLayoutProfileIds + (sameMode.layoutMode to sameMode.id)
        }
        applyActiveLayoutProfile()
        persistLayoutProfiles(next)
        decoded
    }

    fun setShowStepCountEnabled(enabled: Boolean) {
        _showStepCount.value = enabled
        persist { store.edit { it[KEY_SHOW_STEP_COUNT] = enabled } }
    }

    fun setChargingAnimationEnabled(enabled: Boolean) {
        if (_chargingAnimationEnabled.value == enabled) return
        _chargingAnimationEnabled.value = enabled
        persist { store.edit { it[KEY_CHARGING_ANIMATION] = enabled } }
    }

    fun setChargingBlurPercent(percent: Int) {
        val value = percent.coerceIn(0, MAX_CHARGING_BLUR_PERCENT)
        if (_chargingBlurPercent.value == value) return
        _chargingBlurPercent.value = value
        persist { store.edit { it[KEY_CHARGING_BLUR_PERCENT] = value } }
    }

    fun setQuickMenuEnabled(enabled: Boolean) {
        if (_quickMenuEnabled.value == enabled) return
        _quickMenuEnabled.value = enabled
        if (!enabled) _quickMenuVisible.value = false
        persist { store.edit { it[KEY_QUICK_MENU_ENABLED] = enabled } }
    }

    fun setQuickMenuIconPercent(percent: Int) {
        val value = percent.coerceIn(MIN_QUICK_MENU_ICON_PERCENT, MAX_QUICK_MENU_ICON_PERCENT)
        if (_quickMenuIconPercent.value == value) return
        _quickMenuIconPercent.value = value
        persist { store.edit { it[KEY_QUICK_MENU_ICON_PERCENT] = value } }
    }

    fun setQuickMenuFlyMs(ms: Int) {
        val value = ms.coerceIn(MIN_QUICK_MENU_FLY_MS, MAX_QUICK_MENU_FLY_MS)
        if (_quickMenuFlyMs.value == value) return
        _quickMenuFlyMs.value = value
        persist { store.edit { it[KEY_QUICK_MENU_FLY_MS] = value } }
    }

    fun setQuickMenuBouncePercent(percent: Int) {
        val value = percent.coerceIn(0, 100)
        if (_quickMenuBouncePercent.value == value) return
        _quickMenuBouncePercent.value = value
        persist { store.edit { it[KEY_QUICK_MENU_BOUNCE_PERCENT] = value } }
    }

    fun setQuickMenuOvershootPercent(percent: Int) {
        val value = percent.coerceIn(0, 100)
        if (_quickMenuOvershootPercent.value == value) return
        _quickMenuOvershootPercent.value = value
        persist { store.edit { it[KEY_QUICK_MENU_OVERSHOOT_PERCENT] = value } }
    }

    fun setQuickMenuCenterApp(componentKey: String) {
        val value = componentKey.trim()
        if (_quickMenuCenterApp.value == value) return
        _quickMenuCenterApp.value = value
        persist { store.edit { it[KEY_QUICK_MENU_CENTER_APP] = value } }
    }

    fun setQuickMenuBlurPercent(percent: Int) {
        val value = percent.coerceIn(0, 100)
        if (_quickMenuBlurPercent.value == value) return
        _quickMenuBlurPercent.value = value
        persist { store.edit { it[KEY_QUICK_MENU_BLUR_PERCENT] = value } }
    }

    fun setChargingPercentSize(sizeSp: Int) {
        val value = sizeSp.coerceIn(MIN_CHARGING_PERCENT_SIZE, MAX_CHARGING_PERCENT_SIZE)
        if (_chargingPercentSize.value == value) return
        _chargingPercentSize.value = value
        persist { store.edit { it[KEY_CHARGING_PERCENT_SIZE] = value } }
    }

    fun setWatchFaceChargingPowerTextEnabled(enabled: Boolean) {
        _watchFaceChargingPowerText.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_CHARGING_POWER_TEXT] = enabled } }
    }

    fun setWatchFaceTextEntryAnimationEnabled(enabled: Boolean) {
        _watchFaceTextEntryAnimation.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_TEXT_ENTRY_ANIMATION] = enabled } }
    }

    fun setWatchFaceTextExitAnimationEnabled(enabled: Boolean) {
        _watchFaceTextExitAnimation.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_TEXT_EXIT_ANIMATION] = enabled } }
    }

    fun setWatchFaceStatusIndicatorsEnabled(enabled: Boolean) {
        _watchFaceStatusIndicators.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_STATUS_INDICATORS] = enabled } }
    }

    fun setWatchFaceDndIndicatorEnabled(enabled: Boolean) {
        _watchFaceDndIndicator.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_DND_INDICATOR] = enabled } }
    }

    fun setWatchFaceBottomFadeEnabled(enabled: Boolean) {
        _watchFaceBottomFadeEnabled.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_BOTTOM_FADE] = enabled } }
    }

    fun setWatchFaceLongPressMode(mode: WatchFaceLongPressMode) {
        _watchFaceLongPressMode.value = mode
        persist { store.edit { it[KEY_WATCHFACE_LONG_PRESS_MODE] = mode.encode() } }
    }

    /**
     * 当前生效的画布配置：**每表盘覆盖 → App 默认**。
     *
     * [faceId] 传空串等价于「问全局默认」。
     */
    fun effectiveWatchfaceCanvasSettings(faceId: String): WatchCanvasSettings =
        _watchfaceCanvasOverrides.value[faceId] ?: _watchfaceCanvasDefault.value

    /** 该表盘是否跟随全局默认（即覆盖表里没有它）。 */
    fun watchfaceCanvasFollowsDefault(faceId: String): Boolean =
        faceId !in _watchfaceCanvasOverrides.value

    /** 写 App 级默认。跟随默认的表盘会立刻一起变。 */
    fun setWatchfaceCanvasDefault(settings: WatchCanvasSettings) {
        if (_watchfaceCanvasDefault.value == settings) return
        _watchfaceCanvasDefault.value = settings
        persist {
            store.edit {
                it[KEY_WATCHFACE_CANVAS_DEFAULT] = settings.encode()
                // 存量键跟着同步，方便回滚到旧版 APK 时画面不跳。
                it[KEY_WATCHMAKER_FORCE_FILL] = settings.preset == WatchCanvasPreset.FILL
            }
        }
    }

    /**
     * 写某个表盘的覆盖配置。写入即意味着该表盘**不再**跟随全局默认。
     */
    fun setWatchfaceCanvasOverride(faceId: String, settings: WatchCanvasSettings) {
        if (faceId.isBlank()) return
        val current = _watchfaceCanvasOverrides.value
        if (current[faceId] == settings) return
        val updated = current + (faceId to settings)
        _watchfaceCanvasOverrides.value = updated
        persistWatchfaceCanvasOverrides(updated)
    }

    /**
     * 切换某表盘的「跟随全局默认」。
     *
     * 关掉跟随时把**当前生效值**快照进覆盖表 —— 否则用户一关开关画面就跳到出厂
     * 默认，而他们的意图只是「从现在这个样子开始自己调」。
     */
    fun setWatchfaceCanvasFollowsDefault(faceId: String, follow: Boolean) {
        if (faceId.isBlank()) return
        val current = _watchfaceCanvasOverrides.value
        val updated = if (follow) {
            if (faceId !in current) return
            current - faceId
        } else {
            if (faceId in current) return
            current + (faceId to _watchfaceCanvasDefault.value)
        }
        _watchfaceCanvasOverrides.value = updated
        persistWatchfaceCanvasOverrides(updated)
    }

    /** 丢弃已卸载表盘的覆盖配置，别让它们在偏好里无限堆积。 */
    private fun pruneWatchfaceCanvasOverrides(removedIds: Set<String>) {
        if (removedIds.isEmpty()) return
        val current = _watchfaceCanvasOverrides.value
        val updated = current - removedIds
        if (updated.size == current.size) return
        _watchfaceCanvasOverrides.value = updated
        persistWatchfaceCanvasOverrides(updated)
    }

    private fun persistWatchfaceCanvasOverrides(overrides: Map<String, WatchCanvasSettings>) {
        val encoded = encodeWatchfaceCanvasOverrides(overrides)
        persist {
            store.edit {
                if (encoded.isEmpty()) it.remove(KEY_WATCHFACE_CANVAS_OVERRIDES)
                else it[KEY_WATCHFACE_CANVAS_OVERRIDES] = encoded
            }
        }
    }

    fun setWatchfaceGravityParallaxEnabled(enabled: Boolean) {
        _watchfaceGravityParallaxEnabled.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_GRAVITY_PARALLAX] = enabled } }
    }

    fun setWatchfaceGravityBackdropBlurEnabled(enabled: Boolean) {
        _watchfaceGravityBackdropBlurEnabled.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_GRAVITY_BACKDROP_BLUR] = enabled } }
    }

    /** 表盘日期语言四档：system/zh/en/ja；未知值按跟随系统兜底。 */
    fun setWatchfaceDateLocale(value: String) {
        _watchfaceDateLocale.value = value
        // 立即写进程级 override，表盘下一帧就按新语言渲染，不等 DataStore 回流。
        WatchDateLocale.override = WatchDateLocale.fromPreference(value)
        persist { store.edit { it[KEY_WATCHFACE_DATE_LOCALE] = value } }
    }

    /**
     * 切换 UI 语言。
     *
     * 同时写入 DataStore（供下次启动前 DataStore 热更新）和
     * [com.flue.launcher.i18n.FlueLocaleManager] 的 SharedPreferences（供
     * [attachBaseContext] 同步读取）。切换后调用方需重建所有 Activity
     * 才能使新语言生效（[android.app.Activity.recreate]）。
     */
    suspend fun setAppLanguage(context: android.content.Context, language: String): Boolean =
        withContext(Dispatchers.IO) {
            val result = persistLanguageSelection(
                language = language,
                saveStartupLanguage = { canonicalLanguage ->
                    com.flue.launcher.i18n.FlueLocaleManager.saveLanguage(context, canonicalLanguage)
                },
                mirrorLanguage = { canonicalLanguage ->
                    store.edit { it[KEY_APP_LANGUAGE] = canonicalLanguage }
                },
            )
            if (result.isSuccess) {
                _appLanguage.value = result.language
            }
            result.isSuccess
        }

    fun setShowNotification(show: Boolean) {
        _showNotification.value = show
        if (!show && _screenState.value == ScreenState.Notifications) {
            _screenState.value = if (_sideScreenEnabled.value) ScreenState.Stack else ScreenState.Face
        }
        persist {
            store.edit {
                it[KEY_SHOW_NOTIFICATION] = show
                it[KEY_NOTIFICATION_SETTING_MIGRATED] = true
            }
        }
    }

    fun setShowOngoingNotifications(show: Boolean) {
        _showOngoingNotifications.value = show
        persist { store.edit { it[KEY_SHOW_ONGOING_NOTIFICATIONS] = show } }
    }

    fun setWatchFaceTapHapticsEnabled(enabled: Boolean) {
        _watchFaceTapHapticsEnabled.value = enabled
        persist { store.edit { it[KEY_WATCHFACE_TAP_HAPTICS_ENABLED] = enabled } }
    }

    fun setRotaryHapticsEnabled(enabled: Boolean) {
        _rotaryHapticsEnabled.value = enabled
        persist { store.edit { it[KEY_ROTARY_HAPTICS_ENABLED] = enabled } }
    }

    fun setShowWidgetPage(show: Boolean) {
        _showWidgetPage.value = show
        if (!show && _screenState.value == ScreenState.Widgets) {
            _screenState.value = ScreenState.Face
        }
        persist { store.edit { it[KEY_SHOW_WIDGET_PAGE] = show } }
    }

    fun setShowControlCenter(show: Boolean) {
        _showControlCenter.value = show
        if (!show && _screenState.value == ScreenState.ControlCenter) {
            _screenState.value = ScreenState.Face
        }
        persist { store.edit { it[KEY_SHOW_CONTROL_CENTER] = show } }
    }

    fun setShowMusicControls(show: Boolean) {
        _showMusicControls.value = show
        persist { store.edit { it[KEY_SHOW_MUSIC_CONTROLS] = show } }
    }

    fun setShowMediaCustomActions(show: Boolean) {
        _showMediaCustomActions.value = show
        persist { store.edit { it[KEY_SHOW_MEDIA_CUSTOM_ACTIONS] = show } }
    }

    fun setSwapMusicNotificationComponents(enabled: Boolean) {
        _swapMusicNotificationComponents.value = enabled
        persist { store.edit { it[KEY_SWAP_MUSIC_NOTIFICATION_COMPONENTS] = enabled } }
    }

    fun setDoubleTapLockScreenEnabled(enabled: Boolean) {
        _doubleTapLockScreenEnabled.value = enabled
        persist { store.edit { it[KEY_DOUBLE_TAP_LOCK_SCREEN] = enabled } }
    }

    fun setFaceIgnoresBackKey(enabled: Boolean) {
        _faceIgnoresBackKey.value = enabled
        persist { store.edit { it[KEY_FACE_IGNORES_BACK_KEY] = enabled } }
    }

    fun setPowerMenuButtonEnabled(enabled: Boolean) {
        _powerMenuButtonEnabled.value = enabled
        persist { store.edit { it[KEY_POWER_MENU_BUTTON] = enabled } }
    }

    fun setAppHidden(componentKey: String, hidden: Boolean) {
        val next = _hiddenApps.value.toMutableSet().apply {
            if (hidden) add(componentKey) else remove(componentKey)
        }
        setHiddenApps(next)
    }

    fun setHiddenApps(components: Set<String>) {
        val next = components.filter(String::isNotBlank).toSet()
        _hiddenApps.value = next
        viewModelScope.launch(Dispatchers.IO) {
            appRepository.setHiddenComponents(next)
        }
        persist {
            store.edit {
                if (next.isEmpty()) it.remove(KEY_HIDDEN_APPS)
                else it[KEY_HIDDEN_APPS] = next.joinToString(",")
            }
        }
    }

    /** 音量下键呼出的七宫快捷菜单。 */
    private val _quickMenuVisible = MutableStateFlow(false)
    val quickMenuVisible: StateFlow<Boolean> = _quickMenuVisible.asStateFlow()

    fun toggleQuickMenu() {
        _quickMenuVisible.value = !_quickMenuVisible.value
    }

    /** 三击电源键呼出的屏幕边缘彩色光效（极光流动，点屏幕消失）。 */
    private val _edgeGlowVisible = MutableStateFlow(false)
    val edgeGlowVisible: StateFlow<Boolean> = _edgeGlowVisible.asStateFlow()

    fun showEdgeGlow() {
        _edgeGlowVisible.value = true
    }

    fun toggleEdgeGlow() {
        _edgeGlowVisible.value = !_edgeGlowVisible.value
    }

    fun hideEdgeGlow() {
        if (_edgeGlowVisible.value) _edgeGlowVisible.value = false
    }

    fun hideQuickMenu() {
        if (_quickMenuVisible.value) _quickMenuVisible.value = false
    }

    fun refreshIconPacks() {
        viewModelScope.launch {
            val packs = withContext(Dispatchers.IO) {
                IconPackScanner.scanInstalled(getApplication())
            }
            _availableIconPacks.value = packs
        }
    }

    fun setIconPackPackage(packageName: String?) {
        val normalized = packageName?.takeIf { it.isNotBlank() }
        if (_selectedIconPackPackage.value == normalized) return
        _selectedIconPackPackage.value = normalized
        viewModelScope.launch(Dispatchers.IO) {
            appRepository.setIconPackPackage(_selectedIconPackPackage.value)
        }
        persist {
            store.edit {
                if (_selectedIconPackPackage.value.isNullOrBlank()) {
                    it.remove(KEY_ICON_PACK_PACKAGE)
                } else {
                    it[KEY_ICON_PACK_PACKAGE] = _selectedIconPackPackage.value!!
                }
            }
        }
    }

    /**
     * 自定义图标改动后刷新回显状态并重扫图标。
     *
     * 写文件本身由 UI 侧（裁剪落盘）完成；这里只负责让进程里的两份状态跟上：
     * 设置页的开关集合，以及 `AppRepository` 里已经发出的 `AppInfo` 图标位图。
     */
    fun refreshCustomIcons() {
        viewModelScope.launch(Dispatchers.IO) {
            _customIconKeys.value = CustomIconStore.keys(getApplication())
        }
        appRepository.invalidateCustomIcons()
    }

    /** 恢复某个应用的系统图标。 */
    fun clearCustomIcon(componentKey: String) {
        viewModelScope.launch(Dispatchers.IO) {
            CustomIconStore.remove(getApplication(), componentKey)
            _customIconKeys.value = CustomIconStore.keys(getApplication())
            appRepository.invalidateCustomIcons()
        }
    }

    /** 一次性清掉所有自定义图标。 */
    fun clearAllCustomIcons() {
        viewModelScope.launch(Dispatchers.IO) {
            CustomIconStore.clear(getApplication())
            _customIconKeys.value = emptySet()
            appRepository.invalidateCustomIcons()
        }
    }

    fun refreshWatchFaces(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        cachedWatchFaces?.let { cached ->
            if (_availableWatchFaces.value != cached) {
                _availableWatchFaces.value = cached
                watchFaceScanHydrated = true
                syncSelectedWatchFace(freshScanCompleted = true)
            }
        }
        if (!force && watchFaceScanHydrated && now - lastWatchFaceRefreshAt < 25_000L) return
        lastWatchFaceRefreshAt = now
        val canSkipUnchanged = force && watchFaceScanHydrated
        val previousScanWallClockMs = lastWatchFaceScanWallClockMs
        watchFaceRefreshJob?.cancel()
        watchFaceRefreshJob = viewModelScope.launch {
            val scanStartedAt = System.currentTimeMillis()
            val scanned = withContext(Dispatchers.IO) {
                // onResume 的强制刷新也走这里。目录 stat 会随已安装素材数量
                // 增长，必须和扫描一起放在 IO，不能阻塞其他表盘的首帧。
                if (canSkipUnchanged && !watchFaceDiskChangedSince(previousScanWallClockMs)) {
                    return@withContext null
                }
                scanAllWatchFaces()
            } ?: return@launch
            // 取消的扫描不能提前推进时间基线，否则下一次可能漏掉编辑结果。
            lastWatchFaceScanWallClockMs = scanStartedAt
            publishWatchFaces(scanned)
            syncSelectedWatchFace(freshScanCompleted = true)
        }
    }

    /**
     * 表盘存储目录里有没有比 [scanWallClockMs] 更晚的改动。只递归 stat（深度封顶），
     * 不读文件内容：覆盖编辑器改 watch.xml/pxml、导入/删除表盘这三类真实变更。
     * mtime 在部分文件系统上是秒级精度，留 2s 余量宁可多扫一次也不错漏编辑结果。
     */
    private fun watchFaceDiskChangedSince(scanWallClockMs: Long): Boolean {
        if (scanWallClockMs <= 0L) return true
        val context = getApplication<Application>()
        val roots = listOf(
            WatchmakerWatchFaceStorage.rootDirectory(context),
            JbWatchFaceStorage.rootDir(context),
        )
        val slackMs = 2_000L
        val newest = roots.maxOfOrNull { root -> newestMtimeOf(root, depth = 0) } ?: 0L
        return newest > scanWallClockMs - slackMs
    }

    private fun newestMtimeOf(file: File, depth: Int): Long {
        var newest = file.lastModified()
        if (depth >= 3) return newest
        val children = runCatching { file.listFiles() }.getOrNull() ?: return newest
        for (child in children) {
            newest = maxOf(newest, newestMtimeOf(child, depth + 1))
        }
        return newest
    }

    suspend fun importJbWatchFace(uri: Uri): Result<WatchFaceDescriptor> {
        return runCatching {
            watchFaceRefreshJob?.cancel()
            val descriptor = withContext(Dispatchers.IO) {
                JbWatchFaceStorage.importArchive(getApplication(), uri)
            }
            finishImportedWatchFaceImport(descriptor)
        }
    }

    suspend fun importWatchmakerWatchFace(uri: Uri): Result<WatchFaceDescriptor> {
        return runCatching {
            watchFaceRefreshJob?.cancel()
            val descriptor = withContext(Dispatchers.IO) {
                WatchmakerWatchFaceStorage.importArchive(getApplication(), uri)
            }
            finishImportedWatchFaceImport(descriptor)
        }
    }

    /**
     * Installs an editor-produced archive through the same validator and
     * content-addressed storage path as a user-imported .watch file.
     * The caller owns the temporary file and may delete it after completion.
     */
    suspend fun importWatchmakerWatchFaceFile(archive: File): Result<WatchFaceDescriptor> {
        return runCatching {
            watchFaceRefreshJob?.cancel()
            require(archive.isFile) { "编辑后的 .watch 文件不存在" }
            val descriptor = withContext(Dispatchers.IO) {
                WatchmakerWatchFaceStorage.importArchiveFile(getApplication(), archive)
            }
            finishImportedWatchFaceImport(descriptor)
        }
    }

    /** Installs a community-store download through the standard .watch path. */
    suspend fun installWatchStoreArchive(
        archive: File,
        installAsRound: Boolean,
    ): Result<WatchFaceDescriptor> {
        return runCatching {
            watchFaceRefreshJob?.cancel()
            require(archive.isFile) { "市场下载的 .watch 文件不存在" }
            val descriptor = withContext(Dispatchers.IO) {
                val imported = WatchmakerWatchFaceStorage.importArchiveFile(
                    getApplication(),
                    archive,
                    forceNewInstall = true,
                )
                WatchEditorSession.open(getApplication(), imported).use { editor ->
                    editor.updateRootAttribute("shape", if (installAsRound) "R" else "S")
                    editor.saveCurrentRevision()
                }
                WatchmakerWatchFaceStorage.scan(getApplication())
                    .firstOrNull { it.id == imported.id }
                    ?: imported
            }
            finishImportedWatchFaceImport(descriptor)
        }
    }

    suspend fun importWatchFaceArchive(uri: Uri): Result<WatchFaceDescriptor> {
        return runCatching {
            watchFaceRefreshJob?.cancel()
            val descriptor = withContext(Dispatchers.IO) {
                withTemporaryWatchFaceArchive(uri) { archive ->
                    when (sniffWatchFaceArchive(archive)) {
                        WatchFaceArchiveKind.Watchmaker ->
                            WatchmakerWatchFaceStorage.importArchiveFile(getApplication(), archive)
                        WatchFaceArchiveKind.JbWatch -> JbWatchFaceStorage.importArchiveFile(getApplication(), archive)
                        WatchFaceArchiveKind.Unknown ->
                            error("无法识别标准 .watch/jb_watch 表盘包：需要 watch.xml")
                    }
                }
            }
            finishImportedWatchFaceImport(descriptor)
        }
    }

    private suspend fun finishImportedWatchFaceImport(descriptor: WatchFaceDescriptor): WatchFaceDescriptor {
        val scannedRaw = withContext(Dispatchers.IO) { scanAllWatchFaces() }
        val scanned = if (scannedRaw.any { it.id == descriptor.id }) {
            scannedRaw
        } else {
            scannedRaw + descriptor
        }
        publishWatchFaces(scanned)
        val selected = scanned.firstOrNull { it.id == descriptor.id } ?: descriptor
        _selectedWatchFaceId.value = selected.id
        _watchFaceLastError.value = null
        _selectedWatchFace.value = selected
        _watchFaceRefreshToken.value = _watchFaceRefreshToken.value + 1
        lastWatchFaceRefreshAt = SystemClock.elapsedRealtime()
        withContext(Dispatchers.IO) {
            store.edit {
                it[KEY_SELECTED_WATCHFACE_ID] = selected.id
                it.remove(KEY_LAST_WATCHFACE_ERROR)
            }
        }
        syncSelectedWatchFace(freshScanCompleted = true)
        return selected
    }

    fun suggestedBackupFileName(): String = FlueBackupManager.suggestedFileName(getApplication())

    suspend fun exportBackup(uri: Uri, options: FlueBackupOptions): Result<FlueBackupExportSummary> {
        return runCatching {
            withContext(Dispatchers.IO) {
                FlueBackupManager.exportBackup(getApplication(), uri, options)
            }
        }
    }

    suspend fun readBackupPreview(uri: Uri): Result<FlueBackupPreview> {
        return runCatching {
            withContext(Dispatchers.IO) {
                FlueBackupManager.readPreview(getApplication(), uri)
            }
        }
    }

    suspend fun importBackup(uri: Uri, options: FlueBackupOptions): Result<Unit> {
        return runCatching {
            val availableAppKeys = allApps.value.ifEmpty { apps.value }.map { it.componentKey }.toSet()
            withContext(Dispatchers.IO) {
                FlueBackupManager.importBackup(
                    context = getApplication(),
                    sourceUri = uri,
                    options = options,
                    availableAppKeys = availableAppKeys,
                    widgetRepository = repositories.widgetRepository
                )
            }
            refreshWatchFaces(force = true)
            refreshIconPacks()
            requestWatchFaceRefresh()
        }
    }

    suspend fun deleteImportedWatchFace(id: String): Result<Unit> {
        return deleteImportedWatchFaces(listOf(id))
    }

    suspend fun deleteImportedWatchFaces(ids: Collection<String>): Result<Unit> {
        return runCatching {
            val requestedIds = ids.asSequence().filter(String::isNotBlank).toSet()
            require(requestedIds.isNotEmpty()) { "表盘不存在" }
            val descriptors = _availableWatchFaces.value.filter {
                it.id in requestedIds && (it.isJbWatch || it.isWatchmaker)
            }
            if (descriptors.isEmpty()) error("表盘不存在")
            val failedIds = withContext(Dispatchers.IO) {
                descriptors.mapNotNull { descriptor ->
                    val deleted = when {
                        descriptor.isJbWatch -> JbWatchFaceStorage.delete(getApplication(), descriptor)
                        descriptor.isWatchmaker -> WatchmakerWatchFaceStorage.delete(getApplication(), descriptor)
                        else -> false
                    }
                    descriptor.id.takeUnless { deleted }
                }
            }
            val scanned = withContext(Dispatchers.IO) { scanAllWatchFaces() }
            publishWatchFaces(scanned)
            // 只清真正删掉的那些：删除失败的表盘还在，它的画布配置得留着。
            pruneWatchfaceCanvasOverrides(
                descriptors.map(WatchFaceDescriptor::id).toSet() - failedIds.toSet(),
            )
            if (_selectedWatchFaceId.value in requestedIds) {
                _selectedWatchFaceId.value = BUILT_IN_WATCHFACE_ID
                _watchFaceLastError.value = null
                persist {
                    store.edit {
                        it[KEY_SELECTED_WATCHFACE_ID] = BUILT_IN_WATCHFACE_ID
                        it.remove(KEY_LAST_WATCHFACE_ERROR)
                    }
                }
            }
            syncSelectedWatchFace(freshScanCompleted = true)
            _watchFaceRefreshToken.value = _watchFaceRefreshToken.value + 1
            if (failedIds.isNotEmpty()) {
                error("部分表盘删除失败：${failedIds.joinToString()}")
            }
        }
    }

    fun selectWatchFace(id: String) {
        debugForceMissingWatchFace = false
        _selectedWatchFaceId.value = id
        _watchFaceLastError.value = null
        if (isImportedArchiveId(id) && _availableWatchFaces.value.none { it.id == id }) {
            viewModelScope.launch {
                val scanned = withContext(Dispatchers.IO) { scanAllWatchFaces() }
                publishWatchFaces(scanned)
                syncSelectedWatchFace(freshScanCompleted = true)
                _watchFaceRefreshToken.value = _watchFaceRefreshToken.value + 1
                store.edit {
                    it[KEY_SELECTED_WATCHFACE_ID] = _selectedWatchFaceId.value
                    it.remove(KEY_LAST_WATCHFACE_ERROR)
                    it.remove(KEY_DEBUG_FORCE_MISSING_WATCHFACE)
                }
            }
            return
        }
        syncSelectedWatchFace()
        _watchFaceRefreshToken.value = _watchFaceRefreshToken.value + 1
        persist {
            store.edit {
                it[KEY_SELECTED_WATCHFACE_ID] = id
                it.remove(KEY_LAST_WATCHFACE_ERROR)
                it.remove(KEY_DEBUG_FORCE_MISSING_WATCHFACE)
            }
        }
    }

    /** Debug-only hook: intentionally keeps selection unresolved so the loading fallback can be tested. */
    fun selectMissingWatchFaceForDebug() {
        val missingId = "watchmaker:debug-missing"
        _selectedWatchFaceId.value = missingId
        _selectedWatchFace.value = WatchFaceDescriptor(
            id = missingId,
            type = com.flue.launcher.watchface.WatchFaceType.WATCHMAKER,
            displayName = "Debug missing watch face",
        )
        _watchFaceLastError.value = null
        _watchFaceSelectionReady.value = false
        debugForceMissingWatchFace = true
        persist {
            store.edit {
                it[KEY_SELECTED_WATCHFACE_ID] = missingId
                it[KEY_DEBUG_FORCE_MISSING_WATCHFACE] = true
            }
        }
    }

    private fun scanAllWatchFaces(): List<WatchFaceDescriptor> {
        val context = getApplication<Application>()
        return WatchFaceDescriptors.builtInDescriptors(context) +
            JbWatchFaceStorage.scan(context) +
            WatchmakerWatchFaceStorage.scan(context)
    }

    private fun publishWatchFaces(watchFaces: List<WatchFaceDescriptor>) {
        cachedWatchFaces = watchFaces
        _availableWatchFaces.value = watchFaces
        watchFaceScanHydrated = true
    }

    fun fallbackToBuiltIn(error: String? = null) {
        debugForceMissingWatchFace = false
        _selectedWatchFaceId.value = BUILT_IN_WATCHFACE_ID
        _watchFaceLastError.value = error
        syncSelectedWatchFace()
        persist {
            store.edit {
                it[KEY_SELECTED_WATCHFACE_ID] = BUILT_IN_WATCHFACE_ID
                it.remove(KEY_DEBUG_FORCE_MISSING_WATCHFACE)
                if (error.isNullOrBlank()) {
                    it.remove(KEY_LAST_WATCHFACE_ERROR)
                } else {
                    it[KEY_LAST_WATCHFACE_ERROR] = error
                }
            }
        }
    }

    /**
     * 落盘版的退回内置表盘：**等 DataStore 真的写完才返回**。
     *
     * [fallbackToBuiltIn] 走的 `persist` 是 fire-and-forget，紧接着杀进程会让
     * 写入丢掉，新进程读到的还是那块加载失败的表盘 —— 加载页那个「切换默认
     * 表盘并重启」按钮必须用这条，否则重启完还是卡在同一个地方。
     */
    suspend fun fallbackToBuiltInAndAwaitPersist(error: String? = null) {
        debugForceMissingWatchFace = false
        _selectedWatchFaceId.value = BUILT_IN_WATCHFACE_ID
        _watchFaceLastError.value = error
        syncSelectedWatchFace()
        withContext(Dispatchers.IO) {
            store.edit {
                it[KEY_SELECTED_WATCHFACE_ID] = BUILT_IN_WATCHFACE_ID
                it.remove(KEY_DEBUG_FORCE_MISSING_WATCHFACE)
                if (error.isNullOrBlank()) {
                    it.remove(KEY_LAST_WATCHFACE_ERROR)
                } else {
                    it[KEY_LAST_WATCHFACE_ERROR] = error
                }
            }
        }
    }

    fun clearWatchFaceError() {
        _watchFaceLastError.value = null
        persist { store.edit { it.remove(KEY_LAST_WATCHFACE_ERROR) } }
    }

    fun setBuiltInPhotoPath(path: String?) {
        val previousPath = _builtInPhotoPath.value
        _builtInPhotoPath.value = path
        _watchFaceRefreshToken.value = _watchFaceRefreshToken.value + 1
        previousPath?.takeIf { it != path }?.let(WatchFacePhotoCache::remove)
        if (path.isNullOrBlank()) InternalWatchFaceStorage.clearPhoto(getApplication())
        persist {
            store.edit {
                if (path.isNullOrBlank()) it.remove(KEY_BUILTIN_PHOTO_PATH)
                else it[KEY_BUILTIN_PHOTO_PATH] = path
            }
        }
    }

    fun setBuiltInVideoPath(path: String?) {
        _builtInVideoPath.value = path
        _watchFaceRefreshToken.value = _watchFaceRefreshToken.value + 1
        if (path.isNullOrBlank()) InternalWatchFaceStorage.clearVideo(getApplication())
        persist {
            store.edit {
                if (path.isNullOrBlank()) it.remove(KEY_BUILTIN_VIDEO_PATH)
                else it[KEY_BUILTIN_VIDEO_PATH] = path
            }
        }
    }

    fun setBuiltInPhotoClockPosition(position: WatchClockPosition) {
        _builtInPhotoClockPosition.value = position
        persist { store.edit { it[KEY_PHOTO_CLOCK_POSITION] = position.name } }
    }

    fun setBuiltInVideoClockPosition(position: WatchClockPosition) {
        _builtInVideoClockPosition.value = position
        persist { store.edit { it[KEY_VIDEO_CLOCK_POSITION] = position.name } }
    }

    fun setBuiltInPhotoClockSize(sizeSp: Int) {
        _builtInPhotoClockSize.value = sizeSp.coerceIn(28, 92)
        val value = _builtInPhotoClockSize.value
        persistDebounced("photo_clock_size") { store.edit { it[KEY_PHOTO_CLOCK_SIZE] = value } }
    }

    fun setBuiltInVideoClockSize(sizeSp: Int) {
        _builtInVideoClockSize.value = sizeSp.coerceIn(28, 92)
        val value = _builtInVideoClockSize.value
        persistDebounced("video_clock_size") { store.edit { it[KEY_VIDEO_CLOCK_SIZE] = value } }
    }

    fun setBuiltInPhotoClockBold(enabled: Boolean) {
        _builtInPhotoClockBold.value = enabled
        persist { store.edit { it[KEY_PHOTO_CLOCK_BOLD] = enabled } }
    }

    fun setBuiltInVideoClockBold(enabled: Boolean) {
        _builtInVideoClockBold.value = enabled
        persist { store.edit { it[KEY_VIDEO_CLOCK_BOLD] = enabled } }
    }

    fun setBuiltInVideoFillScreen(fillScreen: Boolean) {
        _builtInVideoFillScreen.value = fillScreen
        persist { store.edit { it[KEY_VIDEO_FILL_SCREEN] = fillScreen } }
    }

    fun setBuiltInVideoClockColorMode(mode: WatchClockColorMode) {
        _builtInVideoClockColorMode.value = mode
        persist { store.edit { it[KEY_VIDEO_CLOCK_COLOR_MODE] = mode.name } }
    }

    fun setBuiltInWatchFaceFontPath(path: String?) {
        _builtInWatchFaceFontPath.value = path?.takeIf { it.isNotBlank() }
        _watchFaceRefreshToken.value = _watchFaceRefreshToken.value + 1
        if (_builtInWatchFaceFontPath.value.isNullOrBlank()) {
            InternalWatchFaceStorage.clearFont(getApplication())
        }
        persist {
            store.edit {
                if (_builtInWatchFaceFontPath.value.isNullOrBlank()) {
                    it.remove(KEY_WATCHFACE_FONT_PATH)
                } else {
                    it[KEY_WATCHFACE_FONT_PATH] = _builtInWatchFaceFontPath.value!!
                }
            }
        }
    }

    fun setBuiltInPhotoClockStyle(style: WatchFaceClockStyle) {
        _builtInPhotoClockStyle.value = style
        persist { store.edit { it[KEY_PHOTO_CLOCK_STYLE] = style.name } }
    }

    fun setBuiltInVideoClockStyle(style: WatchFaceClockStyle) {
        _builtInVideoClockStyle.value = style
        persist { store.edit { it[KEY_VIDEO_CLOCK_STYLE] = style.name } }
    }

    fun setBuiltInPhotoMd3eShape(shape: WatchFaceMd3eShape) {
        _builtInPhotoMd3eShape.value = shape
        persist { store.edit { it[KEY_PHOTO_MD3E_SHAPE] = shape.name } }
    }

    fun setBuiltInVideoMd3eShape(shape: WatchFaceMd3eShape) {
        _builtInVideoMd3eShape.value = shape
        persist { store.edit { it[KEY_VIDEO_MD3E_SHAPE] = shape.name } }
    }

    fun setBuiltInPhotoUseThemeTextColor(enabled: Boolean) {
        _builtInPhotoUseThemeTextColor.value = enabled
        persist { store.edit { it[KEY_PHOTO_USE_THEME_TEXT_COLOR] = enabled } }
    }

    fun setBuiltInVideoUseThemeTextColor(enabled: Boolean) {
        _builtInVideoUseThemeTextColor.value = enabled
        persist { store.edit { it[KEY_VIDEO_USE_THEME_TEXT_COLOR] = enabled } }
    }

    fun setBuiltInPhotoTextColorArgb(argb: Int) {
        _builtInPhotoTextColorArgb.value = argb
        persistDebounced("photo_text_color") { store.edit { it[KEY_PHOTO_TEXT_COLOR] = argb } }
    }

    fun setBuiltInVideoTextColorArgb(argb: Int) {
        _builtInVideoTextColorArgb.value = argb
        persistDebounced("video_text_color") { store.edit { it[KEY_VIDEO_TEXT_COLOR] = argb } }
    }

    fun setBuiltInPhotoMd3eAutoColors(enabled: Boolean) {
        _builtInPhotoMd3eAutoColors.value = enabled
        persist { store.edit { it[KEY_PHOTO_MD3E_AUTO_COLORS] = enabled } }
    }

    fun setBuiltInVideoMd3eAutoColors(enabled: Boolean) {
        _builtInVideoMd3eAutoColors.value = enabled
        persist { store.edit { it[KEY_VIDEO_MD3E_AUTO_COLORS] = enabled } }
    }

    fun setBuiltInPhotoMd3eTextColorArgb(argb: Int) {
        _builtInPhotoMd3eTextColorArgb.value = argb
        persistDebounced("photo_md3e_text_color") { store.edit { it[KEY_PHOTO_MD3E_TEXT_COLOR] = argb } }
    }

    fun setBuiltInVideoMd3eTextColorArgb(argb: Int) {
        _builtInVideoMd3eTextColorArgb.value = argb
        persistDebounced("video_md3e_text_color") { store.edit { it[KEY_VIDEO_MD3E_TEXT_COLOR] = argb } }
    }

    fun setBuiltInPhotoMd3eFaceColorArgb(argb: Int) {
        _builtInPhotoMd3eFaceColorArgb.value = argb
        persistDebounced("photo_md3e_face_color") { store.edit { it[KEY_PHOTO_MD3E_FACE_COLOR] = argb } }
    }

    fun setBuiltInVideoMd3eFaceColorArgb(argb: Int) {
        _builtInVideoMd3eFaceColorArgb.value = argb
        persistDebounced("video_md3e_face_color") { store.edit { it[KEY_VIDEO_MD3E_FACE_COLOR] = argb } }
    }

    fun setBuiltInPhotoMd3eHourColorArgb(argb: Int) {
        _builtInPhotoMd3eHourColorArgb.value = argb
        persistDebounced("photo_md3e_hour_color") { store.edit { it[KEY_PHOTO_MD3E_HOUR_COLOR] = argb } }
    }

    fun setBuiltInVideoMd3eHourColorArgb(argb: Int) {
        _builtInVideoMd3eHourColorArgb.value = argb
        persistDebounced("video_md3e_hour_color") { store.edit { it[KEY_VIDEO_MD3E_HOUR_COLOR] = argb } }
    }

    fun setBuiltInPhotoMd3eMinuteColorArgb(argb: Int) {
        _builtInPhotoMd3eMinuteColorArgb.value = argb
        persistDebounced("photo_md3e_minute_color") { store.edit { it[KEY_PHOTO_MD3E_MINUTE_COLOR] = argb } }
    }

    fun setBuiltInVideoMd3eMinuteColorArgb(argb: Int) {
        _builtInVideoMd3eMinuteColorArgb.value = argb
        persistDebounced("video_md3e_minute_color") { store.edit { it[KEY_VIDEO_MD3E_MINUTE_COLOR] = argb } }
    }

    fun setBuiltInPhotoMd3eSecondColorArgb(argb: Int) {
        _builtInPhotoMd3eSecondColorArgb.value = argb
        persistDebounced("photo_md3e_second_color") { store.edit { it[KEY_PHOTO_MD3E_SECOND_COLOR] = argb } }
    }

    fun setBuiltInVideoMd3eSecondColorArgb(argb: Int) {
        _builtInVideoMd3eSecondColorArgb.value = argb
        persistDebounced("video_md3e_second_color") { store.edit { it[KEY_VIDEO_MD3E_SECOND_COLOR] = argb } }
    }

    fun setBuiltInPhotoShowSeconds(enabled: Boolean) {
        _builtInPhotoShowSeconds.value = enabled
        persist { store.edit { it[KEY_PHOTO_SHOW_SECONDS] = enabled } }
    }

    fun setBuiltInVideoShowSeconds(enabled: Boolean) {
        _builtInVideoShowSeconds.value = enabled
        persist { store.edit { it[KEY_VIDEO_SHOW_SECONDS] = enabled } }
    }

    fun setBuiltInPhotoCustomText(text: String) {
        val normalized = text.take(32)
        _builtInPhotoCustomText.value = normalized
        persistDebounced("photo_custom_text") {
            store.edit {
                if (normalized.isBlank()) it.remove(KEY_PHOTO_CUSTOM_TEXT)
                else it[KEY_PHOTO_CUSTOM_TEXT] = normalized
            }
        }
    }

    fun setBuiltInVideoCustomText(text: String) {
        val normalized = text.take(32)
        _builtInVideoCustomText.value = normalized
        persistDebounced("video_custom_text") {
            store.edit {
                if (normalized.isBlank()) it.remove(KEY_VIDEO_CUSTOM_TEXT)
                else it[KEY_VIDEO_CUSTOM_TEXT] = normalized
            }
        }
    }

    fun setBuiltInManagerThumbnails(enabled: Boolean) {
        _builtInManagerThumbnails.value = enabled
        persist { store.edit { it[KEY_BUILTIN_MANAGER_THUMBNAILS] = enabled } }
    }

    fun setHideFromRecents(enabled: Boolean) {
        _hideFromRecents.value = enabled
        persist { store.edit { it[KEY_HIDE_FROM_RECENTS] = enabled } }
    }

    fun setWatchStoreSegmentedDownload(enabled: Boolean) {
        _watchStoreSegmentedDownload.value = enabled
        // 立刻生效，不等落盘：下一次下载读的是这个字段。
        FlueDownloadTuning.segmentedDownloads = enabled
        persist { store.edit { it[KEY_WATCH_STORE_SEGMENTED_DOWNLOAD] = enabled } }
    }

    fun setGlassHighlightEnabled(enabled: Boolean) {
        _glassHighlightEnabled.value = enabled
        persist { store.edit { it[KEY_GLASS_HIGHLIGHT] = enabled } }
    }

    fun setWidgetGlassHighlightEnabled(enabled: Boolean) {
        _widgetGlassHighlightEnabled.value = enabled
        persist { store.edit { it[KEY_WIDGET_GLASS_HIGHLIGHT] = enabled } }
    }

    fun requestWatchFaceRefresh() {
        _watchFaceRefreshToken.value = _watchFaceRefreshToken.value + 1
    }

    fun setSideScreenShortcut(slotIndex: Int, componentKey: String?) {
        if (slotIndex !in 0 until SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY) return
        val next = _sideScreenShortcuts.value.toMutableList().apply {
            this[slotIndex] = componentKey?.takeIf { it.isNotBlank() }
        }
        _sideScreenShortcuts.value = next
        persist {
            store.edit { prefs ->
                val serialized = serializeSideScreenShortcuts(next)
                if (serialized.isEmpty()) {
                    prefs.remove(KEY_SIDE_SCREEN_SHORTCUTS)
                } else {
                    prefs[KEY_SIDE_SCREEN_SHORTCUTS] = serialized
                }
            }
        }
    }

    suspend fun querySideScreenAppShortcuts(app: AppInfo): List<ShortcutInfo> =
        withContext(Dispatchers.IO) {
            appRepository.queryLaunchableShortcuts(app.packageName)
        }

    suspend fun setSideScreenAppShortcut(slotIndex: Int, shortcutInfo: ShortcutInfo): Boolean {
        if (slotIndex !in 0 until SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY) return false
        val componentKey = withContext(Dispatchers.IO) {
            appRepository.pinAndAddShortcut(shortcutInfo)
        } ?: return false
        setSideScreenShortcut(slotIndex, componentKey)
        return true
    }

    fun removeSideScreenShortcut(slotIndex: Int) {
        setSideScreenShortcut(slotIndex, null)
    }

    fun swapSideScreenShortcuts(fromIndex: Int, toIndex: Int) {
        if (fromIndex == toIndex) return
        if (fromIndex !in 0 until SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY || toIndex !in 0 until SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY) return
        val next = _sideScreenShortcuts.value.toMutableList()
        val item = next[fromIndex]
        next[fromIndex] = next[toIndex]
        next[toIndex] = item
        _sideScreenShortcuts.value = next
        persist {
            store.edit { prefs ->
                val serialized = serializeSideScreenShortcuts(next)
                if (serialized.isEmpty()) {
                    prefs.remove(KEY_SIDE_SCREEN_SHORTCUTS)
                } else {
                    prefs[KEY_SIDE_SCREEN_SHORTCUTS] = serialized
                }
            }
        }
    }

    fun toggleNotificationGroup(packageName: String) {
        if (packageName.isBlank()) return
        _expandedNotificationGroups.value = _expandedNotificationGroups.value.toMutableSet().apply {
            if (!add(packageName)) remove(packageName)
        }
        _revealedNotificationTarget.value = null
    }

    fun collapseNotificationGroups() {
        if (_expandedNotificationGroups.value.isNotEmpty()) {
            _expandedNotificationGroups.value = emptySet()
        }
        _revealedNotificationTarget.value = null
    }

    fun expandAllNotificationGroups() {
        val expandable = _notificationGroups.value
            .filter { it.entries.size > 1 }
            .map(NotificationGroupUi::packageName)
            .toSet()
        if (expandable.isNotEmpty()) {
            _expandedNotificationGroups.value = expandable
        }
        _revealedNotificationTarget.value = null
    }

    fun dismissNotificationGroup(packageName: String) {
        val keys = _notificationGroups.value
            .firstOrNull { it.packageName == packageName }
            ?.entries
            ?.filter(NotificationEntryUi::isClearable)
            ?.map(NotificationEntryUi::key)
            .orEmpty()
        if (keys.isNotEmpty()) {
            markNotificationsDismissed(keys)
            WLauncherNotificationListener.dismissNotifications(keys)
        }
        _expandedNotificationGroups.value = _expandedNotificationGroups.value - packageName
        _revealedNotificationTarget.value = null
    }

    fun dismissNotification(key: String) {
        if (key.isBlank()) return
        markNotificationsDismissed(listOf(key))
        WLauncherNotificationListener.dismissNotification(key)
        _revealedNotificationTarget.value = null
    }

    fun dismissAllNotifications() {
        val keys = _notificationGroups.value
            .flatMap(NotificationGroupUi::entries)
            .filter(NotificationEntryUi::isClearable)
            .map(NotificationEntryUi::key)
            .distinct()
        if (keys.isEmpty()) return
        markNotificationsDismissed(keys)
        WLauncherNotificationListener.dismissNotifications(keys)
        _expandedNotificationGroups.value = emptySet()
        _revealedNotificationTarget.value = null
    }

    fun runNotificationAction(actionKey: String): Boolean {
        if (actionKey.isBlank()) return false
        _revealedNotificationTarget.value = null
        return WLauncherNotificationListener.runNotificationAction(actionKey)
    }

    fun setRevealedNotificationTarget(target: NotificationRevealTarget?) {
        _revealedNotificationTarget.value = target
    }

    fun refreshNotificationAccess() {
        val application = getApplication<Application>()
        val component = ComponentName(application, WLauncherNotificationListener::class.java)
        val enabledListeners = Settings.Secure.getString(
            application.contentResolver,
            "enabled_notification_listeners"
        )
        val granted = enabledListeners
            ?.split(':')
            ?.mapNotNull { ComponentName.unflattenFromString(it) }
            ?.any { it.packageName == component.packageName && it.className == component.className }
            ?: false
        _notificationAccessGranted.value = granted || WLauncherNotificationListener.isConnected()
        if (granted) {
            WLauncherNotificationListener.requestRebindIfNeeded(application)
        }
    }

    fun isAccessibilityServiceEnabled(): Boolean {
        val application = getApplication<Application>()
        return com.flue.launcher.service.FlueAccessibilityService.isEnabled(application) ||
            com.flue.launcher.service.FlueAccessibilityService.isConnected()
    }

    private fun markNotificationsDismissed(keys: Collection<String>) {
        if (keys.isEmpty()) return
        _pendingDismissedNotificationKeys.value = _pendingDismissedNotificationKeys.value + keys
    }

    fun moveApp(command: AppListCommand.Move): Boolean {
        val snapshot = runCatching {
            AppListSnapshot.create(
                generation = SystemClock.elapsedRealtime(),
                entries = apps.value.map { it.toNativeAppListEntry() },
            )
        }.getOrNull() ?: return false
        val reordered = AppListReducer.reduce(snapshot.entries, command)
        if (reordered === snapshot.entries) return false
        setAppOrder(reordered.map { it.key.value })
        return true
    }

    fun resetSettings() {
        val defaultBlurEnabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        _layoutMode.value = LayoutMode.Honeycomb
        _themeMode.value = DEFAULT_THEME_MODE
        _uiStyle.value = DEFAULT_UI_STYLE
        _themePalette.value = DEFAULT_THEME_PALETTE
        // 重置回默认档 = 柔和。
        _activeMotionProfile.value = FlueMotionProfiles.Gentle
        _motionProfiles.value = FlueMotionProfiles.builtIns
        _sideScreenEnabled.value = true
        _sideScreenShortcutRows.value = 2
        _sideScreenShortcutCols.value = 4
        _sideScreenShortcuts.value = List(SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY) { null }
        _sideScreenWidgetSlots.value = emptyList()
        _blurEnabled.value = defaultBlurEnabled
        _edgeBlurEnabled.value = false
        _lowResIcons.value = false
        _animationOverrideEnabled.value = true
        _splashIcon.value = true
        _splashDelay.value = 500
        _directLaunchAppListEnabled.value = false
        _honeycombCols.value = 3
        _legacyCircularIcons.value = true
        _honeycombTopBlur.value = 4
        _honeycombBottomBlur.value = 4
        _honeycombEdgeBlurRadius.value = 4f
        _honeycombTopFade.value = 30
        _honeycombBottomFade.value = 30
        // 布局档案整库退回出厂，四种布局各一份；投影由 applyActiveLayoutProfile 推。
        _layoutProfiles.value = FlueLayoutProfiles.builtIns
        activeLayoutProfileIds =
            FlueLayoutProfiles.builtIns.associate { it.layoutMode to it.id }
        applyActiveLayoutProfile()
        // 背景整份退回「纯色跟随系统」。落盘的自定义图片故意**不删**：恢复默认是改设置，
        // 不是清用户文件；重新选到自定义图片档时那张图还在。
        _appListBackground.value = AppListBackgroundConfig.Default
        _appListScalePercent.value = 100
        _globalUiScalePercent.value = 100
        _overlayMaskCornerRadiusDp.value = DEFAULT_OVERLAY_MASK_CORNER_RADIUS_DP
        _edgeGlowCornerRadiusDp.value = DEFAULT_EDGE_GLOW_CORNER_RADIUS_DP
        _handwritingMap.value = emptyMap()
        _menuTriggerKeycode.value = android.view.KeyEvent.KEYCODE_F9
        _effectTriggerKeycode.value = android.view.KeyEvent.KEYCODE_F9
        _lockEnabled.value = false
        _lockSecretHash.value = ""
        _lockConfigured.value = false
        _lockSecretB.value = ""
        _lockSecretBConfigured.value = false
        _bHiddenApps.value = emptySet()
        _bModeActive.value = false
        _locked.value = false
        _menuTriggerGesture.value = TriggerGesture.DOUBLE
        _effectTriggerGesture.value = TriggerGesture.DOUBLE
        _chargingRingStyle.value = false
        _widgetGlassHighlightEnabled.value = true
        _appListWatchFaceColors.value = false
        _appListRowBorderEnabled.value = false
        _appListGridIconPlateEnabled.value = false
        _appListFoldersEnabled.value = false
        _appListScrollIndicatorEnabled.value = true
        _appListEdgeAlignEnabled.value = true
        _musicTextSwitchAnimation.value = MusicTextSwitchAnimations.DEFAULT_ID
        _iconShadowEnabled.value = true
        _appListReturnShrinkEnabled.value = true
        _faceReturnShrinkEnabled.value = true
        _legacyAppListTransitionEnabled.value = true
        _appListReturnIconFloatEnabled.value = false
        _reduceDynamicEffects.value = false
        _screenShapeOverride.value = FlueScreenShape.SQUARE
        _appListStaggerEnabled.value = true
        _appListStaggerStrengthPercent.value = DEFAULT_APP_LIST_STAGGER_STRENGTH_PERCENT
        _appListEdgeShrinkEnabled.value = true
        _appListEdgeShrinkDp.value = DEFAULT_APP_LIST_EDGE_SHRINK_DP
        _appListEdgeShrinkEndDp.value = DEFAULT_APP_LIST_EDGE_SHRINK_END_DP
        _iconOverlayLayouts.value = emptySet()
        _appListEdgeTailTop.value = DEFAULT_APP_LIST_EDGE_TAIL_PERCENT
        _appListEdgeTailBottom.value = DEFAULT_APP_LIST_EDGE_TAIL_PERCENT
        _appListEntryOvershootPercent.value = DEFAULT_APP_LIST_ENTRY_OVERSHOOT_PERCENT
        _appListEntryOvershootMs.value = DEFAULT_APP_LIST_ENTRY_OVERSHOOT_MS
        _gravityTiltHoldMs.value = DEFAULT_GRAVITY_TILT_HOLD_MS
        _gravityInverted.value = false
        _gravityTiltScrollEnabled.value = true
        _appListEntryEasing.value = com.flue.launcher.applist.nativeview.NativeEntryEasing.PROFILE
        _appListEntrySpeedPercent.value = DEFAULT_APP_LIST_ENTRY_SPEED_PERCENT
        _motionProfiles.value = FlueMotionProfiles.builtIns
        _activeMotionProfile.value = FlueMotionProfiles.Gentle
        _showStepCount.value = false
        _showNotification.value = true
        _showOngoingNotifications.value = false
        _watchFaceTapHapticsEnabled.value = true
        _rotaryHapticsEnabled.value = true
        _showWidgetPage.value = true
        _showControlCenter.value = true
        _showMusicControls.value = true
        _showMediaCustomActions.value = true
        _swapMusicNotificationComponents.value = false
        _doubleTapLockScreenEnabled.value = false
        _faceIgnoresBackKey.value = false
        _diveTransitionEnabled.value = false
        _diveExitDurationMs.value = DEFAULT_DIVE_EXIT_DURATION_MS
        _lightBackgroundDarknessPercent.value = 0
        _powerMenuButtonEnabled.value = false
        _watchFaceChargingPowerText.value = true
        _chargingAnimationEnabled.value = false
        _chargingBlurPercent.value = DEFAULT_CHARGING_BLUR_PERCENT
        _chargingPercentSize.value = DEFAULT_CHARGING_PERCENT_SIZE
        _quickMenuBlurPercent.value = DEFAULT_QUICK_MENU_BLUR_PERCENT
        _overlayBlurPercent.value = DEFAULT_OVERLAY_BLUR_PERCENT
        _overlayButtonTranslucency.value = DEFAULT_OVERLAY_BUTTON_TRANSLUCENCY_PERCENT
        _overlayPanelTint.value = DEFAULT_OVERLAY_PANEL_TINT_PERCENT
        _overlayButtonBrightness.value = DEFAULT_OVERLAY_BUTTON_BRIGHTNESS_PERCENT
        _quickMenuEnabled.value = true
        _quickMenuIconPercent.value = DEFAULT_QUICK_MENU_ICON_PERCENT
        _quickMenuFlyMs.value = DEFAULT_QUICK_MENU_FLY_MS
        _quickMenuCenterApp.value = ""
        _quickMenuSlotApps.value = emptyMap()
        _quickMenuCenterIsBack.value = false
        _quickMenuBouncePercent.value = DEFAULT_QUICK_MENU_BOUNCE_PERCENT
        _quickMenuButtonAlphaPercent.value = DEFAULT_QUICK_MENU_BUTTON_ALPHA_PERCENT
        _quickMenuOvershootPercent.value = DEFAULT_QUICK_MENU_OVERSHOOT_PERCENT
        _watchFaceTextEntryAnimation.value = true
        _watchFaceTextExitAnimation.value = true
        _watchFaceStatusIndicators.value = true
        _watchFaceDndIndicator.value = true
        _watchFaceBottomFadeEnabled.value = false
        _watchFaceLongPressMode.value = WatchFaceLongPressMode.CARDS
        _watchfaceCanvasDefault.value = WatchCanvasSettings.GLOBAL_DEFAULT
        _watchfaceCanvasOverrides.value = emptyMap()
        // 这一项的写盘半区在下面的 store.edit 里，StateFlow 半区必须同步复位，
        // 否则 reset 后 UI 还显示旧值、下一次落盘又把旧值写回去。
        _watchfaceGravityParallaxEnabled.value = true
        _watchfaceGravityBackdropBlurEnabled.value = false
        _watchfaceDateLocale.value = WatchDateLocale.PREFERENCE_SYSTEM
        WatchDateLocale.override = null
        _hiddenApps.value = emptySet()
        _selectedIconPackPackage.value = null
        debugForceMissingWatchFace = false
        _selectedWatchFaceId.value = BUILT_IN_WATCHFACE_ID
        _selectedWatchFace.value = WatchFaceDescriptors.builtInDescriptor(
            getApplication<Application>(),
            BUILT_IN_WATCHFACE_ID,
        )
        _watchFaceLastError.value = null
        _builtInPhotoClockPosition.value = WatchClockPosition.CENTER
        _builtInVideoClockPosition.value = WatchClockPosition.CENTER
        _builtInPhotoClockSize.value = 64
        _builtInVideoClockSize.value = 64
        _builtInPhotoClockBold.value = false
        _builtInVideoClockBold.value = false
        _builtInVideoFillScreen.value = true
        _builtInVideoClockColorMode.value = WatchClockColorMode.AUTO
        _builtInWatchFaceFontPath.value = null
        _builtInPhotoClockStyle.value = WatchFaceClockStyle.DIGITAL
        _builtInVideoClockStyle.value = WatchFaceClockStyle.DIGITAL
        _builtInPhotoMd3eShape.value = WatchFaceMd3eShape.COOKIE
        _builtInVideoMd3eShape.value = WatchFaceMd3eShape.COOKIE
        _builtInPhotoUseThemeTextColor.value = true
        _builtInVideoUseThemeTextColor.value = true
        _builtInPhotoTextColorArgb.value = 0xFFFFFFFF.toInt()
        _builtInVideoTextColorArgb.value = 0xFFFFFFFF.toInt()
        _builtInPhotoMd3eAutoColors.value = true
        _builtInVideoMd3eAutoColors.value = true
        _builtInPhotoMd3eTextColorArgb.value = 0xFF202938.toInt()
        _builtInVideoMd3eTextColorArgb.value = 0xFF202938.toInt()
        _builtInPhotoMd3eFaceColorArgb.value = 0xFFEAF1FF.toInt()
        _builtInVideoMd3eFaceColorArgb.value = 0xFFEAF1FF.toInt()
        _builtInPhotoMd3eHourColorArgb.value = 0xFF334155.toInt()
        _builtInVideoMd3eHourColorArgb.value = 0xFF334155.toInt()
        _builtInPhotoMd3eMinuteColorArgb.value = 0xFF5F84B6.toInt()
        _builtInVideoMd3eMinuteColorArgb.value = 0xFF5F84B6.toInt()
        _builtInPhotoMd3eSecondColorArgb.value = 0xFF806EA4.toInt()
        _builtInVideoMd3eSecondColorArgb.value = 0xFF806EA4.toInt()
        _builtInPhotoShowSeconds.value = false
        _builtInVideoShowSeconds.value = false
        _builtInPhotoCustomText.value = ""
        _builtInVideoCustomText.value = ""
        _builtInManagerThumbnails.value = true
        _hideFromRecents.value = true
        _watchStoreSegmentedDownload.value = true
        FlueDownloadTuning.segmentedDownloads = true
        InternalWatchFaceStorage.clearFont(getApplication())
        appRepository.setHiddenComponents(emptySet())
        appRepository.setIconRenderingOptions(
            packageName = null,
            legacyCircular = true,
            iconSize = 128
        )
        persist {
            store.edit {
                it[KEY_LAYOUT] = LayoutMode.Honeycomb.name
                it[KEY_THEME_MODE] = DEFAULT_THEME_MODE.name
                it[KEY_SETTINGS_THEME_MODE] = ThemeMode.LIGHT.name
                it[KEY_WIDGET_CARD_COLOR_MODE] = 0
                it[KEY_UI_STYLE] = DEFAULT_UI_STYLE.name
                it[KEY_THEME_PALETTE] = DEFAULT_THEME_PALETTE.name
                it[KEY_SIDE_SCREEN_ENABLED] = true
                it[KEY_SIDE_SCREEN_SHORTCUT_ROWS] = 2
                it[KEY_SIDE_SCREEN_SHORTCUT_COLS] = 4
                it[KEY_BLUR] = defaultBlurEnabled
                it[KEY_EDGE_BLUR] = false
                it[KEY_LOW_RES] = false
                it[KEY_ANIMATION_OVERRIDE] = true
                it[KEY_SPLASH_ICON] = true
                it[KEY_SPLASH_DELAY] = 500
                it[KEY_DIRECT_LAUNCH_APP_LIST] = false
                it[KEY_HONEYCOMB_COLS] = 3
                it[KEY_HONEYCOMB_TOP_BLUR] = 4
                it[KEY_HONEYCOMB_BOTTOM_BLUR] = 4
                it[KEY_HONEYCOMB_EDGE_BLUR_TENTHS] = 40
                it[KEY_HONEYCOMB_TOP_FADE] = 0
                it[KEY_HONEYCOMB_BOTTOM_FADE] = 0
                it[KEY_APP_LIST_FISHEYE] = true
                it[KEY_MATERIAL_HONEYCOMB_TOP_FISHEYE] = false
                it[KEY_APP_LIST_FISHEYE_RANGE_ROWS] = 4
                it[KEY_APP_LIST_FISHEYE_STRENGTH_PERCENT] = 100
                it[KEY_APP_LIST_EDGE_SPACING_COMPRESSION] = true
                it[KEY_APP_LIST_LEFT_SAFE_INSET_PERCENT] = 0
                // 扁平键上面那六行只为「降级回旧版还能读到默认值」保留；
                // 真正生效的是下面这一库。
                it[KEY_LAYOUT_PROFILES] =
                    FlueLayoutProfileJson.encodeLibrary(FlueLayoutProfiles.builtIns)
                it[KEY_ACTIVE_LAYOUT_PROFILE_IDS] = encodeActiveLayoutProfileIds()
                it[KEY_APP_LIST_BACKGROUND] =
                    AppListBackgroundJson.encode(AppListBackgroundConfig.Default)
                it[KEY_APP_LIST_SCALE_PERCENT] = 100
                it[KEY_GLOBAL_UI_SCALE_PERCENT] = 100
                it[KEY_OVERLAY_MASK_CORNER_RADIUS_DP] = DEFAULT_OVERLAY_MASK_CORNER_RADIUS_DP
                it[KEY_EDGE_GLOW_CORNER_RADIUS_DP] = DEFAULT_EDGE_GLOW_CORNER_RADIUS_DP
                it.remove(KEY_HANDWRITING_MAP)
                it[KEY_MENU_TRIGGER_KEYCODE] = android.view.KeyEvent.KEYCODE_F9
                it[KEY_EFFECT_TRIGGER_KEYCODE] = android.view.KeyEvent.KEYCODE_F9
                it[KEY_MENU_TRIGGER_GESTURE] = TriggerGesture.DOUBLE.name
                it[KEY_LOCK_ENABLED] = false
                it.remove(KEY_LOCK_SECRET)
                it.remove(KEY_LOCK_SECRET_B)
                it.remove(KEY_B_HIDDEN_APPS)
                it[KEY_EFFECT_TRIGGER_GESTURE] = TriggerGesture.LONG.name
                it[KEY_CHARGING_RING_STYLE] = false
                it[KEY_GLASS_HIGHLIGHT] = true
                it[KEY_WIDGET_GLASS_HIGHLIGHT] = true
                it[KEY_APP_LIST_WATCHFACE_COLORS] = false
                it[KEY_APP_LIST_ROW_BORDER] = false
                it[KEY_APP_LIST_GRID_ICON_PLATE] = true
                it[KEY_APP_LIST_FOLDERS_ENABLED] = true
                it[KEY_APP_LIST_SCROLL_INDICATOR] = false
                it[KEY_APP_LIST_EDGE_ALIGN] = true
                it.remove(KEY_REMOVED_FAST_FLOW_ANIMATION)
                it[KEY_MUSIC_TEXT_SWITCH_ANIMATION] = MusicTextSwitchAnimations.DEFAULT_ID
                it.remove(KEY_REMOVED_TWO_TONE_ICONS)
                it[KEY_ICON_SHADOW] = true
                it.remove(booleanPreferencesKey("classic_return_animation_enabled"))
                it[KEY_APP_LIST_RETURN_SHRINK] = true
                it[KEY_FACE_RETURN_SHRINK] = false
                it[KEY_LEGACY_APP_LIST_TRANSITION] = true
                it[KEY_APP_LIST_RETURN_ICON_FLOAT] = false
                it[KEY_REDUCE_DYNAMIC_EFFECTS] = false
                it.remove(KEY_SCREEN_SHAPE_OVERRIDE)
                it[KEY_APP_LIST_STAGGER] = false
                it[KEY_MOTION_PROFILE_ID] = FlueMotionProfiles.GENTLE_ID
                it[KEY_CUSTOM_MOTION_PROFILES] = FlueMotionProfileJson.encodeLibrary(emptyList())
                it[KEY_SHOW_STEP_COUNT] = false
                it[KEY_LEGACY_CIRCULAR_ICONS] = true
                it[KEY_SHOW_NOTIFICATION] = true
                it[KEY_SHOW_ONGOING_NOTIFICATIONS] = false
                it[KEY_WATCHFACE_TAP_HAPTICS_ENABLED] = true
                it[KEY_ROTARY_HAPTICS_ENABLED] = true
                it[KEY_SHOW_WIDGET_PAGE] = true
                it[KEY_SHOW_CONTROL_CENTER] = true
                it[KEY_SHOW_MUSIC_CONTROLS] = true
                it[KEY_SHOW_MEDIA_CUSTOM_ACTIONS] = true
                it[KEY_SWAP_MUSIC_NOTIFICATION_COMPONENTS] = true
                it[KEY_DOUBLE_TAP_LOCK_SCREEN] = false
                it[KEY_FACE_IGNORES_BACK_KEY] = false
                it[KEY_DIVE_TRANSITION_ENABLED] = false
                it[KEY_DIVE_EXIT_DURATION_MS] = DEFAULT_DIVE_EXIT_DURATION_MS
                it[KEY_LIGHT_BG_DARKNESS_PERCENT] = 0
                it[KEY_POWER_MENU_BUTTON] = false
                it[KEY_CHARGING_ANIMATION] = true
                it[KEY_CHARGING_BLUR_PERCENT] = DEFAULT_CHARGING_BLUR_PERCENT
                it[KEY_CHARGING_PERCENT_SIZE] = DEFAULT_CHARGING_PERCENT_SIZE
                it[KEY_QUICK_MENU_BLUR_PERCENT] = DEFAULT_QUICK_MENU_BLUR_PERCENT
                it[KEY_QUICK_MENU_ENABLED] = true
                it[KEY_QUICK_MENU_ICON_PERCENT] = DEFAULT_QUICK_MENU_ICON_PERCENT
                it[KEY_QUICK_MENU_FLY_MS] = DEFAULT_QUICK_MENU_FLY_MS
                it.remove(KEY_QUICK_MENU_CENTER_APP)
                it[KEY_QUICK_MENU_CENTER_IS_BACK] = false
                it[KEY_QUICK_MENU_BOUNCE_PERCENT] = DEFAULT_QUICK_MENU_BOUNCE_PERCENT
                it[KEY_QUICK_MENU_BUTTON_ALPHA_PERCENT] = DEFAULT_QUICK_MENU_BUTTON_ALPHA_PERCENT
                it[KEY_QUICK_MENU_OVERSHOOT_PERCENT] = DEFAULT_QUICK_MENU_OVERSHOOT_PERCENT
                it[KEY_WATCHFACE_CHARGING_POWER_TEXT] = true
                it[KEY_WATCHFACE_TEXT_ENTRY_ANIMATION] = true
                it[KEY_WATCHFACE_TEXT_EXIT_ANIMATION] = true
                it[KEY_WATCHFACE_STATUS_INDICATORS] = true
                it[KEY_WATCHFACE_DND_INDICATOR] = true
                it[KEY_WATCHFACE_BOTTOM_FADE] = false
                it[KEY_WATCHFACE_LONG_PRESS_MODE] = WatchFaceLongPressMode.CARDS.encode()
                it[KEY_WATCHMAKER_FORCE_FILL] = false
                it.remove(KEY_WATCHFACE_CANVAS_DEFAULT)
                it.remove(KEY_WATCHFACE_CANVAS_OVERRIDES)
                it[KEY_WATCHFACE_GRAVITY_PARALLAX] = true
                it[KEY_WATCHFACE_GRAVITY_BACKDROP_BLUR] = false
                it.remove(KEY_WATCHFACE_DATE_LOCALE)
                it[KEY_NOTIFICATION_SETTING_MIGRATED] = true
                it.remove(KEY_SIDE_SCREEN_SHORTCUTS)
                it.remove(KEY_SIDE_SCREEN_WIDGETS)
                it.remove(KEY_HIDDEN_APPS)
                it.remove(KEY_ICON_PACK_PACKAGE)
                it[KEY_SELECTED_WATCHFACE_ID] = BUILT_IN_WATCHFACE_ID
                it.remove(KEY_DEBUG_FORCE_MISSING_WATCHFACE)
                it[KEY_PHOTO_CLOCK_POSITION] = WatchClockPosition.CENTER.name
                it[KEY_VIDEO_CLOCK_POSITION] = WatchClockPosition.CENTER.name
                it[KEY_PHOTO_CLOCK_SIZE] = 64
                it[KEY_VIDEO_CLOCK_SIZE] = 64
                it[KEY_PHOTO_CLOCK_BOLD] = false
                it[KEY_VIDEO_CLOCK_BOLD] = false
                it[KEY_VIDEO_FILL_SCREEN] = true
                it[KEY_VIDEO_CLOCK_COLOR_MODE] = WatchClockColorMode.AUTO.name
                it.remove(KEY_WATCHFACE_FONT_PATH)
                it[KEY_PHOTO_CLOCK_STYLE] = WatchFaceClockStyle.DIGITAL.name
                it[KEY_VIDEO_CLOCK_STYLE] = WatchFaceClockStyle.DIGITAL.name
                it[KEY_PHOTO_MD3E_SHAPE] = WatchFaceMd3eShape.COOKIE.name
                it[KEY_VIDEO_MD3E_SHAPE] = WatchFaceMd3eShape.COOKIE.name
                it[KEY_PHOTO_USE_THEME_TEXT_COLOR] = true
                it[KEY_VIDEO_USE_THEME_TEXT_COLOR] = true
                it[KEY_PHOTO_TEXT_COLOR] = 0xFFFFFFFF.toInt()
                it[KEY_VIDEO_TEXT_COLOR] = 0xFFFFFFFF.toInt()
                it[KEY_PHOTO_MD3E_AUTO_COLORS] = true
                it[KEY_VIDEO_MD3E_AUTO_COLORS] = true
                it[KEY_PHOTO_MD3E_TEXT_COLOR] = 0xFF202938.toInt()
                it[KEY_VIDEO_MD3E_TEXT_COLOR] = 0xFF202938.toInt()
                it[KEY_PHOTO_MD3E_FACE_COLOR] = 0xFFEAF1FF.toInt()
                it[KEY_VIDEO_MD3E_FACE_COLOR] = 0xFFEAF1FF.toInt()
                it[KEY_PHOTO_MD3E_HOUR_COLOR] = 0xFF334155.toInt()
                it[KEY_VIDEO_MD3E_HOUR_COLOR] = 0xFF334155.toInt()
                it[KEY_PHOTO_MD3E_MINUTE_COLOR] = 0xFF5F84B6.toInt()
                it[KEY_VIDEO_MD3E_MINUTE_COLOR] = 0xFF5F84B6.toInt()
                it[KEY_PHOTO_MD3E_SECOND_COLOR] = 0xFF806EA4.toInt()
                it[KEY_VIDEO_MD3E_SECOND_COLOR] = 0xFF806EA4.toInt()
                it[KEY_PHOTO_SHOW_SECONDS] = false
                it[KEY_VIDEO_SHOW_SECONDS] = false
                it.remove(KEY_PHOTO_CUSTOM_TEXT)
                it.remove(KEY_VIDEO_CUSTOM_TEXT)
                it[KEY_BUILTIN_MANAGER_THUMBNAILS] = true
                it[KEY_HIDE_FROM_RECENTS] = true
                it[KEY_WATCH_STORE_SEGMENTED_DOWNLOAD] = true
                it.remove(KEY_LAST_WATCHFACE_ERROR)
            }
        }
    }

    private fun parseClockColorMode(raw: String): WatchClockColorMode {
        return runCatching { WatchClockColorMode.valueOf(raw) }.getOrDefault(WatchClockColorMode.AUTO)
    }

    private fun parseClockStyle(raw: String): WatchFaceClockStyle {
        return runCatching { WatchFaceClockStyle.valueOf(raw) }.getOrDefault(WatchFaceClockStyle.DIGITAL)
    }

    private fun parseMd3eShape(raw: String): WatchFaceMd3eShape {
        return runCatching { WatchFaceMd3eShape.valueOf(raw) }.getOrDefault(WatchFaceMd3eShape.COOKIE)
    }

    private fun persist(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            block()
        }
    }

    private fun persistDebounced(tag: String, delayMs: Long = 120, block: suspend () -> Unit) {
        pendingWriteJobs.remove(tag)?.cancel()
        pendingWriteJobs[tag] = viewModelScope.launch(Dispatchers.IO) {
            delay(delayMs)
            block()
            pendingWriteJobs.remove(tag)
        }
    }

    private fun parseClockPosition(value: String): WatchClockPosition =
        runCatching { WatchClockPosition.valueOf(value) }.getOrDefault(WatchClockPosition.CENTER)

    private fun syncSelectedWatchFace(freshScanCompleted: Boolean = false) {
        if (debugForceMissingWatchFace) {
            _watchFaceSelectionReady.value = false
            return
        }
        val requestedId = _selectedWatchFaceId.value.ifBlank { BUILT_IN_WATCHFACE_ID }
        val available = _availableWatchFaces.value
        val match = available.firstOrNull { it.id == requestedId }
        var selectionResolved = true

        when {
            match != null -> {
                _selectedWatchFace.value = match
            }
            isImportedArchiveId(requestedId) &&
                _selectedWatchFace.value.id == requestedId &&
                (
                    _selectedWatchFace.value.isJbWatch ||
                        _selectedWatchFace.value.isWatchmaker
                    ) -> Unit
            isImportedArchiveId(requestedId) && !freshScanCompleted -> {
                selectionResolved = false
                if (watchFaceRefreshJob?.isActive != true) {
                    refreshWatchFaces(force = true)
                }
            }
            watchFaceScanHydrated -> {
                val fallback = available.firstOrNull { it.id == BUILT_IN_WATCHFACE_ID }
                    ?: available.firstOrNull()
                    ?: WatchFaceDescriptors.builtInDescriptor(
                        getApplication<Application>(),
                        BUILT_IN_WATCHFACE_ID,
                    )
                _selectedWatchFace.value = fallback
                _selectedWatchFaceId.value = fallback.id
                if (watchFacePrefsHydrated && requestedId != fallback.id) {
                    persist {
                        store.edit { it[KEY_SELECTED_WATCHFACE_ID] = fallback.id }
                    }
                }
            }
            else -> {
                _selectedWatchFace.value = WatchFaceDescriptors.builtInDescriptor(
                    getApplication<Application>(),
                    BUILT_IN_WATCHFACE_ID,
                )
            }
        }

        _watchFaceSelectionReady.value = watchFacePrefsHydrated && watchFaceScanHydrated && selectionResolved
    }

    /**
     * 历史非 .watch 格式 id 不再算「已导入表盘」。旧偏好在扫描完成后会
     * 自动退回内置表盘，避免卡在空白表盘上。
     */
    private fun isImportedArchiveId(id: String): Boolean {
        return id.startsWith(JBWATCH_ID_PREFIX) ||
            id.startsWith(WATCHMAKER_ID_PREFIX)
    }

    private enum class WatchFaceArchiveKind {
        Watchmaker,
        JbWatch,
        Unknown
    }

    private inline fun <T> withTemporaryWatchFaceArchive(uri: Uri, block: (File) -> T): T {
        val context = getApplication<Application>()
        val tempZip = File.createTempFile("watchface_import_", ".zip", context.cacheDir)
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                tempZip.outputStream().use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var copied = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        copied += count.toLong()
                        if (copied > MAX_GENERIC_WATCH_ARCHIVE_BYTES) {
                            throw IllegalArgumentException(
                                "表盘包超过 ${MAX_GENERIC_WATCH_ARCHIVE_BYTES / (1024L * 1024L)}MB 限制",
                            )
                        }
                        output.write(buffer, 0, count)
                    }
                }
            } ?: error("无法读取表盘包")
            block(tempZip)
        } finally {
            tempZip.delete()
        }
    }

    private fun sniffWatchFaceArchive(archive: File): WatchFaceArchiveKind {
        return ZipFile(archive).use { zip ->
            val names = zip.entries().asSequence()
                .filterNot { it.isDirectory }
                .map { it.name.replace('\\', '/').substringAfterLast('/').lowercase(Locale.ROOT) }
                .toSet()
            when {
                // watch.xml + watch.pxml 这个组合**两套格式共用**：标准受保护表盘和
                // jbwatch 的文件结构一模一样，只按文件名分不开。判据落在
                // watch.xml 根节点的 protection 上，与标准安装器自己的判据同源
                // （见 watchArchiveDeclaresProtection 的注释）。
                //
                // 以前这里无条件判成 JbWatch：Flue 自己导出的受保护表盘（必带
                // protection="y"）从浏览器下载后手动导入就走错渲染器 —— 名字退化成
                // 「.watch」、严重卡顿、不能编辑也不能调画布；同一个包走 Flue 商店
                // 安装却正常，因为商店那条路直接调标准安装器，不经过这里。
                "watch.xml" in names && "watch.pxml" in names ->
                    if (watchArchiveDeclaresProtection(archive)) {
                        WatchFaceArchiveKind.Watchmaker
                    } else {
                        WatchFaceArchiveKind.JbWatch
                    }
                "watch.xml" in names -> WatchFaceArchiveKind.Watchmaker
                else -> WatchFaceArchiveKind.Unknown
            }
        }
    }

    private fun refreshIcons() {
        refreshIconsJob?.cancel()
        refreshIconsJob = viewModelScope.launch(Dispatchers.IO) {
            appRepository.requestRefresh(if (_lowResIcons.value) 64 else 128)
        }
    }

    private fun parseSideScreenShortcuts(raw: String?): List<String?> {
        val parts = raw
            ?.split('|')
            ?.map { it.ifBlank { null } }
            .orEmpty()
        return List(SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY) { index -> parts.getOrNull(index) }
    }

    private fun serializeSideScreenShortcuts(shortcuts: List<String?>): String {
        val normalized = List(SIDE_SCREEN_SHORTCUT_SLOT_CAPACITY) { index ->
            shortcuts.getOrNull(index)?.takeIf { it.isNotBlank() } ?: ""
        }
        return if (normalized.all(String::isEmpty)) "" else normalized.joinToString("|")
    }

    private fun parseSideScreenWidgets(raw: String?): List<String?> {
        return raw
            ?.split(if (raw.contains('|')) '|' else ',')
            ?.mapNotNull { it.takeIf { value -> value.isNotBlank() } }
            .orEmpty()
    }

    private fun serializeSideScreenWidgets(widgets: List<String?>): String {
        return widgets
            .mapNotNull { value -> value?.takeIf { it.isNotBlank() } }
            .joinToString("|")
    }

    /** 产品名（Build.PRODUCT / MODEL / DEVICE 任一）含 CD900 即认定为该设备。 */
    private fun isCd900Device(): Boolean =
        listOf(Build.PRODUCT, Build.MODEL, Build.DEVICE).any { value ->
            value.removeWhitespace().contains("CD900", ignoreCase = true)
        }

    private fun String.removeWhitespace(): String =
        replace(" ", "").replace("_", "").replace("-", "")

    private fun isXiaomi17ProSeriesDevice(): Boolean {
        val maker = listOf(Build.MANUFACTURER, Build.BRAND)
            .joinToString(" ")
            .lowercase(Locale.ROOT)
        if ("xiaomi" !in maker) return false
        return listOf(Build.MODEL, Build.DEVICE, Build.PRODUCT)
            .map { value ->
                value.lowercase(Locale.ROOT).replace(Regex("[\\s_\\-]+"), "")
            }
            .any { normalized ->
                normalized.contains("25098pn5ac") ||
                    normalized.contains("2509fpn0bc") ||
                    normalized.contains("xiaomi17pro") ||
                    normalized.contains("xiaomi17promax")
            }
    }

    private fun updateStableNotificationGroups(
        previewGroups: List<NotificationGroupUi>,
        groups: List<NotificationGroupUi>
    ) {
        if (previewGroups.isNotEmpty() || groups.isNotEmpty()) {
            pendingNotificationClearJob?.cancel()
            pendingNotificationClearJob = null
            val orderedGroups = stabilizeNotificationGroupOrder(
                previous = _notificationGroups.value,
                incoming = groups
            )
            _sideScreenPreviewGroups.value = alignNotificationPreviewOrder(
                orderedGroups = orderedGroups,
                previews = previewGroups
            )
            _notificationGroups.value = orderedGroups
            return
        }
        if (_sideScreenPreviewGroups.value.isEmpty() && _notificationGroups.value.isEmpty()) {
            return
        }
        pendingNotificationClearJob?.cancel()
        pendingNotificationClearJob = viewModelScope.launch {
            delay(220)
            _sideScreenPreviewGroups.value = emptyList()
            _notificationGroups.value = emptyList()
        }
    }

    private fun buildNotificationGroups(
        notifications: List<com.flue.launcher.service.NotifData>,
        expandedPackages: Set<String>
    ): List<NotificationGroupUi> {
        return notifications
            .groupBy { it.packageName }
            .values
            .map { group ->
                val children = group
                    .sortedByDescending { it.time }
                    .map { item ->
                        NotificationEntryUi(
                            key = item.key,
                            packageName = item.packageName,
                            groupKey = item.groupKey,
                            appLabel = item.appLabel,
                            title = item.title,
                            text = item.text,
                            time = item.time,
                            icon = item.icon,
                            isClearable = item.isClearable,
                            contentIntentAvailable = item.contentIntentAvailable,
                            isOngoing = item.isOngoing,
                            isForegroundService = item.isForegroundService,
                            actions = item.actions.map { action ->
                                NotificationActionUi(
                                    key = action.key,
                                    title = action.title
                                )
                            }
                        )
                    }
                val latest = children.first()
                NotificationGroupUi(
                    packageName = latest.packageName,
                    appLabel = latest.appLabel,
                    headerTitle = latest.appLabel,
                    icon = latest.icon,
                    latestTime = latest.time,
                    latestSummary = latest.text.ifBlank { latest.title.ifBlank { latest.appLabel } },
                    entries = children,
                    visiblePreviewEntries = children.take(1),
                    hiddenPreviewCount = (children.size - 1).coerceAtLeast(0),
                    expanded = latest.packageName in expandedPackages
                )
            }
            .sortedByDescending { it.latestTime }
    }

    private fun shouldShowNotification(item: NotifData, showOngoing: Boolean): Boolean {
        if (item.isSystemHidden) return false
        if (item.isNoisyOngoing) return false
        return showOngoing || (!item.isOngoing && !item.isForegroundService)
    }

    override fun onCleared() {
        launchJob?.cancel()
        cancelPendingReturnResolution()
        refreshIconsJob?.cancel()
        pendingNotificationClearJob?.cancel()
        appOrderWriteJob?.cancel()
        pendingWriteJobs.values.forEach(Job::cancel)
        pendingWriteJobs.clear()
        super.onCleared()
    }
}

private fun Offset.toNormalizedPoint(): NormalizedPoint = NormalizedPoint(
    x = x.coerceIn(0f, 1f),
    y = y.coerceIn(0f, 1f),
)

/**
 * 每表盘画布覆盖的行式编码：每行 `表盘id=配置编码`。
 *
 * 表盘 id 由 `builtin*` 常量或 `watchmaker_watch_<sha>` / `jbwatch_*` 构成，
 * 不含 `=` 与换行；仍然按「首个 `=` 切分」解析，这样 id 里万一混进 `=`
 * 也只会丢那一条而不是错位整张表。
 */
private fun encodeWatchfaceCanvasOverrides(
    overrides: Map<String, WatchCanvasSettings>,
): String = overrides.entries
    .filter { it.key.isNotBlank() && '=' !in it.key && '\n' !in it.key }
    .joinToString("\n") { "${it.key}=${it.value.encode()}" }

private fun decodeWatchfaceCanvasOverrides(raw: String?): Map<String, WatchCanvasSettings> {
    if (raw.isNullOrBlank()) return emptyMap()
    // DataStore 收集器每次发射都整体重跑，而这份文本在两次「真正编辑」之间
    // 几乎不变。按原文做单条记忆化，写入风暴（拖滑杆等连续写盘）期间不再
    // 每次发射都重新逐行解析。收集器在 IO 线程跑，这里无需加锁。
    decodeWatchfaceCanvasOverridesCache?.let { (payload, decoded) ->
        if (payload == raw) return decoded
    }
    val decoded = raw.lineSequence()
        .mapNotNull { line ->
            val separator = line.indexOf('=')
            if (separator <= 0) return@mapNotNull null
            val id = line.substring(0, separator)
            id to WatchCanvasSettings.decode(line.substring(separator + 1))
        }
        .toMap()
    decodeWatchfaceCanvasOverridesCache = raw to decoded
    return decoded
}

private var decodeWatchfaceCanvasOverridesCache: Pair<String, Map<String, WatchCanvasSettings>>? = null

/**
 * 大 JSON 库的按 payload 记忆化（布局档案 / 动效档案）。偏好收集器对每次
 * 写盘都全量重跑；没有这份缓存时，拖动任意一个滑杆的每一帧都会把两份
 * JSON 全文重新解析一遍。单条缓存即可：同一个 payload 的解码结果是纯函数。
 */
private var layoutProfileLibraryCache: Pair<String, List<FlueLayoutProfile>?>? = null

/** 与原实现同为「失败返回 null」：null 会走迁移路径，不能与空列表混淆。 */
private fun decodeLayoutProfileLibraryCached(payload: String): List<FlueLayoutProfile>? {
    layoutProfileLibraryCache?.let { (key, value) -> if (key == payload) return value }
    val decoded = runCatching { FlueLayoutProfileJson.decodeLibrary(payload) }.getOrNull()
    layoutProfileLibraryCache = payload to decoded
    return decoded
}

private var motionProfileLibraryCache: Pair<String, List<FlueMotionProfile>>? = null

private fun decodeMotionProfileLibraryCached(payload: String): List<FlueMotionProfile> {
    motionProfileLibraryCache?.let { (key, value) -> if (key == payload) return value }
    val decoded = runCatching { FlueMotionProfileJson.decodeLibrary(payload) }.getOrDefault(emptyList())
    motionProfileLibraryCache = payload to decoded
    return decoded
}

private fun ExternalLaunchState.sessionOrNull(): ExternalLaunchSession? = when (this) {
    ExternalLaunchState.Idle -> null
    is ExternalLaunchState.MaskEntering -> session
    is ExternalLaunchState.LaunchDispatched -> session
    is ExternalLaunchState.Backgrounded -> session
    is ExternalLaunchState.Returning -> session
    is ExternalLaunchState.Failed -> session
    is ExternalLaunchState.Cancelled -> session
    is ExternalLaunchState.Invalidated -> session
}


/* ───────────────────────── 手写字母映射的编解码 ───────────────────────── */

/** 编码成 "a=pkg/activity" 逐行；空映射编码为空串。 */
internal fun encodeHandwritingMap(map: Map<Char, String>): String =
    map.entries
        .sortedBy { it.key }
        .joinToString("\n") { "${it.key}=${it.value}" }

/** 解析映射；坏行直接跳过，不抛异常。 */
internal fun decodeHandwritingMap(raw: String?): Map<Char, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    val result = LinkedHashMap<Char, String>()
    raw.lineSequence().forEach { line ->
        val index = line.indexOf('=')
        if (index <= 0) return@forEach
        val letter = line.substring(0, index).trim().lowercase().firstOrNull() ?: return@forEach
        val value = line.substring(index + 1).trim()
        if (letter in 'a'..'z' && value.isNotEmpty()) result[letter] = value
    }
    return result
}

/** 密码哈希：固定盐 + SHA-256，别把明文写进 DataStore。 */
internal fun lockSecretHash(type: com.flue.launcher.ui.lock.LockType, secret: String): String {
    if (secret.isEmpty()) return ""
    return try {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val raw = "flue-lock:${type.name}:$secret".toByteArray()
        digest.digest(raw).joinToString("") { "%02x".format(it) }
    } catch (_: Exception) {
        ""
    }
}

/** 菜单栏槽位绑定：`slot=componentKey` 每行一条。 */
internal fun encodeQuickMenuSlotApps(map: Map<Int, String>): String =
    map.entries.sortedBy { it.key }.joinToString("\n") { "${it.key}=${it.value}" }

internal fun decodeQuickMenuSlotApps(raw: String?): Map<Int, String> =
    raw.orEmpty().split('\n').mapNotNull { line ->
        val eq = line.indexOf('=')
        if (eq <= 0) return@mapNotNull null
        val slot = line.substring(0, eq).toIntOrNull() ?: return@mapNotNull null
        val key = line.substring(eq + 1).trim()
        if (key.isEmpty()) null else slot to key
    }.toMap()
