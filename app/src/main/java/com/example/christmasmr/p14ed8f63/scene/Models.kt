package com.example.christmasmr.p14ed8f63.scene

import com.example.christmasmr.p14ed8f63.scene.Kit.boxMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.coneMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.cylinderMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.glow
import com.example.christmasmr.p14ed8f63.scene.Kit.pbr
import com.example.christmasmr.p14ed8f63.scene.Kit.sphereMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.torusMesh
import com.example.christmasmr.p14ed8f63.scene.Kit.unlit
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class OrnamentType(val label: String) {
    BALL("彩球"),
    LIGHT_STRIP("灯带"),
    STAR("星星"),
    BELL("铃铛");

    companion object {
        fun random(rnd: kotlin.random.Random): OrnamentType = entries[rnd.nextInt(entries.size)]
    }
}

enum class PrizeType(val label: String, val rare: Boolean = false) {
    GINGERBREAD("姜饼人"),
    STOCKING("圣诞袜"),
    SNOWMAN("小雪人"),
    PINECONE("松果"),
    CANDY("糖果"),
    ELF("隐藏款小精灵", rare = true);

    companion object {
        /** 隐藏款小精灵低概率出现（约 10%）。 */
        fun random(rnd: kotlin.random.Random): PrizeType {
            if (rnd.nextFloat() < 0.10f) return ELF
            val normal = listOf(GINGERBREAD, STOCKING, SNOWMAN, PINECONE, CANDY)
            return normal[rnd.nextInt(normal.size)]
        }
    }
}

enum class DecorType(val label: String) {
    WREATH("花环"),
    CANDLE("蜡烛"),
    FAIRY_LIGHTS("彩灯"),
    HANGING_ORNAMENT("圣诞挂饰"),
}

data class GiftBoxVisual(
    val root: Entity,
    val lid: Entity,
    val body: Entity,
    val boxColor: Int,
)

/** All hand-built stylized models assembled from cached low-poly primitives. */
object Models {

    val ornamentColors = intArrayOf(0xE63946, 0xF4A261, 0x2A9D8F, 0xE9C46A, 0x9B72CF, 0x56B4E9)
    val giftBoxColors = intArrayOf(0xC1272D, 0x1F7A42, 0xD4A017, 0x2B5D8A, 0xB23A48)
    val ribbonColors = intArrayOf(0xFFE8B0, 0xFFFFFF, 0xD4A017, 0xF2C14E, 0xFFF3D6)
    val fairyColors = intArrayOf(0xFFD166, 0xEF476F, 0x06D6A0, 0x56B4E9, 0xFFF3D6)

    private const val GOLD = 0xE9B949
    private const val GOLD_BRIGHT = 0xFFD257
    private const val WOOD_DARK = 0x4A2E1F

    // ---------------------------------------------------------------
    // Pickup ornaments (彩球 / 灯带 / 星星 / 铃铛)
    // ---------------------------------------------------------------

