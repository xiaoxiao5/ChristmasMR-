# ChristmasMR · 圣诞冬日 MR 空间交互应用

## 项目定位
- 包名：`com.example.christmasmr.p14ed8f63`，应用名：`圣诞奇遇 MR`
- PICO Spatial SDK 6.3.4（Android / Kotlin），模板 `stage`，Manifest `pico.spatial.stage.style=1`（Mixed，全空间 passthrough）
- 第一视角 MR 客厅圣诞体验：基于真实客厅平面检测 + 持久化世界锚点摆放 3D 场景与两块悬浮 SpatialUI 面板

## 为什么采用当前结构
- 全空间 MR 需要 `DefaultStage`（Stage 原点在头显正下方地面，单位米，右手系，+Z 朝向用户）；`HomeStage.kt` 通过 `SpatialView` 承载 3D 内容、手势识别与 `AttachmentPanel` 悬浮 2D 控件。
- 不引入外部 3D 模型文件：所有物件由缓存的基础几何体（box/sphere/cylinder/cone/torus）拼装，材质统一缓存，控制面数与 draw call，保证真机性能。
- Entity 的 `name/children/parent/id/setEnabled/destroy` 在 R8 混淆后的 Kotlin 元数据中不可直接作为属性访问，统一通过 `EntityBridge.java` + `SceneKit.kt` 顶层扩展（`setEntityName/entityChildren/entityParent/entityId/destroyEntity` 等）调用；新增代码请继续使用这些包装。

## 关键文件与职责
- `content/HomeStage.kt`：Compose 入口；`SpatialView` 三组独立 `pointerInput`（tap / drag / transform）；`withFrameNanos` 每帧驱动 `ChristmasWorld.tick`；状态面板与装饰工具箱两块 `AttachmentPanel`（全 SpatialUI + `PicoTheme`）。
- `scene/ChristmasWorld.kt`：总协调器；锚点流程（`WorldTrackingManager` 恢复/创建并持久化 UUID）、平面检测（`PlaneTrackingManager` 分类地面/桌面/墙面）、手势路由、手部追踪（靠近树冠挥手摇树、手掌触碰树顶星星触发星光）、氛围灯光、保存/恢复布置、状态文案。
- `scene/TreeController.kt`：成长圣诞树（8 个挂点；3 个漂浮礼物胶囊捏合拖拽挂件；挂满后 2.6s 生长至全尺寸、12 颗灯逐步点亮、飘雪 + 背景音乐；摇树掉迷你礼物；星星爆发粒子）。
- `scene/GiftPileController.kt`：5 个地面礼盒；拖拽上掀/轻点开盒；随机产出姜饼人/圣诞袜/小雪人/松果/糖果，10% 隐藏小精灵；盒盖飞起撕裂动画、包装纸碎片、铃铛音效；全部拆完后自动补充。
- `scene/ToolboxController.kt`：装饰工具箱逻辑（花环/蜡烛/彩灯/圣诞挂饰，最多 6 件循环回收）；拖拽平移、双手缩放/旋转及按钮微调；JSON 序列化到 SharedPreferences；暖光/彩光切换。
- `scene/Models.kt`：枚举与所有程序化低模（挂件、礼盒、奖品、装饰），单件 3~15 个基础几何体。
- `scene/SceneKit.kt`：`Kit` 几何/材质缓存（PBR 带 16% 自发光以适配混合现实光线，Unlit 发光材质）、实体扩展与 `part/group` 构建器。
- `scene/EntityBridge.java`：访问 R8 混淆后的 Entity JVM 方法。
- `scene/AudioManager.kt`：SoundPool 短音效（bell/chime/pop）+ MediaPlayer 循环 BGM（树长成后播放）。
- `res/raw/*.wav`：程序生成音效与轻柔圣诞 BGM（已配置 `noCompress "wav"`，资源以未压缩方式打包）。
- 模板文件：`platform/LaunchActivity.kt`、`platform/SpatialApplication.kt`、`AndroidManifest.xml`、`app/build.gradle.kts`。

