package com.example.christmasmr.p14ed8f63.scene

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Shared low-poly mesh / material registry.
 *
 * Every visual in the experience is assembled from a handful of cached unit primitives
 * (box / sphere / cylinder / cone / torus), keeping the whole scene lightweight and
 * sharing materials so draw calls stay low on a standalone PICO headset.
 */
object Kit {

    // ---------- math helpers ----------

    fun v(x: Float = 0f, y: Float = 0f, z: Float = 0f) = Vector3(x, y, z)

    fun col(hex: Int, alpha: Float = 1f): Color4 {
        val r = ((hex shr 16) and 0xFF) / 255f
        val g = ((hex shr 8) and 0xFF) / 255f
        val b = (hex and 0xFF) / 255f
        return Color4(r, g, b, alpha)
    }

    fun dist(a: Vector3, b: Vector3): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun distXZ(a: Vector3, b: Vector3): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return sqrt(dx * dx + dz * dz)
    }

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

    fun lerpColor(a: Color4, b: Color4, t: Float): Color4 {
        val k = t.coerceIn(0f, 1f)
        return Color4(
            a.red + (b.red - a.red) * k,
            a.green + (b.green - a.green) * k,
            a.blue + (b.blue - a.blue) * k,
            a.alpha + (b.alpha - a.alpha) * k,
        )
    }

    fun hsv(h: Float, s: Float, v: Float, alpha: Float = 1f): Color4 {
        val hh = ((h % 1f) + 1f) % 1f * 6f
        val c = v * s
        val x = c * (1f - abs(hh % 2f - 1f))
        val m = v - c
        val (r, g, b) = when (hh.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        return Color4(r + m, g + m, b + m, alpha)
    }

    fun withAlpha(c: Color4, alpha: Float) = Color4(c.red, c.green, c.blue, alpha.coerceIn(0f, 1f))

    // ---------- unit meshes (all cached once) ----------

    val boxMesh: MeshResource by lazy { MeshResource.createBox(Vector3(1f, 1f, 1f), cornerRadius = 0.04f) }
    val sphereMesh: MeshResource by lazy { MeshResource.createSphere(radius = 0.5f) }
    val cylinderMesh: MeshResource by lazy { MeshResource.createCylinder(height = 1f, radius = 0.5f) }
    val coneMesh: MeshResource by lazy { MeshResource.createCone(height = 1f, radius = 0.5f) }
    val torusMesh: MeshResource by lazy { MeshResource.createTorus(outerRingRadius = 0.5f, innerRingRadius = 0.34f) }

    // ---------- material caches ----------

    private val pbrCache = HashMap<String, PhysicallyBasedMaterial>()
    private val unlitCache = HashMap<String, UnlitMaterial>()

    fun pbr(hex: Int, roughness: Float = 0.62f, metallic: Float = 0f, alpha: Float = 1f): PhysicallyBasedMaterial {
        val key = "$hex-$roughness-$metallic-$alpha"
        return pbrCache.getOrPut(key) {
            val blend = if (alpha < 1f) BlendingMode.TRANSPARENT else BlendingMode.OPAQUE
            PhysicallyBasedMaterial.create(blend).apply {
                val base = col(hex, alpha)
                setBaseColor(base)
                setRoughness(roughness)
                setMetallic(metallic)
                setOpacity(alpha)
                // 轻微自发光让材质在真实客厅混合光线下依然柔和可见
                setEmissiveColor(Color4(base.red * 0.16f, base.green * 0.16f, base.blue * 0.16f, 1f))
            }
        }
    }

    fun unlit(hex: Int, alpha: Float = 1f, additive: Boolean = false, brightness: Float = 1f): UnlitMaterial {
        val key = "$hex-$alpha-$additive-$brightness"
        return unlitCache.getOrPut(key) {
            val blend = when {
                additive -> BlendingMode.ADD
                alpha < 1f -> BlendingMode.TRANSPARENT
                else -> BlendingMode.OPAQUE
            }
            val base = col(hex, alpha)
            UnlitMaterial.create(blend).apply {
                setBaseColor(Color4(
                    (base.red * brightness).coerceAtMost(1f),
                    (base.green * brightness).coerceAtMost(1f),
                    (base.blue * brightness).coerceAtMost(1f),
                    alpha,
                ))
                setOpacity(alpha)
                setBlendingMode(blend)
            }
        }
    }

    /** Bright glowing lights for bulbs / star / flame. */
    fun glow(hex: Int, alpha: Float = 1f, additive: Boolean = false, brightness: Float = 1f): UnlitMaterial {
        return unlit(hex, alpha, additive, brightness)
    }

    /** Blinking pulse helper used for bulbs, star, snow sparkle. */
    fun pulse(time: Float, speed: Float, phase: Float = 0f): Float {
        return 0.5f + 0.5f * sin(time * speed + phase)
    }
}