    fun buildOrnament(type: OrnamentType, colorHex: Int): Entity {
        val root = Entity()
        root.setEntityName("ornament_${type.name.lowercase()}")
        when (type) {
            OrnamentType.BALL -> {
                part(root, sphereMesh, pbr(colorHex, roughness = 0.22f, metallic = 0.55f), sx = 0.118f, sy = 0.118f, sz = 0.118f)
                // 金色挂帽
                part(root, cylinderMesh, pbr(GOLD, roughness = 0.3f, metallic = 0.8f), y = 0.068f, sx = 0.034f, sy = 0.022f, sz = 0.034f)
            }
            OrnamentType.LIGHT_STRIP -> {
                // 发光灯带环 + 三颗小灯珠
                part(root, torusMesh, glow(GOLD_BRIGHT, brightness = 1f), sx = 0.145f, sy = 0.145f, sz = 0.07f, pitch = 90f)
                val bulbs = arrayOf(
                    Triple(-0.048f, 0.028f, 0xFFFFD8),
                    Triple(0.0f, -0.056f, 0xFFE08A),
                    Triple(0.048f, 0.028f, 0xFFFFFF),
                )
                for ((x, y, c) in bulbs) {
                    part(root, sphereMesh, glow(c, brightness = 1f), x = x, y = y, z = 0.018f, sx = 0.042f, sy = 0.042f, sz = 0.042f)
                }
            }
            OrnamentType.STAR -> {
                val m = glow(GOLD_BRIGHT, brightness = 1f)
                part(root, boxMesh, m, sx = 0.15f, sy = 0.06f, sz = 0.026f)
                part(root, boxMesh, m, sx = 0.06f, sy = 0.15f, sz = 0.026f)
                part(root, sphereMesh, glow(0xFFFFFF, brightness = 1f), z = 0.014f, sx = 0.038f, sy = 0.038f, sz = 0.024f)
            }
            OrnamentType.BELL -> {
                // 金铃铛
                part(root, coneMesh, pbr(GOLD, roughness = 0.28f, metallic = 0.78f), y = 0.012f, sx = 0.12f, sy = 0.115f, sz = 0.12f)
                part(root, sphereMesh, pbr(0x9A6E16, roughness = 0.4f, metallic = 0.6f), y = -0.05f, sx = 0.036f, sy = 0.036f, sz = 0.036f)
                // 红色蝴蝶结
                part(root, sphereMesh, pbr(0xD7263D, roughness = 0.5f), x = -0.04f, y = 0.074f, z = 0.012f, sx = 0.055f, sy = 0.036f, sz = 0.028f, roll = 25f)
                part(root, sphereMesh, pbr(0xD7263D, roughness = 0.5f), x = 0.04f, y = 0.074f, z = 0.012f, sx = 0.055f, sy = 0.036f, sz = 0.028f, roll = -25f)
                part(root, sphereMesh, pbr(0xF23B4B, roughness = 0.45f), y = 0.074f, z = 0.02f, sx = 0.03f, sy = 0.03f, sz = 0.03f)
            }
        }
        root.makeInteractableSphere(0.1f)
        return root
    }

    // ---------------------------------------------------------------
    // Surprise gift pile boxes
    // ---------------------------------------------------------------

    fun buildGiftBox(boxColor: Int, ribbonColor: Int): GiftBoxVisual {
        val size = 0.30f
        val height = 0.24f
        val root = Entity()
        root.setEntityName("gift_box")
        val body = part(root, boxMesh, pbr(boxColor, roughness = 0.55f), y = height / 2f, sx = size, sy = height, sz = size)
        // 盒身十字缎带
        part(root, boxMesh, pbr(ribbonColor, roughness = 0.4f, metallic = 0.25f), y = height / 2f, sx = 0.062f, sy = height + 0.008f, sz = size + 0.008f)
        part(root, boxMesh, pbr(ribbonColor, roughness = 0.4f, metallic = 0.25f), y = height / 2f, sx = size + 0.008f, sy = height + 0.008f, sz = 0.062f)

        val lid = Entity()
        lid.setEntityName("gift_lid")
        root.addChild(lid)
        lid.tf().setPosition(Vector3(0f, height + 0.012f, 0f))
        part(lid, boxMesh, pbr(boxColor, roughness = 0.5f), sx = size + 0.035f, sy = 0.06f, sz = size + 0.035f)
        // 蝴蝶结
        part(lid, sphereMesh, pbr(ribbonColor, roughness = 0.35f, metallic = 0.35f), x = -0.06f, y = 0.085f, sx = 0.13f, sy = 0.075f, sz = 0.07f, roll = 28f)
        part(lid, sphereMesh, pbr(ribbonColor, roughness = 0.35f, metallic = 0.35f), x = 0.06f, y = 0.085f, sx = 0.13f, sy = 0.075f, sz = 0.07f, roll = -28f)
        part(lid, sphereMesh, pbr(0xFFF1C9, roughness = 0.35f, metallic = 0.4f), y = 0.075f, sx = 0.065f, sy = 0.06f, sz = 0.065f)

        root.components.set(
            com.pico.spatial.core.ecs.CollisionComponent(
                collisionShape = listOf(
                    ShapeResource.createBox(Vector3(0.38f, 0.36f, 0.38f)).offsetByTranslation(Vector3(0f, 0.17f, 0f))
                ),
                physicsMaterial = com.pico.spatial.core.ecs.resource.PhysicsMaterialResource(),
            )
        )
        root.components.set(com.pico.spatial.core.ecs.InteractableComponent())
        root.components.set(com.pico.spatial.core.ecs.HoverEffectComponent())
        return GiftBoxVisual(root, lid, body, boxColor)
    }

