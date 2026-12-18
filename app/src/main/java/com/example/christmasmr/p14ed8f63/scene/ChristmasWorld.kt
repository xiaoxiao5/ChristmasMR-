package com.example.christmasmr.p14ed8f63.scene

import android.content.Context
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.sense.world.WorldTrackingManager
import com.pico.spatial.sense.world.WorldTrackingResult
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.ui.foundation.content.SpatialViewAttachments
import com.pico.spatial.ui.foundation.gesture.SpatialTransformValue
import com.pico.spatial.ui.geometry.Offset3D
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 圣诞冬日 MR 客厅总控：
 * - 基于真实客厅平面检测 + 世界锚点，把整个圣诞角落在空间中锚定贴合现实环境
 * - 协调成长圣诞树 / 惊喜礼物堆 / 装饰工具箱三大核心交互
 * - 原生手势（轻点、捏合拖拽、双手缩放旋转）与双手手势追踪（挥手摇树、触碰星星）
 * - 一键保存客厅布置与暖光/彩光氛围切换
 */
class ChristmasWorld(private val context: Context) {

    companion object {
        private const val PREFS = "christmas_mr_prefs"
        private const val KEY_ANCHOR = "world_anchor_uuid"
        private const val KEY_LAYOUT = "saved_layout_v1"
        private val DEFAULT_ROOT_POS = Vector3(0f, 0f, -1.25f)
    }

    private val audio = AudioManager(context)
    private val rng = Random(java.lang.System.currentTimeMillis())
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var content: SpatialViewContent? = null
    private var anchorRoot: Entity? = null
    private var attached = false
    private var disposed = false

    var tree: TreeController? = null
        private set
    var gifts: GiftPileController? = null
        private set
    var toolbox: ToolboxController? = null
        private set

    // ---------- observable UI state ----------
    var onUiChanged: (() -> Unit)? = null
    var toast: String = ""
        private set
    var floorDetected: Boolean = false
        private set
    var wallDetected: Boolean = false
        private set
    var tableDetected: Boolean = false
        private set
    var ambienceColor: Boolean = false
        private set
    var handTrackingActive: Boolean = false
        private set

    // ---------- room / anchor ----------
    private var anchorPos: Vector3 = DEFAULT_ROOT_POS
    private var anchorRestored = false
    private var anchorUuid: UUID? = null
    private var floorY = 0f
    private var floorBestArea = 0f
    private var wallBestArea = 0f
    private var tableBestArea = 0f
    private var toastJob: Job? = null

    // ---------- lights ----------
    private var fillLight: PointLightComponent? = null
    private var treeLight: PointLightComponent? = null
    private var curFill = Color4(1f, 0.84f, 0.65f, 1f)
    private var curTree = Color4(1f, 0.82f, 0.58f, 1f)
    private var clock = 0f

    // ---------- gestures ----------
    private var activeCapsuleDrag: Int? = null
    private var activeGiftDrag: Entity? = null

    // ---------- hand tracking ----------
    private var handProvider: HandTrackingProvider? = null
    @Volatile
    private var latestLeftPalm: Vector3? = null
    @Volatile
    private var latestRightPalm: Vector3? = null
    private var prevLeftPalm: Vector3? = null
    private var prevRightPalm: Vector3? = null
    private var prevLeftTime = 0L
    private var prevRightTime = 0L

    // ===============================================================
    // Lifecycle
    // ===============================================================

