package com.example.christmasmr.p14ed8f63.scene

import com.example.christmasmr.p14ed8f63.scene.Kit.boxMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.coneMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.cylinderMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.glow
import com.example.christmasmr.p14ed8f63.scene.Kit.pbr
import com.example.christmasmr.p14ed8f63.scene.Kit.sphereMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.unlit
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ParticleComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.particle.ParticleColorVaryingProperty
import com.pico.spatial.core.ecs.particle.ParticleEmissionLocation
import com.pico.spatial.core.ecs.particle.ParticleEmitterShape
import com.pico.spatial.core.ecs.particle.ParticleEmitterShapeType
import com.pico.spatial.core.ecs.particle.ParticleFloatVaryingProperty
import com.pico.spatial.core.ecs.particle.ParticleMaterialType
import com.pico.spatial.core.ecs.particle.ParticleVaryingPropertyType
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * 成长互动圣诞树
 * - 初始小树苗，捏合拖动漂浮礼物胶囊获取挂件，拖到树上任意空位即挂上
 * - 8 个挂件挂满后圣诞树逐步长高、彩灯全部点亮、持续飘雪、播放轻柔圣诞音乐
 * - 靠近树冠挥手（或轻触树木）摇晃圣诞树，抖落迷你礼物
 * - 触碰树顶星星触发星光爆发
 */