    // ---------------------------------------------------------------
    // Prize models popped from the gift pile
    // ---------------------------------------------------------------

    fun buildPrize(type: PrizeType): Entity {
        val root = Entity()
        root.setEntityName("prize_${type.name.lowercase()}")
        when (type) {
            PrizeType.GINGERBREAD -> buildGingerbread(root)
            PrizeType.STOCKING -> buildStocking(root)
            PrizeType.SNOWMAN -> buildSnowman(root)
            PrizeType.PINECONE -> buildPinecone(root)
            PrizeType.CANDY -> buildCandy(root)
            PrizeType.ELF -> buildElf(root)
        }
        return root
    }

    private fun buildGingerbread(root: Entity) {
        val dough = pbr(0xB8743B, roughness = 0.75f)
        val icing = pbr(0xFFF6E8, roughness = 0.6f)
        val red = pbr(0xD7263D, roughness = 0.5f)
        // 身体与头
        part(root, sphereMesh, dough, sy = 0.17f, sx = 0.155f, sz = 0.075f)
        part(root, sphereMesh, dough, y = 0.115f, sx = 0.115f, sy = 0.115f, sz = 0.08f)
        // 手和脚
        part(root, cylinderMesh, dough, x = -0.095f, y = 0.03f, sx = 0.04f, sy = 0.105f, sz = 0.04f, roll = 58f)
        part(root, cylinderMesh, dough, x = 0.095f, y = 0.03f, sx = 0.04f, sy = 0.105f, sz = 0.04f, roll = -58f)
        part(root, cylinderMesh, dough, x = -0.042f, y = -0.105f, sx = 0.042f, sy = 0.11f, sz = 0.042f, roll = 28f)
        part(root, cylinderMesh, dough, x = 0.042f, y = -0.105f, sx = 0.042f, sy = 0.11f, sz = 0.042f, roll = -28f)
        // 糖霜五官与纽扣
        part(root, sphereMesh, unlit(0x3B2416), x = -0.03f, y = 0.135f, z = 0.034f, sx = 0.022f, sy = 0.026f, sz = 0.018f)
        part(root, sphereMesh, unlit(0x3B2416), x = 0.03f, y = 0.135f, z = 0.034f, sx = 0.022f, sy = 0.026f, sz = 0.018f)
        part(root, sphereMesh, icing, x = -0.028f, y = 0.1f, z = 0.036f, sx = 0.035f, sy = 0.035f, sz = 0.02f)
        part(root, sphereMesh, icing, x = 0.028f, y = 0.1f, z = 0.036f, sx = 0.035f, sy = 0.035f, sz = 0.02f)
        part(root, sphereMesh, red, y = 0.035f, z = 0.042f, sx = 0.036f, sy = 0.036f, sz = 0.022f)
        part(root, sphereMesh, red, y = -0.015f, z = 0.044f, sx = 0.036f, sy = 0.036f, sz = 0.022f)
        part(root, sphereMesh, red, y = -0.065f, z = 0.038f, sx = 0.034f, sy = 0.034f, sz = 0.02f)
        // 红绿小蝴蝶结
        part(root, sphereMesh, red, x = -0.026f, y = 0.068f, z = 0.036f, sx = 0.036f, sy = 0.026f, sz = 0.02f, roll = 20f)
        part(root, sphereMesh, red, x = 0.026f, y = 0.068f, z = 0.036f, sx = 0.036f, sy = 0.026f, sz = 0.02f, roll = -20f)
    }