    fun attach(viewContent: SpatialViewContent, attachments: SpatialViewAttachments) {
        if (attached || disposed) return
        attached = true
        content = viewContent

        val root = Entity()
        root.setEntityName("christmas_corner")
        root.tf().setPosition(anchorPos)
        viewContent.addEntity(root)
        anchorRoot = root

        tree = TreeController(root, rng, audio)
        gifts = GiftPileController(root, rng, audio)
        toolbox = ToolboxController(root, rng, audio)

        tree?.onStateChanged = { notifyUi() }
        tree?.onGrown = {
            toast("圣诞树长高啦！灯光全部点亮，飘雪与音乐开始了")
        }
        gifts?.onStateChanged = { notifyUi() }
        gifts?.onPrizeOpened = { type ->
            toast(if (type.rare) "惊喜！开出隐藏款小精灵！" else "拆出 ${type.label}！")
        }
        toolbox?.onStateChanged = { notifyUi() }

        createLights(root)

        // 悬浮 2D 面板锚定到圣诞角落：左侧状态面板 + 右侧装饰工具箱
        attachments.entity("status-panel")?.let { panel ->
            panel.tf().setPosition(Vector3(-1.08f, 1.52f, 0.30f))
            panel.tf().setEulerAngles(EulerAngles(0f, 26f, 0f))
            root.addChild(panel)
        }
        attachments.entity("toolbox-panel")?.let { panel ->
            panel.tf().setPosition(Vector3(1.16f, 1.30f, 0.30f))
            panel.tf().setEulerAngles(EulerAngles(0f, -30f, 0f))
            root.addChild(panel)
        }

        // 恢复上次保存的客厅布置与氛围
        restoreSavedLayout()

        // 空间感知：平面检测 + 世界锚点持久化 + 原生手势追踪（均带降级）
        startPlaneTracking()
        startAnchorFlow()
        startHandTracking()
        notifyUi()
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        toastJob?.cancel()
        scope.cancel()
        try {
            handProvider?.stop()
        } catch (_: Throwable) {
        }
        handProvider = null
        try {
            PlaneTrackingManager.stop()
        } catch (_: Throwable) {
        }
        audio.release()
        try {
            anchorRoot?.destroyEntity(true)
        } catch (_: Throwable) {
        }
        anchorRoot = null
        content = null
    }

    private fun createLights(root: Entity) {
        fillLight = addPointLight(root, "ambient_fill", Vector3(0f, 1.35f, 0.70f), curFill, 1.45f, 4.4f)
        treeLight = addPointLight(root, "tree_glow", Vector3(0f, 1.10f, 0.50f), curTree, 1.05f, 2.7f)
    }

    private fun addPointLight(
        root: Entity,
        name: String,
        pos: Vector3,
        color: Color4,
        intensity: Float,
        radius: Float,
    ): PointLightComponent {
        val e = Entity()
        e.setEntityName(name)
        root.addChild(e)
        e.tf().setPosition(pos)
        val c = PointLightComponent(color, intensity, radius)
        e.components.set(c)
        return c
    }

    // ===============================================================
    // Room sensing: floor / wall / table planes
    // ===============================================================

    private fun startPlaneTracking() {
        scope.launch {
            try {
                PlaneTrackingManager.start()
                val initial = PlaneTrackingManager.loadAllAnchors()
                initial.forEach { processPlane(it) }
                PlaneTrackingManager.anchorUpdates().collect { update ->
                    when (update.event) {
                        AnchorUpdate.Event.ADDED, AnchorUpdate.Event.LOADED, AnchorUpdate.Event.UPDATED -> {
                            processPlane(update.anchor)
                        }
                        else -> {}
                    }
                }
            } catch (_: Throwable) {
                // 平面感知不可用时保留默认摆放（仍贴合地面原点）
            }
        }
    }

    private fun processPlane(anchor: PlaneAnchor) {
        val root = anchorRoot ?: return
        val tf = try {
            anchor.transform
        } catch (_: Throwable) {
            return
        }
        val pos = tf.position
        val bbox = try {
            anchor.boundingBoxSize
        } catch (_: Throwable) {
            Vector2(0f, 0f)
        }
        val area = abs(bbox.x * bbox.y)
        val orientation = try {
            anchor.planeOrientation
        } catch (_: Throwable) {
            PlaneOrientation.UNKNOWN_ORIENTATION
        }
        val rootPos = root.tf().position

        when (orientation) {
            PlaneOrientation.HORIZONTAL_UPWARD -> {
                if (pos.y in -1.6f..0.38f && area > 0.25f && area > floorBestArea) {
                    floorBestArea = area
                    floorY = pos.y
                    floorDetected = true
                    if (!anchorRestored) {
                        anchorPos = Vector3(anchorPos.x, floorY, anchorPos.z)
                        root.tf().setPosition(anchorPos)
                    }
                    notifyUi()
                } else if (pos.y in 0.38f..1.18f && area > 0.08f && area > tableBestArea) {
                    val dx = pos.x
                    val dz = pos.z
                    val radial = sqrt(dx * dx + dz * dz)
                    if (radial in 0.25f..2.4f) {
                        tableBestArea = area
                        val local = Vector3(
                            (pos.x - rootPos.x).coerceIn(-1.25f, 1.25f),
                            (pos.y - rootPos.y).coerceIn(0.3f, 1.2f),
                            (pos.z - rootPos.z).coerceIn(-0.85f, 0.7f),
                        )
                        toolbox?.tableLocal = local
                        tableDetected = true
                        notifyUi()
                    }
                }
            }
            PlaneOrientation.VERTICAL -> {
                if (pos.z < -0.80f && abs(pos.x) < 1.9f && pos.y in 0.45f..2.5f && area > 0.25f && area > wallBestArea) {
                    wallBestArea = area
                    val localZ = (pos.z - rootPos.z).coerceIn(-1.7f, -0.35f)
                    toolbox?.wallLocalZ = localZ
                    wallDetected = true
                    notifyUi()
                }
            }
            else -> {}
        }
    }

