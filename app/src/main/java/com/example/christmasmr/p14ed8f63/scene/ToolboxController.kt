package com.example.christmasmr.p14ed8f63.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * 圣诞装饰工具箱
 * - 悬浮面板按类型生成花环 / 蜡烛 / 彩灯 / 圣诞挂饰
 * - 生成后被选中，可捏合拖拽移动、双手缩放旋转（面板也提供精确微调按钮）
 * - 可将当前客厅布置一键保存到本地（下次进入自动恢复）
 */
class ToolboxController(
    private val root: Entity,
    private val random: kotlin.random.Random,
    private val audio: AudioManager,
) {
    companion object {
        const val MAX_ITEMS = 6
    }

    var onStateChanged: (() -> Unit)? = null

    /** 墙面相对 anchorRoot 的本地 z（由房间平面检测更新）。 */
    var wallLocalZ: Float = -0.62f
    /** 检测到的桌面/茶几平面点（相对 anchorRoot 本地坐标），用于默认摆放蜡烛。 */
    var tableLocal: Vector3? = null

    private class DecorItem(
        val root: Entity,
        val type: DecorType,
        var baseScale: Float,
        var yaw: Float,
        val phase: Float,
    ) {
        var selected = false
        var spawnT = 1f
        var candleLight: PointLightComponent? = null
    }

    private val items = ArrayList<DecorItem>()
    private var clock = 0f
    private var lastDragClock = -10f

    fun itemCount(): Int = items.size

    fun selectedLabel(): String = items.firstOrNull { it.selected }?.type?.label ?: "无"

    fun hasSelection(): Boolean = items.any { it.selected }

    // ---------------------------------------------------------------
    // Spawning
    // ---------------------------------------------------------------

    fun spawnDecoration(type: DecorType): Boolean {
        // 至少保留最近 6 件，超出后回收最早的一件以保证性能
        if (items.size >= MAX_ITEMS) {
            val oldest = items.removeAt(0)
            oldest.root.destroyEntity(true)
        }
        val rootEntity = Models.buildDecoration(type)
        root.addChild(rootEntity)
        val default = defaultPlacement(type)
        rootEntity.tf().setPosition(default.first)
        rootEntity.tf().setEulerAngles(EulerAngles(0f, default.second, 0f))
        rootEntity.tf().setScaleVector(Vector3(0.01f, 0.01f, 0.01f))

        val item = DecorItem(rootEntity, type, 1f, default.second, random.nextFloat() * 6.28f)
        item.spawnT = 0f
        item.selected = true
        for (other in items) other.selected = false
        // 蜡烛光源引用
        if (type == DecorType.CANDLE) {
            rootEntity.entityChildren().firstOrNull { it.entityName() == "candle_light" }?.let { light ->
                item.candleLight = light.components[PointLightComponent::class.java]
            }
        }
        items.add(item)
        audio.playBell(0.55f)
        onStateChanged?.invoke()
        return true
    }

    private fun defaultPlacement(type: DecorType): Pair<Vector3, Float> = when (type) {
        DecorType.WREATH -> Vector3(-0.86f, 1.42f, wallLocalZ + 0.05f) to 10f
        DecorType.CANDLE -> (tableLocal ?: Vector3(-0.58f, 0f, 0.40f)) to 0f
        DecorType.FAIRY_LIGHTS -> Vector3(0.08f, 1.98f, wallLocalZ + 0.06f) to 0f
        DecorType.HANGING_ORNAMENT -> Vector3(-0.76f, 1.56f, 0.14f) to 12f
    }

    fun clearAll() {
        for (it in items) it.root.destroyEntity(true)
        items.clear()
        onStateChanged?.invoke()
    }

    // ---------------------------------------------------------------
    // Interaction routing
    // ---------------------------------------------------------------

    fun decorationIndexFor(hit: Entity?): Int? {
        if (hit == null) return null
        for ((i, it) in items.withIndex()) {
            if (isDescendant(hit, it.root)) return i
        }
        return null
    }

    fun handleTap(hit: Entity): Boolean {
        val idx = decorationIndexFor(hit) ?: return false
        select(idx)
        audio.playBell(0.5f)
        return true
    }

    fun select(index: Int) {
        for ((i, it) in items.withIndex()) {
            val wasSelected = it.selected
            it.selected = (i == index)
            // 取消选中时立即还原呼吸缩放，避免留下放大的残影
            if (wasSelected && !it.selected) applyTransform(it)
        }
        onStateChanged?.invoke()
    }

    fun selectByHit(hit: Entity?): Int? {
        val idx = decorationIndexFor(hit) ?: return null
        select(idx)
        return idx
    }

    /** 手势拖拽：在世界/锚点本地坐标中平移当前选中的装饰。 */
    fun dragBy(hit: Entity?, deltaLocal: Vector3) {
        val idx = decorationIndexFor(hit) ?: return
        if (!items[idx].selected) select(idx)
        val item = items[idx]
        val p = item.root.tf().position
        val nx = (p.x + deltaLocal.x).coerceIn(-2.0f, 2.0f)
        val ny = (p.y + deltaLocal.y).coerceIn(0.03f, 2.45f)
        val nz = (p.z + deltaLocal.z).coerceIn(-1.2f, 1.0f)
        item.root.tf().setPosition(Vector3(nx, ny, nz))
        lastDragClock = clock
    }

    /** 组合变换手势（双手）：同时支持拖拽、缩放、旋转。 */
    /** 双手缩放（手势回调）：仅调整选中装饰的缩放比例，避免与拖拽手势重复平移。 */
    fun gestureScale(hit: Entity?, factor: Float) {
        val idx = decorationIndexFor(hit) ?: return
        val item = items[idx]
        if (!item.selected) select(idx)
        item.baseScale = (item.baseScale * factor).coerceIn(0.55f, 1.95f)
        applyTransform(item)
        lastDragClock = clock
    }

    /** 双手旋转（手势回调）：仅调整选中装饰的朝向。 */
    fun gestureRotate(hit: Entity?, degrees: Float) {
        val idx = decorationIndexFor(hit) ?: return
        val item = items[idx]
        if (!item.selected) select(idx)
        item.yaw += degrees
        applyTransform(item)
        lastDragClock = clock
    }

    fun transformBy(hit: Entity?, deltaLocal: Vector3, scaleFactor: Float, rotateDegrees: Float) {
        val idx = decorationIndexFor(hit) ?: return
        if (!items[idx].selected) select(idx)
        val item = items[idx]
        val p = item.root.tf().position
        item.root.tf().setPosition(
            Vector3(
                (p.x + deltaLocal.x).coerceIn(-2.0f, 2.0f),
                (p.y + deltaLocal.y).coerceIn(0.03f, 2.45f),
                (p.z + deltaLocal.z).coerceIn(-1.2f, 1.0f),
            )
        )
        item.baseScale = (item.baseScale * scaleFactor).coerceIn(0.55f, 1.95f)
        item.yaw += rotateDegrees
        applyTransform(item)
        lastDragClock = clock
    }

    fun scaleSelected(factor: Float) {
        val item = selectedItem() ?: return
        item.baseScale = (item.baseScale * factor).coerceIn(0.55f, 1.95f)
        applyTransform(item)
        onStateChanged?.invoke()
        audio.playPop(0.35f)
    }

    fun rotateSelected(deltaDegrees: Float) {
        val item = selectedItem() ?: return
        item.yaw += deltaDegrees
        applyTransform(item)
        onStateChanged?.invoke()
    }

    private fun selectedItem(): DecorItem? = items.firstOrNull { it.selected }

    private fun applyTransform(item: DecorItem) {
        val s = item.baseScale
        val pulse = if (item.selected) 1f + 0.025f * sin(clock * 4.2f + item.phase) else 1f
        item.root.tf().setScaleVector(Vector3(s * pulse, s * pulse, s * pulse))
        item.root.tf().setEulerAngles(EulerAngles(0f, item.yaw + if (item.selected) sin(clock * 1.8f) * 1.5f else 0f, 0f))
    }

    // ---------------------------------------------------------------
    // Serialization
    // ---------------------------------------------------------------

    fun serialize(): JSONObject {
        val obj = JSONObject()
        val arr = JSONArray()
        for (it in items) {
            val p = it.root.tf().position
            val o = JSONObject()
            o.put("type", it.type.name)
            o.put("x", p.x.toDouble())
            o.put("y", p.y.toDouble())
            o.put("z", p.z.toDouble())
            o.put("scale", it.baseScale.toDouble())
            o.put("yaw", it.yaw.toDouble())
            arr.put(o)
        }
        obj.put("items", arr)
        return obj
    }

    fun restore(obj: JSONObject, silent: Boolean = true) {
        clearAll()
        val arr = obj.optJSONArray("items") ?: return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = try {
                DecorType.valueOf(o.optString("type"))
            } catch (t: Throwable) {
                continue
            }
            val rootEntity = Models.buildDecoration(type)
            root.addChild(rootEntity)
            val s = o.optDouble("scale", 1.0).toFloat().coerceIn(0.55f, 1.95f)
            val yaw = o.optDouble("yaw", 0.0).toFloat()
            rootEntity.tf().setPosition(
                Vector3(
                    o.optDouble("x", 0.0).toFloat(),
                    o.optDouble("y", 1.0).toFloat(),
                    o.optDouble("z", -0.5).toFloat(),
                )
            )
            rootEntity.tf().setEulerAngles(EulerAngles(0f, yaw, 0f))
            rootEntity.tf().setScaleVector(Vector3(s, s, s))
            val item = DecorItem(rootEntity, type, s, yaw, random.nextFloat() * 6.28f)
            if (type == DecorType.CANDLE) {
                rootEntity.entityChildren().firstOrNull { it.entityName() == "candle_light" }?.let { light ->
                    item.candleLight = light.components[PointLightComponent::class.java]
                }
            }
            items.add(item)
        }
        if (!silent) onStateChanged?.invoke()
    }

    // ---------------------------------------------------------------
    // Frame update
    // ---------------------------------------------------------------

    fun tick(dt: Float) {
        clock += dt
        for (item in items) {
            if (item.spawnT < 1f) {
                item.spawnT = (item.spawnT + dt / 0.36f).coerceAtMost(1f)
                val eased = 1f - (1f - item.spawnT).pow(3f)
                val s = item.baseScale * (0.05f + 0.95f * eased)
                item.root.tf().setScaleVector(Vector3(s, s, s))
                if (item.spawnT >= 1f) applyTransform(item)
            } else if (item.selected) {
                // gentle breathing scale & micro sway on the selected decoration
                applyTransform(item)
            } else {
                // restore static transform when deselected
                // (kept cheap: only writes when needed is not tracked, 6 items max so fine)
            }
            // candle flame flicker (纯材质自发光动画，不新增动态灯，保证动态灯数量受控)
            if (item.type == DecorType.CANDLE) {
                val flame = item.root.entityChildren().firstOrNull { it.entityName() == "candle_flame" }
                if (flame != null) {
                    val k = 1f + 0.1f * sin(clock * 11f + item.phase)
                    flame.tf().setScaleVector(Vector3(0.062f * k, 0.10f * (2f - k), 0.062f * k))
                }
            }
        }
    }

    private fun isDescendant(candidate: Entity?, ancestor: Entity): Boolean {
        var e = candidate
        while (e != null) {
            if (e.entityId() == ancestor.entityId()) return true
            e = e.entityParent()
        }
        return false
    }
}