    private fun buildStocking(root: Entity) {
        val red = pbr(0xC1272D, roughness = 0.75f)
        val white = pbr(0xFFF6E8, roughness = 0.85f)
        val green = pbr(0x2E7D4F, roughness = 0.7f)
        // 袜筒
        part(root, cylinderMesh, red, y = 0.02f, sx = 0.135f, sy = 0.19f, sz = 0.10f, roll = -6f)
        // 袜脚
        part(root, sphereMesh, red, x = 0.055f, y = -0.072f, sx = 0.185f, sy = 0.105f, sz = 0.11f)
        part(root, sphereMesh, red, x = -0.04f, y = -0.08f, sx = 0.11f, sy = 0.095f, sz = 0.1f)
        // 白色袜口
        part(root, cylinderMesh, white, y = 0.122f, sx = 0.16f, sy = 0.065f, sz = 0.125f, roll = -6f)
        part(root, torusMesh, white, y = 0.155f, sx = 0.16f, sy = 0.12f, sz = 0.08f)
        // 袜跟与补丁
        part(root, sphereMesh, white, x = -0.05f, y = -0.045f, z = -0.02f, sx = 0.085f, sy = 0.08f, sz = 0.075f)
        part(root, sphereMesh, green, x = 0.03f, y = -0.05f, z = 0.055f, sx = 0.06f, sy = 0.06f, sz = 0.025f)
        // 挂环与冬青
        part(root, torusMesh, pbr(GOLD, roughness = 0.35f, metallic = 0.75f), x = 0.055f, y = 0.185f, sx = 0.055f, sy = 0.055f, sz = 0.03f, pitch = 90f)
        part(root, sphereMesh, pbr(0x2F8F4E, roughness = 0.7f), x = -0.045f, y = 0.155f, z = 0.055f, sx = 0.055f, sy = 0.03f, sz = 0.03f, roll = 30f)
        part(root, sphereMesh, pbr(0xD7263D, roughness = 0.5f), x = -0.024f, y = 0.16f, z = 0.062f, sx = 0.026f)
        part(root, sphereMesh, pbr(0xD7263D, roughness = 0.5f), x = -0.055f, y = 0.148f, z = 0.06f, sx = 0.022f)
    }

    private fun buildSnowman(root: Entity) {
        val snow = pbr(0xF7FAFF, roughness = 0.9f)
        val coal = pbr(0x22252A, roughness = 0.8f)
        val carrot = pbr(0xF28C28, roughness = 0.6f)
        val red = pbr(0xD7263D, roughness = 0.6f)
        val wood = pbr(0x6B4226, roughness = 0.8f)
        part(root, sphereMesh, snow, y = -0.045f, sx = 0.18f, sy = 0.17f, sz = 0.17f)
        part(root, sphereMesh, snow, y = 0.075f, sx = 0.135f, sy = 0.13f, sz = 0.13f)
        part(root, sphereMesh, snow, y = 0.185f, sx = 0.11f, sy = 0.11f, sz = 0.11f)
        // 眼睛、胡萝卜鼻、纽扣
        part(root, sphereMesh, coal, x = -0.03f, y = 0.205f, z = 0.048f, sx = 0.02f, sy = 0.022f, sz = 0.016f)
        part(root, sphereMesh, coal, x = 0.03f, y = 0.205f, z = 0.048f, sx = 0.02f, sy = 0.022f, sz = 0.016f)
        part(root, coneMesh, carrot, y = 0.185f, z = 0.095f, sx = 0.04f, sy = 0.085f, sz = 0.04f, pitch = 90f)
        part(root, sphereMesh, coal, y = 0.095f, z = 0.065f, sx = 0.022f)
        part(root, sphereMesh, coal, y = 0.05f, z = 0.082f, sx = 0.024f)
        part(root, sphereMesh, coal, y = 0.005f, z = 0.09f, sx = 0.026f)
        // 礼帽
        part(root, cylinderMesh, coal, y = 0.275f, sx = 0.145f, sy = 0.022f, sz = 0.145f)
        part(root, cylinderMesh, coal, y = 0.32f, sx = 0.095f, sy = 0.085f, sz = 0.095f)
        part(root, cylinderMesh, red, y = 0.292f, sx = 0.10f, sy = 0.018f, sz = 0.10f)
        // 围巾
        part(root, torusMesh, red, y = 0.128f, sx = 0.15f, sy = 0.145f, sz = 0.07f)
        part(root, boxMesh, red, x = 0.07f, y = 0.08f, z = 0.04f, sx = 0.045f, sy = 0.11f, sz = 0.03f, roll = -14f)
        // 树枝胳膊
        part(root, cylinderMesh, wood, x = -0.115f, y = 0.085f, sx = 0.016f, sy = 0.13f, sz = 0.016f, roll = 62f)
        part(root, cylinderMesh, wood, x = 0.115f, y = 0.085f, sx = 0.016f, sy = 0.13f, sz = 0.016f, roll = -62f)
    }