    // ===============================================================
    // Persistent spatial anchor
    // ===============================================================

    private fun startAnchorFlow() {
        scope.launch {
            val saved = prefs.getString(KEY_ANCHOR, null)
            if (saved != null) {
                try {
                    val uuid = UUID.fromString(saved)
                    val result = WorldTrackingManager.loadAnchor(arrayOf(uuid))
                    if (result is WorldTrackingResult.Success) {
                        val loaded = result.data
                        val anchor = loaded?.firstOrNull()
                        if (anchor != null) {
                            val p = anchor.transform.position
                            if (p.length() < 6f) {
                                anchorUuid = anchor.anchorUUID
                                applyAnchorPosition(p, restored = true)
                                return@launch
                            }
                        }
                    }
                } catch (_: Throwable) {
                    // 恢复失败：清除旧锚点并在原地重新创建
                    prefs.edit().remove(KEY_ANCHOR).apply()
                }
            }

            // 等待平面检测结果以贴合真实地面高度（最多 0.8 秒）
            delay(800)
            if (disposed) return@launch
            val target = Vector3(anchorPos.x, if (floorDetected) floorY else anchorPos.y, anchorPos.z)
            try {
                val result = WorldTrackingManager.createAnchor(target, EulerAngles(0f, 0f, 0f))
                if (result is WorldTrackingResult.Success) {
                    val anchor = result.data
                    if (anchor != null) {
                        anchorUuid = anchor.anchorUUID
                        prefs.edit().putString(KEY_ANCHOR, anchor.anchorUUID.toString()).apply()
                        if (!anchorRestored) {
                            val p = anchor.transform.position
                            // 仅在锚点位置合理时采用，避免最首次创建时坐标跳变
                            if (p.length() < 6f) applyAnchorPosition(Vector3(p.x, target.y, p.z), restored = false)
                        }
                    }
                }
            } catch (_: Throwable) {
                // 世界锚点不可用时保持 Stage 原点默认锚定，不影响任何交互
            }
        }
    }

    private fun applyAnchorPosition(p: Vector3, restored: Boolean) {
        anchorRestored = restored || anchorRestored
        anchorPos = Vector3(p.x, p.y, p.z)
        anchorRoot?.tf()?.setPosition(anchorPos)
        notifyUi()
    }

    // ===============================================================
    // Hand tracking: wave to shake tree, touch star to burst
    // ===============================================================

    private fun startHandTracking() {
        try {
            val provider = HandTrackingProvider()
            provider.start()
            provider.addListener(object : DataProvider.DataListener<HandTrackingData> {
                override fun onProvideData(data: HandTrackingData) {
                    latestLeftPalm = extractPalm(data, true)
                    latestRightPalm = extractPalm(data, false)
                }
            })
            handProvider = provider
            handTrackingActive = true
        } catch (_: Throwable) {
            handTrackingActive = false
        }
    }

    private fun extractPalm(data: HandTrackingData, left: Boolean): Vector3? {
        return try {
            val pose = (if (left) data.left else data.right) ?: return null
            val joints = pose.handJoints
            if (joints.isEmpty()) return null
            val palm = joints.firstOrNull { it.index == HandJoint.Index.PALM } ?: joints.first()
            palm.position
        } catch (_: Throwable) {
            null
        }
    }

    private fun processHands(dt: Float) {
        val treeC = tree ?: return
        val rootPos = anchorPos
        val now = java.lang.System.nanoTime()

        processOneHand(latestLeftPalm, prevLeftPalm, prevLeftTime, now, rootPos, treeC, dt, true)
        processOneHand(latestRightPalm, prevRightPalm, prevRightTime, now, rootPos, treeC, dt, false)
    }