// =====================================================================
// Entity helpers (top-level extensions in the scene package)
// =====================================================================

fun Entity.setEntityName(n: String) = apply { EntityBridge.setName(this, n) }
fun Entity.entityName(): String = EntityBridge.getName(this)
fun Entity.setEntityEnabled(b: Boolean) = apply { EntityBridge.setEnabled(this, b) }
fun Entity.entityEnabled(): Boolean = EntityBridge.isEnabled(this)
fun Entity.entityChildren(): Array<Entity> = EntityBridge.getChildren(this)
fun Entity.entityParent(): Entity? = EntityBridge.getParent(this)
fun Entity.entityId(): Long = EntityBridge.getId(this)
fun Entity.destroyEntity(recursive: Boolean = true) {
    EntityBridge.destroy(this, recursive)
}

fun Entity.tf(): TransformComponent =
    components[TransformComponent::class.java] ?: TransformComponent().also { components.set(it) }

fun Entity.setPos(x: Float, y: Float, z: Float) = apply { tf().setPosition(Vector3(x, y, z)) }

fun Entity.setPos(p: Vector3) = apply { tf().setPosition(p) }

fun Entity.setScale(x: Float, y: Float = x, z: Float = x) = apply { tf().setScaleVector(Vector3(x, y, z)) }

fun Entity.setEuler(pitch: Float = 0f, yaw: Float = 0f, roll: Float = 0f) =
    apply { tf().setEulerAngles(EulerAngles(pitch, yaw, roll)) }

fun Entity.pos(): Vector3 = tf().position

fun Entity.makeInteractableSphere(radius: Float, hover: Boolean = true) {
    components.set(
        CollisionComponent(
            collisionShape = listOf(ShapeResource.createSphere(radius = radius)),
            physicsMaterial = PhysicsMaterialResource(),
        )
    )
    components.set(InteractableComponent())
    if (hover) components.set(HoverEffectComponent())
}

fun Entity.makeInteractableBox(size: Vector3, hover: Boolean = true) {
    components.set(
        CollisionComponent(
            collisionShape = listOf(ShapeResource.createBox(size)),
            physicsMaterial = PhysicsMaterialResource(),
        )
    )
    components.set(InteractableComponent())
    if (hover) components.set(HoverEffectComponent())
}

fun Entity.removeInteractable() {
    components.remove(HoverEffectComponent::class.java)
    components.remove(InteractableComponent::class.java)
}

fun Entity.replaceMaterial(material: Material) {
    components[ModelComponent::class.java]?.materials?.let { mats ->
        if (mats.size > 0) mats[0] = material
    }
}

/** Creates a model entity, attaches it under [parent] (if any) and applies local transform. */
fun part(
    parent: Entity?,
    mesh: MeshResource,
    material: Material,
    x: Float = 0f,
    y: Float = 0f,
    z: Float = 0f,
    sx: Float = 1f,
    sy: Float = 1f,
    sz: Float = 1f,
    pitch: Float = 0f,
    yaw: Float = 0f,
    roll: Float = 0f,
    name: String? = null,
): ModelEntity {
    val e = ModelEntity(mesh, material)
    e.tf().apply {
        setPosition(Vector3(x, y, z))
        setScaleVector(Vector3(sx, sy, sz))
        setEulerAngles(EulerAngles(pitch, yaw, roll))
    }
    if (name != null) e.setEntityName(name)
    parent?.addChild(e)
    return e
}

fun group(parent: Entity?, x: Float = 0f, y: Float = 0f, z: Float = 0f, name: String? = null): Entity {
    val e = Entity()
    e.tf().setPosition(Vector3(x, y, z))
    if (name != null) e.setEntityName(name)
    parent?.addChild(e)
    return e
}