    private fun buildPinecone(root: Entity) {
        val brown = pbr(0x7A4B2A, roughness = 0.85f)
        val dark = pbr(0x5A341C, roughness = 0.9f)
        val green = pbr(0x2E7D4F, roughness = 0.7f)
        part(root, coneMesh, brown, y = 0.0f, sx = 0.135f, sy = 0.2f, sz = 0.135f)
        part(root, torusMesh, dark, y = -0.03f, sx = 0.135f, sy = 0.135f, sz = 0.045f)
        part(root, torusMesh, dark, y = 0.025f, sx = 0.105f, sy = 0.105f, sz = 0.04f)
        part(root, torusMesh, dark, y = 0.07f, sx = 0.072f, sy = 0.072f, sz = 0.035f)
        part(root, sphereMesh, brown, y = 0.105f, sx = 0.045f, sy = 0.045f, sz = 0.045f)
        // 小松枝
        part(root, cylinderMesh, green, x = 0.045f, y = 0.115f, sx = 0.014f, sy = 0.09f, sz = 0.014f, roll = -50f)
        part(root, sphereMesh, green, x = 0.085f, y = 0.14f, sx = 0.05f, sy = 0.03f, sz = 0.03f, roll = -30f)
    }

    private fun buildCandy(root: Entity) {
        val red = pbr(0xE63946, roughness = 0.35f)
        val white = pbr(0xFFF6E8, roughness = 0.4f)
        val green = pbr(0x2E7D4F, roughness = 0.6f)
        part(root, sphereMesh, red, y = 0.02f, sx = 0.135f, sy = 0.135f, sz = 0.135f)
        // 白色糖纹
        part(root, torusMesh, white, y = 0.02f, sx = 0.14f, sy = 0.14f, sz = 0.05f, pitch = 90f, roll = 18f)
        part(root, torusMesh, white, y = 0.02f, sx = 0.14f, sy = 0.14f, sz = 0.05f, pitch = 90f, roll = -38f)
        // 两端糖纸
        part(root, coneMesh, red, x = -0.105f, y = 0.02f, sx = 0.095f, sy = 0.09f, sz = 0.095f, roll = 90f)
        part(root, coneMesh, white, x = 0.105f, y = 0.02f, sx = 0.095f, sy = 0.09f, sz = 0.095f, roll = -90f)
        part(root, torusMesh, green, x = 0.045f, y = 0.105f, sx = 0.055f, sy = 0.045f, sz = 0.025f)
    }

