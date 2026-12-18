package com.example.christmasmr.p14ed8f63.scene

import com.example.christmasmr.p14ed8f63.scene.Kit.boxMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.pbr
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * 随机惊喜礼物堆
 * - 地面上的一堆圣诞礼盒，捏合拖动向上掀开（或轻点）拆开包装
 * - 每次随机产出姜饼人 / 圣诞袜 / 小雪人 / 松果 / 糖果，低概率触发隐藏款小精灵
 * - 拆开瞬间有包装纸撕裂飞散动画、粒子雪花、铃铛音效
 */
class GiftPileController(
    private val root: Entity,
    private val random: Random,
    private val audio: AudioManager,
) {
    var onStateChanged: (() -> Unit)? = null
    var onPrizeOpened: ((PrizeType) -> Unit)? = null

    private data class BoxSpec(val x: Float, val y: Float, val z: Float, val scale: Float, val yaw: Float)

    private class BoxData(
        val visual: GiftBoxVisual,
        val spec: BoxSpec,
    ) {
        var opened = false
        var opening = false
        var openT = 0f
        var prize: Entity? = null
        var prizeType: PrizeType? = null
        var prizeT = 0f
        var prizeLeaving = false
        var prizeLeaveT = 0f
        var dragAccum = 0f
        var lastDragClock = -10f
        var hoverLift = 0f
    }

    private class Shred(
        val entity: Entity,
        var vx: Float,
        var vy: Float,
        var vz: Float,
        var age: Float,
        val spinX: Float,
        val spinZ: Float,
    )

    private val specs = listOf(
        BoxSpec(0.86f, 0f, 0.32f, 1.08f, 8f),
        BoxSpec(0.60f, 0f, 0.48f, 0.86f, -22f),
        BoxSpec(1.10f, 0f, 0.44f, 0.90f, 26f),
        BoxSpec(0.96f, 0f, 0.08f, 0.82f, -10f),
        BoxSpec(0.84f, 0.262f, 0.31f, 0.64f, 34f),
    )
    private val boxColors = intArrayOf(0xC1272D, 0x1F7A42, 0x2B5D8A, 0xB23A48, 0xE7D8C3)
    private val ribbonColors = intArrayOf(0xFFE8B0, 0xFFF6E8, 0xF2C14E, 0xFFF3D6, 0xC1272D)

    private val boxes = ArrayList<BoxData>()
    private val shreds = ArrayList<Shred>()
    private var clock = 0f
    private var refillAt = -1f

    var openedCount = 0
        private set
    var lastPrizeLabel: String = ""
        private set
    var lastPrizeRare: Boolean = false
        private set

    init {
        for ((i, spec) in specs.withIndex()) {
            val visual = Models.buildGiftBox(boxColors[i % boxColors.size], ribbonColors[i % ribbonColors.size])
            val r = visual.root
            root.addChild(r)
            r.tf().apply {
                setPosition(Vector3(spec.x, spec.y, spec.z))
                setEulerAngles(EulerAngles(0f, spec.yaw, 0f))
                setScaleVector(Vector3(spec.scale, spec.scale, spec.scale))
            }
            boxes.add(BoxData(visual, spec))
        }
    }

    // ---------------------------------------------------------------
    // Queries & interaction routing
    // ---------------------------------------------------------------

    fun boxIndexFor(hit: Entity?): Int? {
        if (hit == null) return null
        for ((i, b) in boxes.withIndex()) {
            if (isDescendant(hit, b.visual.root)) return i
        }
        return null
    }

    fun prizeIndexFor(hit: Entity?): Int? {
        if (hit == null) return null
        for ((i, b) in boxes.withIndex()) {
            b.prize?.let { if (isDescendant(hit, it)) return i }
        }
        return null
    }

    fun allOpened(): Boolean = openedCount >= boxes.size

    fun statusText(): String {
        if (openedCount == 0) return "拖动或轻点礼盒拆开惊喜（0/${boxes.size}）"
        val rareTag = if (lastPrizeRare) "（隐藏款！）" else ""
        return "已拆礼物 $openedCount/${boxes.size} · 上次：$lastPrizeLabel$rareTag"
    }

    /** Returns true when tap was consumed by the gift pile. */
    fun handleTap(hit: Entity): Boolean {
        val pi = prizeIndexFor(hit)
        if (pi != null) {
            // 轻点已开出的惊喜物件：弹跳 + 清脆铃声
            val b = boxes[pi]
            audio.playChime(0.5f)
            b.prizeT = 0.35f
            return true
        }
        val bi = boxIndexFor(hit)
        if (bi != null) {
            val b = boxes[bi]
            if (!b.opened) openBox(bi) else if (b.prize == null) audio.playBell(0.3f)
            return true
        }
        return false
    }

    /** 手势向上掀开：累计上移量达到阈值即拆开。 */
    fun dragOnBox(hit: Entity?, deltaLocal: Vector3) {
        val bi = boxIndexFor(hit) ?: return
        val b = boxes[bi]
        if (b.opened) return
        b.lastDragClock = clock
        if (deltaLocal.y > 0f) {
            b.dragAccum += deltaLocal.y
            b.hoverLift = (b.dragAccum / 0.15f).coerceIn(0f, 1f)
            if (b.dragAccum > 0.15f) {
                openBox(bi)
            }
        }
    }

    fun endDrag(hit: Entity?) {
        val bi = boxIndexFor(hit) ?: return
        val b = boxes[bi]
        if (b.opened) return
        // 松手未达到掀开阈值：缓缓回落
        if (b.dragAccum < 0.15f) {
            b.hoverLift = 0f
            b.dragAccum = 0f
            b.visual.lid.tf().setPosition(Vector3(0f, 0.252f, 0f))
            b.visual.lid.tf().setEulerAngles(EulerAngles(0f, 0f, 0f))
            b.visual.root.tf().setScaleVector(Vector3(b.spec.scale, b.spec.scale, b.spec.scale))
        }
    }

    fun openBox(index: Int) {
        val b = boxes.getOrNull(index) ?: return
        if (b.opened) return
        b.opened = true
        b.opening = true
        b.openT = 0f
        b.dragAccum = 0f
        b.hoverLift = 0f
        openedCount += 1

        val type = PrizeType.random(random)
        b.prizeType = type
        lastPrizeLabel = type.label
        lastPrizeRare = type.rare

        // 包装撕裂声 + 圣诞铃声
        audio.playPop(0.95f)
        audio.playBell(if (type.rare) 0.95f else 0.8f)
        if (type.rare) audio.playChime(0.85f)

        // 生成惊喜物件（从盒子里弹出）
        val prize = Models.buildPrize(type)
        prize.makeInteractableSphere(0.16f)
        root.addChild(prize)
        val top = b.spec.y + 0.24f * b.spec.scale
        prize.tf().setPosition(Vector3(b.spec.x, top + 0.02f, b.spec.z))
        prize.tf().setScaleVector(Vector3(0.01f, 0.01f, 0.01f))
        b.prize = prize
        b.prizeT = 0f
        b.prizeLeaving = false

        // 撕碎的包装纸飞散
        val pieceCount = if (type.rare) 10 else 7
        for (i in 0 until pieceCount) {
            val mat = Kit.pbr(
                if (i % 2 == 0) boxColors[boxes.indexOf(b) % boxColors.size] else ribbonColors[boxes.indexOf(b) % ribbonColors.size],
                roughness = 0.5f,
            )
            val e = part(root, boxMesh, mat, name = "paper_shred")
            val ang = random.nextFloat() * 6.283f
            val px = b.spec.x + cos(ang) * 0.10f
            val py = top + 0.04f + random.nextFloat() * 0.08f
            val pz = b.spec.z + sin(ang) * 0.10f
            e.tf().setPosition(Vector3(px, py, pz))
            e.tf().setScaleVector(Vector3(0.055f, 0.012f, 0.035f))
            shreds.add(
                Shred(
                    e,
                    cos(ang) * (0.35f + random.nextFloat() * 0.55f),
                    0.55f + random.nextFloat() * 0.65f,
                    sin(ang) * (0.35f + random.nextFloat() * 0.55f),
                    0f,
                    (random.nextFloat() - 0.5f) * 520f,
                    (random.nextFloat() - 0.5f) * 420f,
                )
            )
        }

        if (allOpened()) {
            refillAt = clock + 9f
        }
        onStateChanged?.invoke()
        onPrizeOpened?.invoke(type)
    }

    fun resetPile() {
        for (b in boxes) {
            b.opened = false
            b.opening = false
            b.openT = 0f
            b.dragAccum = 0f
            b.hoverLift = 0f
            b.prize?.destroyEntity(true)
            b.prize = null
            b.prizeType = null
            b.prizeLeaving = false
            // 复原盒盖
            val lid = b.visual.lid
            lid.setEntityEnabled(true)
            lid.tf().setPosition(Vector3(0f, 0.24f + 0.012f, 0f))
            lid.tf().setEulerAngles(EulerAngles(0f, 0f, 0f))
            lid.tf().setScaleVector(Vector3(1f, 1f, 1f))
        }
        openedCount = 0
        lastPrizeLabel = ""
        lastPrizeRare = false
        refillAt = -1f
        audio.playPop(0.5f)
        onStateChanged?.invoke()
    }

    // ---------------------------------------------------------------
    // Frame update
    // ---------------------------------------------------------------

    fun tick(dt: Float) {
        clock += dt

        for ((i, b) in boxes.withIndex()) {
            // ---- lid opening animation ----
            if (b.opening) {
                b.openT += dt / 0.68f
                val p = b.openT.coerceIn(0f, 1f)
                val eased = 1f - (1f - p).pow(3f)
                val lid = b.visual.lid
                val baseY = 0.24f + 0.012f
                lid.tf().setPosition(
                    Vector3(
                        0.10f * eased,
                        baseY + 0.46f * eased + 0.05f * sin(p * 3.14f),
                        -0.06f * eased,
                    )
                )
                lid.tf().setEulerAngles(EulerAngles(-58f * eased, 24f * eased, 38f * eased))
                val sc = if (p > 0.72f) {
                    (1f - ((p - 0.72f) / 0.28f)).coerceIn(0.02f, 1f)
                } else 1f
                lid.tf().setScaleVector(Vector3(sc, sc, sc))
                if (p >= 1f) {
                    b.opening = false
                    lid.setEntityEnabled(false)
                }
            } else if (!b.opened) {
                // hover lift indication while dragging up
                if (clock - b.lastDragClock > 0.25f && b.dragAccum > 0f) {
                    b.dragAccum = (b.dragAccum - dt * 0.45f).coerceAtLeast(0f)
                    b.hoverLift = (b.dragAccum / 0.15f).coerceIn(0f, 1f)
                }
                if (b.hoverLift > 0.001f) {
                    b.visual.lid.tf().setPosition(Vector3(0f, 0.252f + 0.06f * b.hoverLift, 0f))
                    b.visual.lid.tf().setEulerAngles(EulerAngles(-14f * b.hoverLift, 0f, 6f * b.hoverLift))
                    b.visual.root.tf().setScaleVector(
                        Vector3(b.spec.scale, b.spec.scale + 0.03f * b.hoverLift, b.spec.scale)
                    )
                } else {
                    b.visual.root.tf().setScaleVector(Vector3(b.spec.scale, b.spec.scale, b.spec.scale))
                }
            }

            // ---- prize animation ----
            val prize = b.prize
            if (prize != null) {
                val top = b.spec.y + 0.24f * b.spec.scale
                val hoverY = top + 0.36f
                if (b.prizeLeaving) {
                    b.prizeLeaveT += dt / 0.75f
                    val p = b.prizeLeaveT.coerceIn(0f, 1f)
                    val cur = prize.tf().position
                    prize.tf().setPosition(Vector3(cur.x, cur.y + dt * 0.55f, cur.z))
                    val sc = (1f - p).coerceAtLeast(0.001f)
                    prize.tf().setScaleVector(Vector3(sc, sc, sc))
                    if (p >= 1f) {
                        prize.destroyEntity(true)
                        b.prize = null
                        b.prizeLeaving = false
                    }
                } else {
                    b.prizeT += dt
                    val t = b.prizeT
                    // pop out and float
                    val popIn = (t / 0.55f).coerceIn(0f, 1f)
                    val eased = 1f - (1f - popIn).pow(3f)
                    val targetScale = if (b.prizeType?.rare == true) 1.18f else 1.0f
                    val bounce = if (t < 0.9f) sin(t * 12f) * 0.045f * (1f - t / 0.9f) else 0f
                    val sc = (0.01f + (targetScale - 0.01f) * eased) * (1f + bounce * 0.6f)
                    prize.tf().setScaleVector(Vector3(sc, sc, sc))
                    val rise = 0.08f + (hoverY - top - 0.08f) * eased
                    val bob = sin(t * 1.8f + i) * 0.018f
                    prize.tf().setPosition(Vector3(b.spec.x, top + rise + bob, b.spec.z))
                    val spinSpeed = if (b.prizeType?.rare == true) 52f else 38f
                    prize.tf().setEulerAngles(EulerAngles(sin(t * 1.1f) * 5f, t * spinSpeed, sin(t * 1.6f) * 3f))
                    // auto collect after 8 seconds
                    if (t > 8.0f) {
                        b.prizeLeaving = true
                        b.prizeLeaveT = 0f
                    }
                }
            }
        }

        // ---- auto refill when everything has been opened ----
        if (refillAt > 0f && clock >= refillAt) {
            refillAt = -1f
            if (allOpened()) resetPile()
        }

        // ---- paper shreds ----
        if (shreds.isNotEmpty()) {
            val it = shreds.iterator()
            while (it.hasNext()) {
                val s = it.next()
                s.age += dt
                s.vy -= 2.9f * dt
                val tf = s.entity.tf()
                val p = tf.position
                tf.setPosition(Vector3(p.x + s.vx * dt, (p.y + s.vy * dt).coerceAtLeast(0.012f), p.z + s.vz * dt))
                tf.setEulerAngles(EulerAngles(s.age * s.spinX, s.age * 120f, s.age * s.spinZ))
                if (s.age > 1.15f || p.y < 0.015f) {
                    val k = ((s.age - 0.85f) / 0.3f).coerceIn(0f, 1f)
                    if (k >= 1f) {
                        s.entity.destroyEntity(true)
                        it.remove()
                    } else {
                        val sc = (1f - k).coerceAtLeast(0.01f)
                        tf.setScaleVector(Vector3(0.055f * sc, 0.012f * sc, 0.035f * sc))
                    }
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
