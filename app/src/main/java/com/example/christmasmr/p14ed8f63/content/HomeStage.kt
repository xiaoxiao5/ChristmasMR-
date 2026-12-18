package com.example.christmasmr.p14ed8f63.content

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.christmasmr.p14ed8f63.scene.ChristmasWorld
import com.example.christmasmr.p14ed8f63.scene.DecorType
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTransformGesture
import kotlinx.coroutines.isActive

private val Cream = Color(0xFFFFF3DC)
private val SoftGreen = Color(0xFFCDE3CF)
private val Gold = Color(0xFFF2C14E)
private val PanelBg = Color(0xE6192B22)
private val PanelBorder = Color(0xFFD9A441)

/**
 * 第一视角 MR 客厅主舞台：
 * - SpatialView 承载真实空间中的 3D 圣诞场景与悬浮面板
 * - 三个独立 pointerInput 分别识别轻点 / 捏合拖拽 / 双手组合变换手势
 * - withFrameNanos 驱动每帧动画与手势状态更新
 */
@Composable
fun HomeStage() {
    val context = LocalContext.current
    val world = remember { ChristmasWorld(context) }
    var uiTick by remember { mutableStateOf(0) }

    DisposableEffect(world) {
        world.onUiChanged = { uiTick += 1 }
        onDispose {
            world.onUiChanged = null
            world.dispose()
        }
    }

    // 每帧驱动：圣诞树生长 / 雪花 / 礼物动画 / 烛光 / 氛围灯 / 手势追踪
    LaunchedEffect(world) {
        var lastNanos = 0L
        while (isActive) {
            withFrameNanos { now ->
                val dt = if (lastNanos == 0L) 0.016f else ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = now
                world.tick(dt)
            }
        }
    }

    val toolboxSize = panelSize(396.dp, Dp.Unspecified)
    val statusSize = panelSize(316.dp, Dp.Unspecified)

    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(context) {
                detectSpatialTapGesture(context, targetedToEntity = TargetEntity.any()) { tap ->
                    world.onTap(tap.targetEntity)
                }
            }
            .pointerInput(context) {
                detectSpatialDragGesture(
                    context,
                    targetedToEntity = TargetEntity.any(),
                    onDragStart = { _, value -> world.onDragStart(value.targetEntity) },
                    onDragEnd = { value -> world.onDragEnd(value.targetEntity) },
                    onDragCancel = { world.onDragCancel() },
                ) { value ->
                    world.onDrag(value.targetEntity, value.dragAmount)
                }
            }
            .pointerInput(context) {
                detectSpatialTransformGesture(context, targetedToEntity = TargetEntity.any()) { value ->
                    world.onTransform(value)
                }
            },
        attachments = {
            AttachmentPanel(
                id = "status-panel",
                size = statusSize,
            ) {
                StatusPanelContent(world, uiTick)
            }
            AttachmentPanel(
                id = "toolbox-panel",
                size = toolboxSize,
            ) {
                ToolboxPanelContent(world, uiTick)
            }
        },
        initial = { content, attachments ->
            world.attach(content, attachments)
        },
    )
}

@Composable
private fun PanelFrame(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PanelBg)
            .border(1.5.dp, PanelBorder, shape)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
        content = content,
    )
}

@Composable
private fun StatusPanelContent(world: ChristmasWorld, uiTick: Int) {
    // 读取 uiTick 以在状态变化时触发重组
    @Suppress("UNUSED_VARIABLE")
    val version = uiTick
    PanelFrame {
        Text("圣诞冬日 · 我的客厅", style = PicoTheme.typography.titleMedium, color = Cream)
        Text(world.treeStatus(), style = PicoTheme.typography.bodyMedium, color = SoftGreen)
        Text(world.giftStatus(), style = PicoTheme.typography.bodyMedium, color = SoftGreen)
        Text("${world.ambienceText()} · ${world.roomStatus()}", style = PicoTheme.typography.bodySmall, color = SoftGreen)
        Text(world.anchorStatus(), style = PicoTheme.typography.bodySmall, color = Color(0xFFB8CBB9))
        if (world.toast.isNotEmpty()) {
            Text(world.toast, style = PicoTheme.typography.bodyMedium, color = Gold)
        }
        Text(
            "手势玩法：捏合礼物胶囊拖到树上挂好；向上拖动礼盒掀开包装；靠近树冠挥手摇落迷你礼物；触碰树顶星星触发星光；装饰品可拖动并双手缩放旋转。",
            style = PicoTheme.typography.bodyTiny,
            color = Color(0xFFAEC4B2),
        )
    }
}

@Composable
private fun ToolboxPanelContent(world: ChristmasWorld, uiTick: Int) {
    @Suppress("UNUSED_VARIABLE")
    val version = uiTick
    PanelFrame {
        Text("圣诞装饰工具箱", style = PicoTheme.typography.titleMedium, color = Cream)
        Text("抓取装饰自由布置墙面、门框与茶几", style = PicoTheme.typography.bodySmall, color = SoftGreen)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DecorButton("花环", Modifier.weight(1f)) { world.spawnDecoration(DecorType.WREATH) }
            DecorButton("蜡烛", Modifier.weight(1f)) { world.spawnDecoration(DecorType.CANDLE) }
            DecorButton("彩灯", Modifier.weight(1f)) { world.spawnDecoration(DecorType.FAIRY_LIGHTS) }
            DecorButton("挂饰", Modifier.weight(1f)) { world.spawnDecoration(DecorType.HANGING_ORNAMENT) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DecorButton("放大", Modifier.weight(1f)) { world.scaleSelected(1.15f) }
            DecorButton("缩小", Modifier.weight(1f)) { world.scaleSelected(0.87f) }
            DecorButton("左转", Modifier.weight(1f)) { world.rotateSelected(-25f) }
            DecorButton("右转", Modifier.weight(1f)) { world.rotateSelected(25f) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            DecorButton("保存布置", Modifier.weight(1.2f)) { world.saveLayout() }
            DecorButton(if (world.ambienceColor) "切到暖光" else "切到彩光", Modifier.weight(1.2f)) { world.toggleAmbience() }
            DecorButton("补充礼物", Modifier.weight(1.1f)) { world.refillGifts() }
        }

        Text(world.decorStatus(), style = PicoTheme.typography.bodySmall, color = Gold)
    }
}

@Composable
private fun DecorButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier) {
        Text(label, style = PicoTheme.typography.bodySmall)
    }
}