    private fun buildElf(root: Entity) {
        val green = pbr(0x2E8B57, roughness = 0.65f)
        val red = pbr(0xD7263D, roughness = 0.6f)
        val white = pbr(0xFFF8EC, roughness = 0.85f)
        val skin = pbr(0xF3C9A0, roughness = 0.75f)
        val gold = pbr(GOLD, roughness = 0.3f, metallic = 0.78f)
        val coal = pbr(0x22252A, roughness = 0.8f)
        // 小精灵身体、腰带、领口
        part(root, coneMesh, green, y = -0.01f, sx = 0.19f, sy = 0.19f, sz = 0.17f)
        part(root, torusMesh, gold, y = 0.015f, sx = 0.135f, sy = 0.135f, sz = 0.045f)
        part(root, torusMesh, white, y = 0.075f, sx = 0.12f, sy = 0.12f, sz = 0.05f)
        // 头、胡子、五官
        part(root, sphereMesh, skin, y = 0.13f, sx = 0.115f, sy = 0.11f, sz = 0.11f)
        part(root, sphereMesh, white, y = 0.09f, z = 0.02f, sx = 0.115f, sy = 0.10f, sz = 0.085f)
        part(root, sphereMesh, white, x = -0.1f, y = 0.135f, sx = 0.045f, sy = 0.045f, sz = 0.035f)
        part(root, sphereMesh, white, x = 0.1f, y = 0.135f, sx = 0.045f, sy = 0.045f, sz = 0.035f)
        part(root, sphereMesh, coal, x = -0.028f, y = 0.15f, z = 0.052f, sx = 0.017f, sy = 0.02f, sz = 0.014f)
        part(root, sphereMesh, coal, x = 0.028f, y = 0.15f, z = 0.052f, sx = 0.017f, sy = 0.02f, sz = 0.014f)
        part(root, sphereMesh, red, y = 0.13f, z = 0.062f, sx = 0.03f, sy = 0.028f, sz = 0.026f)
        // 尖顶帽与小铃铛
        part(root, torusMesh, white, y = 0.185f, sx = 0.14f, sy = 0.14f, sz = 0.055f)
        part(root, coneMesh, red, y = 0.235f, sx = 0.14f, sy = 0.16f, sz = 0.14f, roll = 12f)
        part(root, sphereMesh, gold, x = -0.03f, y = 0.305f, sx = 0.036f, sy = 0.036f, sz = 0.036f)
        // 小靴子
        part(root, sphereMesh, red, x = -0.05f, y = -0.085f, z = 0.025f, sx = 0.065f, sy = 0.045f, sz = 0.09f)
        part(root, sphereMesh, red, x = 0.05f, y = -0.085f, z = 0.025f, sx = 0.065f, sy = 0.045f, sz = 0.09f)
        // 神秘星光环绕
        part(root, sphereMesh, glow(0xFFE9A8, alpha = 0.9f), x = 0.11f, y = 0.22f, z = 0.04f, sx = 0.03f, sy = 0.03f, sz = 0.03f)
        part(root, sphereMesh, glow(0xFFE9A8, alpha = 0.9f), x = -0.12f, y = 0.06f, z = 0.05f, sx = 0.024f, sy = 0.024f, sz = 0.024f)
    }

    // ---------------------------------------------------------------
    // Pickup capsules floating near the tree
    // ---------------------------------------------------------------

    fun buildCapsule(colorHex: Int, ribbonHex: Int): Entity {
        val root = Entity()
        root.setEntityName("pickup_capsule")
        part(root, boxMesh, pbr(colorHex, roughness = 0.5f), sy = 0.13f, sx = 0.14f, sz = 0.14f)
        part(root, boxMesh, pbr(ribbonHex, roughness = 0.4f, metallic = 0.3f), sy = 0.134f, sx = 0.03f, sz = 0.146f)
        part(root, boxMesh, pbr(ribbonHex, roughness = 0.4f, metallic = 0.3f), sy = 0.134f, sx = 0.146f, sz = 0.03f)
        part(root, sphereMesh, pbr(ribbonHex, roughness = 0.35f), x = -0.032f, y = 0.082f, sx = 0.06f, sy = 0.038f, sz = 0.04f, roll = 26f)
        part(root, sphereMesh, pbr(ribbonHex, roughness = 0.35f), x = 0.032f, y = 0.082f, sx = 0.06f, sy = 0.038f, sz = 0.04f, roll = -26f)
        root.makeInteractableSphere(0.115f)
        return root
    }

    // ---------------------------------------------------------------
    // Decoration toolbox items (花环 / 蜡烛 / 彩灯 / 圣诞挂饰)
    // ---------------------------------------------------------------

    fun buildDecoration(type: DecorType): Entity {
        val root = Entity()
        root.setEntityName("decor_${type.name.lowercase()}")
        when (type) {
            DecorType.WREATH -> buildWreath(root)
            DecorType.CANDLE -> buildCandle(root)
            DecorType.FAIRY_LIGHTS -> buildFairyLights(root)
            DecorType.HANGING_ORNAMENT -> buildHangingOrnament(root)
        }
        return root
    }