    private fun processOneHand(
        palm: Vector3?,
        prev: Vector3?,
        prevTime: Long,
        now: Long,
        rootPos: Vector3,
        treeC: TreeController,
        dt: Float,
        left: Boolean,
    ) {
        if (palm == null) {
            if (left) prevLeftPalm = null else prevRightPalm = null
            return
        }
        // Stage 空间 -> 圣诞角落锚点本地空间（锚点仅平移、无旋转缩放）
        val local = Vector3(palm.x - rootPos.x, palm.y - rootPos.y, palm.z - rootPos.z)
        val starPos = treeC.starLocalPos()
        if (Kit.dist(local, starPos) < 0.19f) {
            treeC.burstStar()
        }
        val crown = treeC.crownLocalPos()
        val s = treeC.currentTreeScale()
        val nearCrown = Kit.distXZ(local, Vector3(crown.x, local.y, crown.z)) < 0.58f &&
            local.y > 0.25f && local.y < 1.95f * s + 0.45f
        if (prev != null) {
            val elapsedSec = ((now - prevTime) / 1e9f).coerceIn(0.004f, 0.25f)
            val moved = Kit.dist(local, prev)
            val horizontalSpeed = Kit.distXZ(local, prev) / elapsedSec
            if (nearCrown && moved > 0.03f && horizontalSpeed > 1.35f) {
                treeC.shake()
            }
        }
        if (left) {
            prevLeftPalm = local
            prevLeftTime = now
        } else {
            prevRightPalm = local
            prevRightTime = now
        }
    }

    // ===============================================================
    // Gesture callbacks
    // ===============================================================

    fun onTap(hit: Entity?) {
        if (hit == null) return
        if (gifts?.handleTap(hit) == true) return
        if (toolbox?.handleTap(hit) == true) return
        tree?.handleTap(hit)
    }

    fun onDragStart(target: Entity?) {
        if (target == null) return
        activeCapsuleDrag = null
        activeGiftDrag = null
        val capIdx = tree?.capsuleIndexFor(target)
        if (capIdx != null) {
            val pos = tree?.capsuleLocalPos(capIdx) ?: return
            activeCapsuleDrag = capIdx
            tree?.beginCapsuleDrag(capIdx, pos)
            return
        }
        if (gifts?.boxIndexFor(target) != null) {
            activeGiftDrag = target
            return
        }
        toolbox?.selectByHit(target)
    }

    fun onDrag(target: Entity?, amount: Offset3D) {
        val delta = convertDragDelta(amount)
        val capIdx = activeCapsuleDrag
        if (capIdx != null) {
            tree?.dragCapsule(capIdx, delta)
            return
        }
        if (target == null) return
        if (gifts?.boxIndexFor(target) != null) {
            gifts?.dragOnBox(target, delta)
            return
        }
        if (toolbox?.decorationIndexFor(target) != null) {
            toolbox?.dragBy(target, delta)
        }
    }

    fun onDragEnd(target: Entity?) {
        activeCapsuleDrag?.let { tree?.endCapsuleDrag(it) }
        activeCapsuleDrag = null
        gifts?.endDrag(activeGiftDrag ?: target)
        activeGiftDrag = null
    }

    fun onDragCancel() {
        activeCapsuleDrag?.let { tree?.endCapsuleDrag(it) }
        activeCapsuleDrag = null
        activeGiftDrag?.let { gifts?.endDrag(it) }
        activeGiftDrag = null
    }

    /** 双手组合手势：只对选中的装饰生效，单独处理缩放与旋转（平移交给拖拽手势）。 */
    fun onTransform(value: SpatialTransformValue) {
        val target = value.targetEntity
        if (toolbox?.decorationIndexFor(target) == null) return
        val scale = value.scaleValue
        if (scale.isFinite() && abs(scale - 1f) > 0.015f) {
            toolbox?.gestureScale(target, scale)
        }
        val deg = value.rotation.degree
        if (deg.isFinite() && abs(deg) > 1.0f) {
            toolbox?.gestureRotate(target, deg * 0.6f)
        }
    }

    private fun convertDragDelta(px: Offset3D): Vector3 {
        val c = content
        if (c != null) {
            try {
                val origin = c.convertPosition(
                    Vector3(0f, 0f, 0f),
                    ViewCoordinateSpace.Local,
                    c.localSpatialCoordinateSpace,
                )
                val end = c.convertPosition(
                    Vector3(px.x, px.y, px.z),
                    ViewCoordinateSpace.Local,
                    c.localSpatialCoordinateSpace,
                )
                return Vector3(end.x - origin.x, end.y - origin.y, end.z - origin.z)
            } catch (_: Throwable) {
            }
        }
        // 兜底：按像素近似换算为米（视图 +Y 向下，世界 +Y 向上）
        return Vector3(px.x * 0.0012f, -px.y * 0.0012f, 0f)
    }