class TreeController(
    private val root: Entity,
    private val random: Random,
    private val audio: AudioManager,
) {
    companion object {
        const val TOTAL_SLOTS = 8
        const val BASE_SCALE = 0.42f
        const val FULL_SCALE = 1.0f
        private const val GROW_DURATION = 2.6f
        private const val GROW_STEP = 0.03f
    }

    var onStateChanged: (() -> Unit)? = null
    var onGrown: (() -> Unit)? = null

    // ---------- public state ----------
    var hungCount: Int = 0
        private set
    var grown: Boolean = false
        private set
    var growing: Boolean = false
        private set
    var growthProgress: Float = 0f
        private set
    var colorMode: Boolean = false
        private set

    val treeHueMaterials: List<Material> = listOf(
        Kit.glow(0xFFF1B8, brightness = 1f), Kit.glow(0xFF5252, brightness = 1f),
        Kit.glow(0x6BFF9E, brightness = 1f), Kit.glow(0xFFD257, brightness = 1f),
    )
    private val warmMaterials: List<Material> = listOf(
        Kit.glow(0xFFF1B8, brightness = 1f), Kit.glow(0xFFE0A0, brightness = 1f),
        Kit.glow(0xFFD257, brightness = 1f), Kit.glow(0xFFF8DE, brightness = 1f),
    )
    private val dimMaterial: Material = Kit.unlit(0x4F574B)

    // ---------- entities ----------
    private val treeRoot: Entity = group(root, 0f, 0f, 0f, "tree_root")
    private val treeHit: Entity = group(root, 0f, 0.4f, 0f, "tree_hit")
    private val starRoot: Entity
    private val starLightEntity: Entity
    private val starLight: PointLightComponent
    private val bulbs = ArrayList<Pair<Entity, Material>>() // entity, current bright material
    private val bulbLit = BooleanArray(12)
    private val starParts = ArrayList<Entity>()

    // ornament slots in treeRoot local space
    val slotLocal: List<Vector3> = listOf(
        Vector3(0.25f, 0.52f, 0.16f), Vector3(-0.18f, 0.60f, 0.26f),
        Vector3(-0.05f, 0.54f, -0.31f), Vector3(0.20f, 0.88f, 0.14f),
        Vector3(-0.19f, 0.94f, 0.15f), Vector3(0.06f, 0.90f, 0.25f),
        Vector3(0.12f, 1.22f, 0.11f), Vector3(-0.11f, 1.26f, 0.10f),
    )
    private val occupied = BooleanArray(TOTAL_SLOTS)
    private val hungOrnaments = ArrayList<Entity>()

    // pickup capsules
    private class CapsuleSlot(
        val entity: Entity,
        val rest: Vector3,
        val phase: Float,
    ) {
        var type: OrnamentType = OrnamentType.BALL
        var colorHex: Int = 0xE63946
        var active: Boolean = true
        var dragging = false
        var lastDragClock = -10f
        var returning = false
        var respawnAt = -1f
        var popT = 1f
    }

    private val capsuleRests = arrayOf(
        Vector3(-0.62f, 0.76f, 0.18f),
        Vector3(0.64f, 0.48f, 0.24f),
        Vector3(-0.50f, 1.18f, 0.10f),
    )
    private val capsules = ArrayList<CapsuleSlot>()

    // mini gifts shaken from the tree
    private class MiniGift(val entity: Entity, var vx: Float, var vy: Float, var vz: Float, var age: Float = 0f, var spin: Float = 0f)
    private val miniGifts = ArrayList<MiniGift>()

    // star burst sparks
    private class Spark(val entity: Entity, val vx: Float, val vy: Float, val vz: Float, val life: Float, val baseScale: Float)

    private val sparks = ArrayList<Spark>()
    private val sparkMats: List<Material> = listOf(
        Kit.glow(0xFFE08A, additive = true, brightness = 1f),
        Kit.glow(0xFFFFFF, additive = true, brightness = 1f),
        Kit.glow(0xFFD257, additive = true, brightness = 1f),
        Kit.glow(0xFF9FD0, additive = true, brightness = 1f),
    )

    // snowfall
    private val snowEmitterEntity: Entity
    private var snowParticles: ParticleComponent? = null
    private class Flake(val entity: Entity, var x: Float, var y: Float, var z: Float, val speed: Float, val phase: Float)
    private val flakes = ArrayList<Flake>()

    // clock / animation
    private var clock = 0f
    private var currentScale = BASE_SCALE
    private var targetScale = BASE_SCALE
    private var baseScaleForProgress = BASE_SCALE
    private var growT = 0f
    private var growFrom = BASE_SCALE
    private var shakeT = -1f
    private var starFlash = 0f
    private var starBurstCooldown = -10f
    private var lastShakeClock = -10f
    private var ambienceSwapTimer = 0f
    private var bulbCycle = 0
    private var snowActive = false

    init {
        // ----- tree body -----
        part(treeRoot, cylinderMesh, pbr(0x6B4226, roughness = 0.8f), y = 0.19f, sx = 0.11f, sy = 0.38f, sz = 0.11f, name = "trunk")
        part(treeRoot, coneMesh, pbr(0x1B6B3A, roughness = 0.72f), y = 0.62f, sx = 0.90f, sy = 0.68f, sz = 0.90f, name = "tier1")
        part(treeRoot, coneMesh, pbr(0x1F7A42, roughness = 0.7f), y = 1.01f, sx = 0.70f, sy = 0.60f, sz = 0.70f, name = "tier2")
        part(treeRoot, coneMesh, pbr(0x279450, roughness = 0.68f), y = 1.38f, sx = 0.52f, sy = 0.52f, sz = 0.52f, name = "tier3")
        // 树顶小雪帽
        part(treeRoot, coneMesh, pbr(0xF7FAFF, roughness = 0.9f), y = 1.585f, sx = 0.17f, sy = 0.15f, sz = 0.17f)

        // ----- star topper -----
        starRoot = group(treeRoot, 0f, 1.76f, 0f, "star_topper")
        val starMat = Kit.glow(0xFFD257, brightness = 1f)
        starParts.add(part(starRoot, boxMesh, starMat, sx = 0.22f, sy = 0.07f, sz = 0.045f))
        starParts.add(part(starRoot, boxMesh, starMat, sx = 0.07f, sy = 0.22f, sz = 0.045f))
        starParts.add(part(starRoot, boxMesh, starMat, sx = 0.15f, sy = 0.05f, sz = 0.038f, roll = 45f))
        starParts.add(part(starRoot, boxMesh, starMat, sx = 0.15f, sy = 0.05f, sz = 0.038f, roll = -45f))
        part(starRoot, sphereMesh, Kit.glow(0xFFFFFF, brightness = 1f), sx = 0.07f, sy = 0.07f, sz = 0.06f)
        starRoot.makeInteractableSphere(0.22f)

        starLightEntity = group(treeRoot, 0f, 1.78f, 0.06f, "star_light")
        starLight = PointLightComponent(Color4(1f, 0.84f, 0.5f, 1f), 0f, 2.6f)
        starLightEntity.components.set(starLight)

        // ----- light bulbs on the tree -----
        val bulbColors = intArrayOf(0xFFF1B8, 0xFF5252, 0x6BFF9E, 0xFFD257)
        val bulbHeights = floatArrayOf(0.42f, 0.54f, 0.66f, 0.78f, 0.88f, 0.98f, 1.08f, 1.18f, 1.28f, 1.38f, 1.46f, 1.54f)
        for (i in 0 until 12) {
            val y = bulbHeights[i]
            val r = treeRadiusAt(y) + 0.015f
            val a = Math.toRadians((i * 137.5 + 15.0)).toFloat()
            val bx = sin(a) * r
            val bz = cos(a) * r
            val bright = Kit.glow(bulbColors[i % bulbColors.size], brightness = 1f)
            val e = part(treeRoot, sphereMesh, dimMaterial, x = bx, y = y, z = bz, sx = 0.062f, sy = 0.062f, sz = 0.062f, name = "bulb_$i")
            bulbs.add(e to bright)
        }

        // ----- hidden hit box around the whole tree for tap-to-shake -----
        treeHit.makeInteractableBox(Vector3(1f, 1f, 1f))
        applyTreeScale(currentScale)
        treeRoot.tf().setScaleVector(Vector3(currentScale, currentScale, currentScale))

        // ----- pickup capsules -----
        for (i in 0 until capsuleRests.size) {
            val c = Models.buildCapsule(Models.giftBoxColors[i % Models.giftBoxColors.size], Models.ribbonColors[i % Models.ribbonColors.size])
            c.tf().setPosition(capsuleRests[i])
            root.addChild(c)
            val slot = CapsuleSlot(c, capsuleRests[i], i * 2.1f)
            slot.type = OrnamentType.entries[i % OrnamentType.entries.size]
            slot.colorHex = Models.ornamentColors[i % Models.ornamentColors.size]
            capsules.add(slot)
        }

        // ----- snow emitter & manual snowflakes -----
        snowEmitterEntity = Entity()
        snowEmitterEntity.setEntityName("snow_emitter")
        snowEmitterEntity.tf().setPosition(Vector3(0f, 2.65f, 0.15f))
        root.addChild(snowEmitterEntity)
        snowParticles = createSnowParticleComponent()
        snowParticles?.let { snowEmitterEntity.components.set(it) }

        val flakeMat = Kit.glow(0xFFFFFF, alpha = 0.9f, additive = true)
        for (i in 0 until 10) {
            val fx = random.nextFloat() * 2.6f - 1.3f
            val fy = 0.2f + random.nextFloat() * 2.3f
            val fz = random.nextFloat() * 1.8f - 0.8f
            val size = 0.022f + random.nextFloat() * 0.022f
            val e = part(root, sphereMesh, flakeMat, x = fx, y = fy, z = fz, sx = size, sy = size, sz = size, name = "snow_flake_$i")
            e.setEntityEnabled(false)
            flakes.add(Flake(e, fx, fy, fz, 0.16f + random.nextFloat() * 0.22f, random.nextFloat() * 6.28f))
        }
    }

    private fun treeRadiusAt(y: Float): Float {
        var r = 0.05f
        if (y in 0.28f..0.96f) r = max(r, 0.44f * (0.96f - y) / 0.62f + 0.02f)
        if (y in 0.71f..1.31f) r = max(r, 0.34f * (1.31f - y) / 0.58f + 0.02f)
        if (y in 1.12f..1.64f) r = max(r, 0.25f * (1.64f - y) / 0.50f + 0.02f)
        return r
    }

    private fun createSnowParticleComponent(): ParticleComponent? {
        return try {
            ParticleComponent().apply {
                emitterShape = ParticleEmitterShape(
                    ParticleEmitterShapeType.BOX,
                    Vector3(3.0f, 0.2f, 2.6f),
                    ParticleEmissionLocation.VOLUME,
                    0f,
                    0f,
                )
                birthRate = 14f
                lifetime = 7f
                startSize = 0.03f
                startSpeed = 0.18f
                startColor = ParticleColorVaryingProperty(
                    ParticleVaryingPropertyType.CONSTANT,
                    Color4(1f, 1f, 1f, 0.92f),
                    Color4(1f, 1f, 1f, 0.92f),
                )
                maxParticleCount = 120
                isLoop = true
                isEmitting = false
                mainSimulation.apply {
                    isMotionEnabled = true
                    acceleration = Vector3(0.05f, -0.3f, 0f)
                    material.materialType = ParticleMaterialType.DEFAULT_UNLIT
                    material.baseColor = Color4(1f, 1f, 1f, 1f)
                }
            }
        } catch (t: Throwable) {
            null
        }
    }

    // ---------------------------------------------------------------
    // Public queries
    // ---------------------------------------------------------------

    fun crownLocalPos(): Vector3 = Vector3(0f, 0.92f * currentScale, 0.02f)

    fun starLocalPos(): Vector3 = Vector3(0f, 1.76f * currentScale, 0.02f)

    fun currentTreeScale(): Float = currentScale

    fun progressText(): String = when {
        grown -> "圣诞树已盛装点亮"
        growing -> "圣诞树正在长高、灯光亮起…"
        else -> "挂件 $hungCount/$TOTAL_SLOTS · 小树苗成长中"
    }

    fun isTreeEntity(hit: Entity?): Boolean {
        return isDescendant(hit, treeRoot) || isDescendant(hit, treeHit)
    }

    fun capsuleIndexFor(hit: Entity?): Int? {
        if (hit == null) return null
        for ((i, c) in capsules.withIndex()) {
            if (isDescendant(hit, c.entity)) return i
        }
        return null
    }

    fun capsuleLocalPos(index: Int): Vector3? = capsules.getOrNull(index)?.entity?.tf()?.position

    fun endCapsuleDrag(index: Int) {
        val c = capsules.getOrNull(index) ?: return
        if (c.dragging) resolveCapsule(c)
    }

    fun isCapsuleEntity(hit: Entity): Boolean = capsuleIndexFor(hit) != null

    fun setAmbience(color: Boolean) {
        colorMode = color
        if (grown) refreshBulbMaterials(force = true)
    }

    /** Returns true if tap on [hit] was consumed. */
    fun handleTap(hit: Entity): Boolean {
        if (isDescendant(hit, starRoot)) {
            burstStar()
            return true
        }
        val idx = capsuleIndexFor(hit)
        if (idx != null) {
            tapCapsule(idx)
            return true
        }
        if (isDescendant(hit, treeRoot) || isDescendant(hit, treeHit)) {
            shake()
            return true
        }
        for (orn in hungOrnaments) {
            if (isDescendant(hit, orn)) {
                audio.playBell(0.55f)
                return true
            }
        }
        return false
    }

    // ---------------------------------------------------------------
    // Capsule drag & hang logic
    // ---------------------------------------------------------------

    fun beginCapsuleDrag(index: Int, localPos: Vector3) {
        val c = capsules.getOrNull(index) ?: return
        if (grown || hungCount >= TOTAL_SLOTS) return
        if (!c.active) return
        c.dragging = true
        c.returning = false
        c.lastDragClock = clock
        c.entity.tf().setPosition(localPos)
        c.entity.tf().setScaleVector(Vector3(1.18f, 1.18f, 1.18f))
        audio.playPop(0.45f)
    }

    fun dragCapsule(index: Int, deltaLocal: Vector3) {
        val c = capsules.getOrNull(index) ?: return
        if (!c.dragging) return
        val p = c.entity.tf().position
        // Clamp within a comfortable interaction box in front of the user
        val nx = (p.x + deltaLocal.x).coerceIn(-1.25f, 1.25f)
        val ny = (p.y + deltaLocal.y).coerceIn(0.10f, 2.05f)
        val nz = (p.z + deltaLocal.z).coerceIn(-0.75f, 0.85f)
        c.entity.tf().setPosition(Vector3(nx, ny, nz))
        c.lastDragClock = clock
    }

    private fun tapCapsule(index: Int) {
        val c = capsules.getOrNull(index) ?: return
        if (grown || hungCount >= TOTAL_SLOTS || !c.active) return
        val slot = nearestEmptySlot(c.entity.tf().position)
        if (slot < 0) return
        hangOrnament(c, slot)
    }

    private fun resolveCapsule(c: CapsuleSlot) {
        c.dragging = false
        val slot = nearestEmptySlot(c.entity.tf().position)
        if (slot >= 0 && hungCount < TOTAL_SLOTS && !grown) {
            hangOrnament(c, slot)
        } else {
            c.returning = true
        }
    }

    private fun nearestEmptySlot(rootLocalPos: Vector3): Int {
        val s = currentScale.coerceAtLeast(0.01f)
        val inTree = Vector3(rootLocalPos.x / s, rootLocalPos.y / s, rootLocalPos.z / s)
        var best = -1
        var bestD = 0.30f
        for (i in 0 until TOTAL_SLOTS) {
            if (occupied[i]) continue
            val d = Kit.dist(inTree, slotLocal[i])
            if (d < bestD) {
                bestD = d
                best = i
            }
        }
        return best
    }

    private fun hangOrnament(c: CapsuleSlot, slot: Int) {
        if (occupied[slot] || grown) return
        occupied[slot] = true
        hungCount += 1
        // 将胶囊位置平滑归位到挂点（直接生成挂件）
        val ornament = Models.buildOrnament(c.type, c.colorHex)
        ornament.tf().setPosition(slotLocal[slot])
        ornament.tf().setEulerAngles(EulerAngles(0f, random.nextFloat() * 360f, 0f))
        ornament.tf().setScaleVector(Vector3(1f, 1f, 1f))
        treeRoot.addChild(ornament)
        hungOrnaments.add(ornament)

        // 胶囊动画隐藏 + 稍后重生
        c.entity.setEntityEnabled(false)
        c.active = false
        c.dragging = false
        c.returning = false
        c.entity.tf().setScaleVector(Vector3(1f, 1f, 1f))
        audio.playBell(0.85f)

        if (hungCount >= TOTAL_SLOTS) {
            startFullGrowth()
        } else {
            targetScale = BASE_SCALE + GROW_STEP * hungCount
            c.respawnAt = clock + 1.8f
        }
        onStateChanged?.invoke()
    }

    private fun startFullGrowth() {
        if (grown || growing) return
        growing = true
        growT = 0f
        growFrom = currentScale
        baseScaleForProgress = currentScale
        // 隐藏所有胶囊
        for (c in capsules) {
            c.dragging = false
            c.returning = false
            c.respawnAt = -1f
            c.active = false
            c.entity.setEntityEnabled(false)
        }
        audio.playChime(0.75f)
        onStateChanged?.invoke()
    }

    private fun respawnCapsule(c: CapsuleSlot) {
        c.popT = 0f
        c.type = OrnamentType.random(random)
        c.colorHex = Models.ornamentColors[random.nextInt(Models.ornamentColors.size)]
        val mat = c.entity.components[ModelComponent::class.java]
        val k = random.nextInt(Models.giftBoxColors.size)
        c.entity.tf().setPosition(c.rest)
        c.entity.tf().setScaleVector(Vector3(0.01f, 0.01f, 0.01f))
        c.active = true
        c.entity.setEntityEnabled(true)
        // 换一个礼盒颜色：直接替换主体材质
        if (mat != null) {
            mat.materials[0] = Kit.pbr(Models.giftBoxColors[k], roughness = 0.5f)
        }
    }

    // ---------------------------------------------------------------
    // Shake tree & star burst
    // ---------------------------------------------------------------

    fun shake() {
        if (clock - lastShakeClock < 1.05f) return
        lastShakeClock = clock
        shakeT = 0f
        audio.playPop(0.65f)
        audio.playBell(0.3f)
        val s = currentScale
        val count = 4 + random.nextInt(2)
        for (i in 0 until count) {
            val color = Models.giftBoxColors[random.nextInt(Models.giftBoxColors.size)]
            val g = group(root, name = "mini_gift")
            val size = 0.075f + random.nextFloat() * 0.02f
            part(g, boxMesh, Kit.pbr(color, roughness = 0.5f), sx = size, sy = size * 0.82f, sz = size)
            part(g, boxMesh, Kit.pbr(Models.ribbonColors[i % Models.ribbonColors.size], roughness = 0.45f), sx = size * 0.24f, sy = size * 0.84f, sz = size * 1.02f)
            part(g, boxMesh, Kit.pbr(Models.ribbonColors[i % Models.ribbonColors.size], roughness = 0.45f), sx = size * 1.02f, sy = size * 0.84f, sz = size * 0.24f)
            val px = (random.nextFloat() - 0.5f) * 0.55f * s
            val py = (1.05f + random.nextFloat() * 0.55f) * s
            val pz = 0.10f + (random.nextFloat() - 0.5f) * 0.3f * s
            g.tf().setPosition(Vector3(px, py, pz))
            miniGifts.add(
                MiniGift(
                    g,
                    (random.nextFloat() - 0.5f) * 0.55f,
                    0.25f + random.nextFloat() * 0.45f,
                    0.15f + random.nextFloat() * 0.35f,
                    spin = (random.nextFloat() - 0.5f) * 260f,
                )
            )
        }
    }

    fun burstStar() {
        if (clock - starBurstCooldown < 1.3f) return
        starBurstCooldown = clock
        starFlash = 1f
        audio.playChime(0.9f)
        val center = starLocalPos()
        val count = 16
        for (i in 0 until count) {
            val mat = sparkMats[i % sparkMats.size]
            val e = part(root, sphereMesh, mat, sx = 0.01f, sy = 0.01f, sz = 0.01f, name = "spark_$i")
            val theta = random.nextFloat() * 2f * PI.toFloat()
            val phi = random.nextFloat() * PI.toFloat()
            val speed = 0.55f + random.nextFloat() * 0.95f
            val vx = sin(phi) * cos(theta) * speed
            val vy = cos(phi) * speed * 0.9f + 0.18f
            val vz = sin(phi) * sin(theta) * speed
            e.tf().setPosition(center)
            sparks.add(Spark(e, vx, vy, vz, 0.75f + random.nextFloat() * 0.35f, 0.045f + random.nextFloat() * 0.045f))
        }
    }

    // ---------------------------------------------------------------
    // Frame update
    // ---------------------------------------------------------------

    fun tick(dt: Float) {
        clock += dt
        val s: Float

        // ---- tree scale / growth ----
        if (growing) {
            growT += dt / GROW_DURATION
            val p = growT.coerceIn(0f, 1f)
            growthProgress = p
            val eased = 1f - (1f - p).pow(3f)
            currentScale = Kit.lerp(growFrom, FULL_SCALE, eased)
            // lights come alive progressively
            val litCount = (p * bulbs.size / 0.82f).toInt().coerceIn(0, bulbs.size)
            for (i in 0 until bulbs.size) {
                if (i < litCount && !bulbLit[i]) {
                    bulbLit[i] = true
                    bulbs[i].first.replaceMaterial(bulbs[i].second)
                }
            }
            starLight.intensity = eased * 1.25f
            if (p >= 1f) {
                growing = false
                grown = true
                currentScale = FULL_SCALE
                growthProgress = 1f
                starLight.intensity = 1.25f
                startSnow()
                audio.playBell(0.7f)
                audio.startMusic()
                onGrown?.invoke()
                onStateChanged?.invoke()
            }
            applyTreeScale(currentScale)
        } else {
            // gentle scale interpolation for small growth steps
            if (kotlin.math.abs(currentScale - targetScale) > 0.0005f && !grown) {
                currentScale = Kit.lerp(currentScale, targetScale, 1f - exp(-4.5f * dt))
                applyTreeScale(currentScale)
            }
            if (grown) {
                growthProgress = 1f
            }
        }
        s = currentScale

        // ---- tree shake wobble ----
        if (shakeT >= 0f) {
            shakeT += dt
            val t = shakeT / 0.95f
            if (t >= 1f) {
                shakeT = -1f
                treeRoot.tf().setEulerAngles(EulerAngles(0f, 0f, 0f))
            } else {
                val damp = (1f - t)
                val angle = sin(shakeT * 34f) * damp * 4.5f
                treeRoot.tf().setEulerAngles(EulerAngles(sin(shakeT * 27f) * damp * 2.2f, 0f, angle))
            }
        }

        // ---- star idle animation & flash ----
        val starScaleBase = 0.82f + 0.05f * sin(clock * 2.1f) + 0.06f * if (grown) 1f else 0.3f
        val flashBoost = starFlash * 0.55f
        starRoot.tf().setScaleVector(Vector3(starScaleBase + flashBoost, starScaleBase + flashBoost, starScaleBase + flashBoost))
        starRoot.tf().setEulerAngles(EulerAngles(0f, sin(clock * 0.7f) * 12f, sin(clock * 1.3f) * 4f))
        if (starFlash > 0f) {
            starFlash = (starFlash - dt * 1.6f).coerceAtLeast(0f)
            starLight.intensity = (0.9f + starFlash * 2.4f) * if (grown || growing) 1f else 0.15f
        }

        // ---- bulb twinkle ----
        if (grown) {
            ambienceSwapTimer += dt
            for (i in 0 until bulbs.size) {
                val bulbEntity = bulbs[i].first
                val tw = 1f + 0.14f * sin(clock * 2.8f + i * 1.3f)
                bulbEntity.tf().setScaleVector(Vector3(0.062f * tw, 0.062f * tw, 0.062f * tw))
            }
            if (ambienceSwapTimer > 0.42f) {
                ambienceSwapTimer = 0f
                refreshBulbMaterials(force = false)
            }
        }

        // ---- capsules: bob / drag auto-release / return / respawn ----
        for ((i, c) in capsules.withIndex()) {
            if (!c.active) {
                if (c.respawnAt > 0f && clock >= c.respawnAt && !grown && hungCount < TOTAL_SLOTS) {
                    c.respawnAt = -1f
                    respawnCapsule(c)
                }
                continue
            }
            val etf = c.entity.tf()
            if (c.dragging) {
                // slow spin while carried
                val e = etf.eulerAngles
                etf.setEulerAngles(EulerAngles(8f, e.yaw + dt * 90f, sin(clock * 6f) * 6f))
                if (clock - c.lastDragClock > 0.26f) resolveCapsule(c)
            } else if (c.returning) {
                val p = etf.position
                val k = 1f - exp(-9f * dt)
                val np = Vector3(
                    Kit.lerp(p.x, c.rest.x, k),
                    Kit.lerp(p.y, c.rest.y, k),
                    Kit.lerp(p.z, c.rest.z, k),
                )
                etf.setPosition(np)
                etf.setScaleVector(Vector3(1f, 1f, 1f))
                if (Kit.dist(np, c.rest) < 0.012f) {
                    c.returning = false
                    etf.setPosition(c.rest)
                }
            } else {
                // idle bobbing + slow spin
                if (c.popT < 1f) {
                    c.popT = (c.popT + dt / 0.35f).coerceAtMost(1f)
                    val sc = 0.2f + 0.8f * c.popT
                    etf.setScaleVector(Vector3(sc, sc, sc))
                } else {
                    etf.setScaleVector(Vector3(1f, 1f, 1f))
                }
                val bob = sin(clock * 1.5f + c.phase) * 0.028f
                etf.setPosition(Vector3(c.rest.x, c.rest.y + bob, c.rest.z))
                etf.setEulerAngles(EulerAngles(0f, clock * 26f + i * 40f, sin(clock * 1.2f + c.phase) * 5f))
            }
        }

        // ---- mini gifts physics ----
        if (miniGifts.isNotEmpty()) {
            val it = miniGifts.iterator()
            while (it.hasNext()) {
                val g = it.next()
                g.age += dt
                g.vy -= 2.6f * dt
                val tf = g.entity.tf()
                val p = tf.position
                var nx = p.x + g.vx * dt
                var ny = p.y + g.vy * dt
                var nz = p.z + g.vz * dt
                if (ny < 0.045f) {
                    ny = 0.045f
                    if (g.vy < -0.35f) {
                        g.vy = -g.vy * 0.36f
                        g.vx *= 0.6f
                        g.vz *= 0.6f
                    } else {
                        g.vy = 0f
                        g.vx *= 0.2f
                        g.vz *= 0.2f
                    }
                }
                tf.setPosition(Vector3(nx, ny, nz))
                tf.setEulerAngles(EulerAngles(g.age * 120f, g.age * 60f, g.spin * g.age * 0.01f))
                if (g.age > 4.3f) {
                    val k = ((g.age - 4.3f) / 0.5f).coerceIn(0f, 1f)
                    val sc = (1f - k).coerceAtLeast(0.001f)
                    tf.setScaleVector(Vector3(sc, sc, sc))
                    if (k >= 1f) {
                        g.entity.destroyEntity(true)
                        it.remove()
                    }
                }
            }
        }

        // ---- star sparks ----
        if (sparks.isNotEmpty()) {
            val it = sparks.iterator()
            while (it.hasNext()) {
                val sp = it.next()
                // store age via life decreasing; gravity -0.55
                val remaining = sp.life
                val age = (1.15f - remaining) // sparks created with life 0.75..1.1; use separate scaled velocity
                val p = sp.entity.tf().position
                val np = Vector3(p.x + sp.vx * dt, p.y + sp.vy * dt, p.z + sp.vz * dt)
                sp.entity.tf().setPosition(np)
                val sc = sp.baseScale * (remaining / 1.15f).coerceIn(0f, 1f)
                sp.entity.tf().setScaleVector(Vector3(sc, sc, sc))
                val newLife = remaining - dt
                val idx = sparks.indexOf(sp)
                if (newLife <= 0f) {
                    sp.entity.destroyEntity(true)
                    it.remove()
                } else {
                    sparks[idx] = Spark(sp.entity, sp.vx, sp.vy - 0.8f * dt, sp.vz, newLife, sp.baseScale)
                }
            }
        }

        // ---- snowfall ----
        if (snowActive) {
            for (fl in flakes) {
                fl.y -= fl.speed * dt
                fl.x += sin(clock * 0.6f + fl.phase) * 0.06f * dt
                if (fl.y < 0.04f) {
                    fl.y = 2.55f + random.nextFloat() * 0.25f
                    fl.x = random.nextFloat() * 2.6f - 1.3f
                    fl.z = random.nextFloat() * 1.8f - 0.8f
                }
                fl.entity.tf().setPosition(Vector3(fl.x, fl.y, fl.z))
            }
        }
    }

    private fun applyTreeScale(scale: Float) {
        treeRoot.tf().setScaleVector(Vector3(scale, scale, scale))
        // 击中盒贴合树身，但顶部（1.45 以上）留空，避免遮挡树顶星星的点击射线
        treeHit.tf().setScaleVector(Vector3(0.9f * scale, 1.45f * scale, 0.9f * scale))
        treeHit.tf().setPosition(Vector3(0f, 0.725f * scale, 0.02f))
    }

    private fun startSnow() {
        if (snowActive) return
        snowActive = true
        try {
            snowParticles?.isEmitting = true
        } catch (_: Throwable) {
        }
        for (fl in flakes) {
            val size = 0.024f + random.nextFloat() * 0.02f
            fl.entity.tf().setScaleVector(Vector3(size, size, size))
            fl.entity.setEntityEnabled(true)
        }
    }

    private fun refreshBulbMaterials(force: Boolean) {
        if (!grown && !force) return
        bulbCycle = (bulbCycle + 1) % 4
        for (i in 0 until bulbs.size) {
            if (!bulbLit[i]) continue
            val mat: Material = if (colorMode) {
                treeHueMaterials[(i + bulbCycle) % treeHueMaterials.size]
            } else {
                warmMaterials[i % warmMaterials.size]
            }
            bulbs[i].first.replaceMaterial(mat)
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