    private fun buildWreath(root: Entity) {
        val green = pbr(0x1F7A42, roughness = 0.72f)
        val greenLight = pbr(0x2F9E58, roughness = 0.7f)
        val red = pbr(0xD7263D, roughness = 0.38f, metallic = 0.2f)
        val gold = pbr(GOLD, roughness = 0.3f, metallic = 0.8f)
        // 花环主体（立起面向用户）
        part(root, torusMesh, green, sx = 0.48f, sy = 0.48f, sz = 0.2f, pitch = 90f)
        // 松枝点缀
        val branchAngles = floatArrayOf(25f, 110f, 200f, 290f)
        for ((i, a) in branchAngles.withIndex()) {
            val rad = Math.toRadians(a.toDouble())
            val x = (cos(rad) * 0.20).toFloat()
            val y = (sin(rad) * 0.20).toFloat()
            part(root, sphereMesh, if (i % 2 == 0) greenLight else green, x = x, y = y, z = 0.06f, sx = 0.09f, sy = 0.045f, sz = 0.04f, roll = a + 35f)
        }
        // 红果与金球
        val berryAngles = floatArrayOf(10f, 82f, 160f, 235f, 305f)
        for ((i, a) in berryAngles.withIndex()) {
            val rad = Math.toRadians(a.toDouble())
            val x = (cos(rad) * 0.21).toFloat()
            val y = (sin(rad) * 0.21).toFloat()
            part(root, sphereMesh, if (i % 2 == 0) gold else red, x = x, y = y, z = 0.065f, sx = 0.052f, sy = 0.052f, sz = 0.052f)
        }
        // 底部红色蝴蝶结
        part(root, boxMesh, red, x = -0.065f, y = -0.23f, z = 0.07f, sx = 0.11f, sy = 0.055f, sz = 0.035f, roll = 28f)
        part(root, boxMesh, red, x = 0.065f, y = -0.23f, z = 0.07f, sx = 0.11f, sy = 0.055f, sz = 0.035f, roll = -28f)
        part(root, sphereMesh, pbr(0xF23B4B, roughness = 0.4f), y = -0.23f, z = 0.085f, sx = 0.055f, sy = 0.055f, sz = 0.05f)
        root.makeInteractableSphere(0.27f)
    }

    private fun buildCandle(root: Entity) {
        val gold = pbr(GOLD, roughness = 0.32f, metallic = 0.75f)
        val cream = pbr(0xFFF4DA, roughness = 0.6f)
        val drip = pbr(0xFFFFFF, roughness = 0.5f)
        val green = pbr(0x2E7D4F, roughness = 0.7f)
        val red = pbr(0xD7263D, roughness = 0.5f)
        // 金色托盘
        part(root, cylinderMesh, gold, y = 0.012f, sx = 0.25f, sy = 0.024f, sz = 0.25f)
        part(root, torusMesh, gold, y = 0.026f, sx = 0.25f, sy = 0.25f, sz = 0.035f)
        // 蜡烛与蜡泪
        part(root, cylinderMesh, cream, y = 0.14f, sx = 0.09f, sy = 0.23f, sz = 0.09f)
        part(root, sphereMesh, drip, x = 0.032f, y = 0.225f, z = 0.03f, sx = 0.036f, sy = 0.08f, sz = 0.03f)
        // 烛芯与火焰
        part(root, cylinderMesh, pbr(0x3A2A1A, roughness = 0.8f), y = 0.262f, sx = 0.012f, sy = 0.03f, sz = 0.012f)
        val flame = part(root, sphereMesh, glow(0xFFB347, brightness = 1f), y = 0.305f, sx = 0.062f, sy = 0.10f, sz = 0.062f)
        part(root, sphereMesh, glow(0xFFF3B0, brightness = 1f), y = 0.292f, sx = 0.032f, sy = 0.05f, sz = 0.032f)
        flame.setEntityName("candle_flame")
        // 冬青叶与红果
        part(root, sphereMesh, green, x = -0.075f, y = 0.035f, z = 0.055f, sx = 0.07f, sy = 0.035f, sz = 0.04f, roll = 30f)
        part(root, sphereMesh, green, x = 0.07f, y = 0.035f, z = 0.05f, sx = 0.065f, sy = 0.032f, sz = 0.04f, roll = -24f)
        part(root, sphereMesh, red, x = -0.01f, y = 0.043f, z = 0.07f, sx = 0.032f)
        root.makeInteractableBox(Vector3(0.3f, 0.38f, 0.3f))
    }