## 已使用的 Spatial SDK 能力
- Stage（Mixed）/ `SpatialView` / `SpatialViewContent.addEntity` / `AttachmentPanel` / `SpatialViewAttachments.entity`
- ECS：`Entity`、`ModelEntity`、`TransformComponent`、`ModelComponent`、`CollisionComponent`、`InteractableComponent`、`HoverEffectComponent`、`PointLightComponent`（仅 3 盏动态灯：环境补光、树灯、树顶星灯，≤3 盏）、`ParticleComponent`（雪花，另有 10 片手动雪花兜底）
- 手势：`detectSpatialTapGesture`、`detectSpatialDragGesture`、`detectSpatialTransformGesture`（`TargetEntity.any()`）
- 感知/追踪：`PlaneTrackingManager`（anchorUpdates）、`WorldTrackingManager`（createAnchor / loadAnchor）、`HandTrackingProvider`（掌部关节位置）
- SpatialUI：`Text`、`Button`、`PicoTheme.typography`，全部 2D 界面仅使用 SpatialUI + `PicoTheme`，禁止引入 Material / Material3

## 构建 / 安装 / 运行
环境变量（PowerShell）：
```powershell
$env:PICO_HOME='C:\Users\86134\AppData\Local\PICO\sdk'
$env:JAVA_HOME='C:\Users\86134\.pico\primer-cli\jdk\jdk-21.0.13.1+2'
$env:ANDROID_HOME='C:\Users\86134\AppData\Local\Android\Sdk'
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:Path = "$env:JAVA_HOME\bin;$env:ANDROID_HOME\platform-tools;$env:Path"
```
构建：
```powershell
& "d:\Me\trae知识库\christmas-mr\gradlew.bat" -p "d:\Me\trae知识库\christmas-mr" assembleDebug --console=plain
```
产物：`app/build/outputs/apk/debug/app-debug.apk`
安装/启动（连接 PICO 真机后）：
```powershell
adb install -r "d:\Me\trae知识库\christmas-mr\app\build\outputs\apk\debug\app-debug.apk"
adb shell am start -n com.example.christmasmr.p14ed8f63/.platform.LaunchActivity
```

## 运行说明与已验证范围
- 已验证：Gradle 构建成功、APK 打包完整（4 个 wav 未压缩入库）、Manifest 为 Mixed Stage。
- 未验证（当前无连接设备）：真机上手势命中精度、手部追踪触发阈值、粒子与点光源观感、持久化世界锚点恢复、音频实际播放。首次真机运行建议按此顺序确认：树苗/挂件 → 挂满生长 → 礼盒拆开 → 工具箱拖拽缩放旋转 → 保存与氛围切换。
- 交互降级：若手部追踪或粒子组件初始化失败会静默降级，不影响拖拽/轻点与手动雪花；若世界锚点不可用则退回 Stage 原点案前 1.25m 固定摆放。
- 默认锚点位置：`ChristmasWorld.DEFAULT_ROOT_POS = Vector3(0, 0, -1.25)`；树在锚点原点，礼盒堆在右前方约 (0.6~1.1, 0, 0.1~0.5)，胶囊在左/上方。

## PICO Vibe Lab 提交兼容
- 技术栈选 `Android Spatial`，平台会拉取 GitHub 仓库并云端打包校验，只接受 GitHub 仓库 + 完整 Commit ID。
- 已验证本地 `assembleRelease` 成功，仅产出 `app/build/outputs/apk/release/app-release-unsigned.apk`；未配置 release 签名（由平台统一签名）。
- `gradle/wrapper/gradle-wrapper.properties` 使用官方分发地址 `https://services.gradle.org/distributions/gradle-8.13-bin.zip`，构建脚本 Java/Kotlin 目标为 11（≤ 云端 JDK 17）。
- `local.properties`、`.gradle/`、`.kotlin/`、`build/` 不入库；无 `mavenLocal()`、无签名密钥、无私有依赖。

## 后续自然演进方向
1. 真机调参：按实际手部追踪数据校准摇树/触星阈值与锚点距离，必要时改用 pinch 手势触发胶囊抓取。
2. 墙面/门框吸附：把工具箱装饰默认摆放改为最近垂直平面投影并支持吸附边框。
3. 布局扩展：保存多套布置方案、支持删除单件装饰与撤销。
4. 体验丰富：树长成后的昼夜/降雪强度切换、隐藏小精灵互动彩蛋、BGM 音量控制。