    // ===============================================================
    // Frame update
    // ===============================================================

    fun tick(dt: Float) {
        if (disposed || !attached) return
        clock += dt
        tree?.tick(dt)
        gifts?.tick(dt)
        toolbox?.tick(dt)
        updateAmbientLights(dt)
        processHands(dt)
    }

    private fun updateAmbientLights(dt: Float) {
        val targetFill: Color4
        val targetTree: Color4
        val fillI: Float
        val treeI: Float
        if (ambienceColor) {
            val hue = (clock * 0.085f) % 1f
            targetFill = Kit.hsv(hue, 0.62f, 1f)
            targetTree = Kit.hsv(hue + 0.33f, 0.72f, 1f)
            fillI = 1.75f
            treeI = 1.35f
        } else {
            targetFill = Color4(1f, 0.84f, 0.65f, 1f)
            targetTree = Color4(1f, 0.82f, 0.58f, 1f)
            fillI = 1.45f
            treeI = 1.05f
        }
        val k = 1f - exp(-2.6f * dt)
        curFill = Kit.lerpColor(curFill, targetFill, k)
        curTree = Kit.lerpColor(curTree, targetTree, k)
        fillLight?.let {
            it.color = curFill
            it.intensity = fillI
        }
        treeLight?.let {
            it.color = curTree
            it.intensity = treeI
        }
    }

    // ===============================================================
    // UI actions
    // ===============================================================

    fun spawnDecoration(type: DecorType) {
        toolbox?.spawnDecoration(type)
    }

    fun scaleSelected(factor: Float) = toolbox?.scaleSelected(factor)

    fun rotateSelected(delta: Float) = toolbox?.rotateSelected(delta)

    fun toggleAmbience() {
        ambienceColor = !ambienceColor
        tree?.setAmbience(ambienceColor)
        audio.playPop(0.45f)
        toast(if (ambienceColor) "氛围模式：彩光" else "氛围模式：暖光")
        notifyUi()
    }

    fun refillGifts() {
        gifts?.resetPile()
        toast("礼物堆已重新装满")
    }

    fun saveLayout() {
        val tb = toolbox ?: return
        try {
            val obj = JSONObject()
            obj.put("items", tb.serialize().optJSONArray("items"))
            obj.put("ambience", if (ambienceColor) "color" else "warm")
            obj.put("savedAt", java.lang.System.currentTimeMillis())
            prefs.edit().putString(KEY_LAYOUT, obj.toString()).apply()
            audio.playChime(0.65f)
            toast("已保存当前客厅布置")
        } catch (_: Throwable) {
            toast("保存失败，请稍后再试")
        }
    }

    private fun restoreSavedLayout() {
        val raw = prefs.getString(KEY_LAYOUT, null) ?: return
        try {
            val obj = JSONObject(raw)
            toolbox?.restore(obj, silent = true)
            if (obj.optString("ambience") == "color") {
                ambienceColor = true
                tree?.setAmbience(true)
            }
            toast("已恢复上次保存的客厅布置")
        } catch (_: Throwable) {
            prefs.edit().remove(KEY_LAYOUT).apply()
        }
    }

    private fun toast(msg: String) {
        toast = msg
        notifyUi()
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(2600)
            if (toast == msg) {
                toast = ""
                notifyUi()
            }
        }
    }

    private fun notifyUi() {
        if (!disposed) onUiChanged?.invoke()
    }

    // ---------- status getters for Compose UI ----------

    fun treeStatus(): String = tree?.progressText() ?: "小树苗成长中"

    fun giftStatus(): String = gifts?.statusText() ?: ""

    fun decorStatus(): String = "当前选中：${toolbox?.selectedLabel() ?: "无"}（共 ${toolbox?.itemCount() ?: 0} 件）"

    fun ambienceText(): String = if (ambienceColor) "当前氛围：彩光" else "当前氛围：暖光"

    fun roomStatus(): String = when {
        floorDetected && wallDetected -> "已贴合真实地面与墙面"
        floorDetected && tableDetected -> "已贴合地面与茶几"
        floorDetected -> "已贴合真实地面"
        anchorRestored -> "已恢复空间锚定位置"
        else -> "正在感知客厅空间…"
    }

    fun anchorStatus(): String = when {
        anchorRestored -> "空间锚点：已恢复"
        anchorUuid != null -> "空间锚点：已锚定"
        else -> "空间锚点：初始化中"
    }
}