    private fun buildFairyLights(root: Entity) {
        val wire = pbr(0x2B2B2B, roughness = 0.7f)
        val n = 7
        val halfSpan = 0.7f
        val points = ArrayList<Vector3>()
        for (i in 0 until n) {
            val x = -halfSpan + (i.toFloat() / (n - 1)) * halfSpan * 2f
            val sag = -0.11f * cos((x / halfSpan) * (PI / 2f).toFloat())
            points.add(Vector3(x, sag, 0f))
        }
        for (i in 0 until n - 1) {
            val a = points[i]
            val b = points[i + 1]
            val dx = b.x - a.x
            val dy = b.y - a.y
            val len = hypot(dx, dy)
            val angleDeg = Math.toDegrees(atan2(-dx, dy).toDouble()).toFloat()
            part(root, cylinderMesh, wire, x = (a.x + b.x) / 2f, y = (a.y + b.y) / 2f, sx = 0.014f, sy = len, sz = 0.014f, roll = angleDeg)
        }
        for (i in 0 until n) {
            val p = points[i]
            val color = fairyColors[i % fairyColors.size]
            val bulb = part(root, sphereMesh, glow(color, brightness = 1f), x = p.x, y = p.y - 0.025f, z = 0.012f, sx = 0.07f, sy = 0.08f, sz = 0.07f)
            bulb.setEntityName("fairy_bulb_$i")
        }
        // 两端小挂点
        part(root, sphereMesh, pbr(GOLD, roughness = 0.35f, metallic = 0.7f), x = -halfSpan, y = 0.01f, sx = 0.035f)
        part(root, sphereMesh, pbr(GOLD, roughness = 0.35f, metallic = 0.7f), x = halfSpan, y = 0.01f, sx = 0.035f)
        root.makeInteractableBox(Vector3(1.62f, 0.36f, 0.14f))
    }

    private fun buildHangingOrnament(root: Entity) {
        val red = pbr(0xC1272D, roughness = 0.24f, metallic = 0.55f)
        val gold = pbr(GOLD, roughness = 0.28f, metallic = 0.8f)
        part(root, sphereMesh, red, sx = 0.22f, sy = 0.22f, sz = 0.22f)
        part(root, torusMesh, gold, y = 0.0f, sx = 0.225f, sy = 0.225f, sz = 0.065f)
        part(root, cylinderMesh, gold, y = 0.125f, sx = 0.062f, sy = 0.036f, sz = 0.062f)
        part(root, cylinderMesh, gold, y = 0.215f, sx = 0.012f, sy = 0.15f, sz = 0.012f)
        part(root, torusMesh, gold, y = 0.30f, sx = 0.05f, sy = 0.05f, sz = 0.03f, pitch = 90f)
        // 小蝴蝶结
        part(root, sphereMesh, pbr(0xFFF1C9, roughness = 0.4f), x = -0.05f, y = 0.155f, z = 0.04f, sx = 0.075f, sy = 0.046f, sz = 0.035f, roll = 26f)
        part(root, sphereMesh, pbr(0xFFF1C9, roughness = 0.4f), x = 0.05f, y = 0.155f, z = 0.04f, sx = 0.075f, sy = 0.046f, sz = 0.035f, roll = -26f)
        part(root, sphereMesh, glow(0xFFE9A8, alpha = 0.9f), x = 0.06f, y = -0.05f, z = 0.10f, sx = 0.032f)
        root.makeInteractableSphere(0.19f)
    }
}
