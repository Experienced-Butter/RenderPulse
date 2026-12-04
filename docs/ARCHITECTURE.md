# RenderPulse v3.0.0 — Technical Architecture & Implementation

>本文面向开发者与贡献者，说明 **RenderPulse** 的多版本/多加载器源码架构、单帧渲染管线调度顺序，以及 8 条核心 GPU 优化子系统的具体实现原理。  
>This document describes RenderPulse's multi-loader repository layout, per-frame execution order, and the OpenGL/Mixin implementation behind its client-side rendering pipelines.

---

## 1. 设计目标与零副作用原则 / Design Principles

- **100% 纯客户端视觉管线优化**：所有模块仅运行于客户端渲染线程，不修改任何服务端逻辑、实体 AI、机器 Tick、流体/管道传输速率或掉落物拾取判定。
- **零硬依赖兼容（Zero Hard Dependencies）**：通过 [RenderPulseMixinPlugin](../shared/mc1201/src/main/java/com/renderpulse/mixin/RenderPulseMixinPlugin.java) 在 Mixin 加载期以 `ClassLoader.getResource(...)` 探测目标类是否存在，按需启用或跳过第三方模组适配 Mixin（Embeddium/Sodium、Iris/Oculus、Xaero's Minimap）。
- **驱动级自动熔断回退（Graceful Fallback）**：所有 OpenGL 4.3+ Compute / OpenGL 4.4 Persistent Mapping / FBO 管线在初始化或运行期一旦检测到硬件不支持或 GL 异常，立即置位错误标志（如 `initFailed`、`unsupportedOrFailed`、`ShadowBerCacheBridge` error guard）并安全回退至 `GL_STREAM_DRAW` 或原版直通渲染。

---

## 2. 多版本多加载器源码架构 / Multi-Loader Architecture

仓库采用 **三层共享源码 + 七端轻量桥接** 结构，避免重复维护渲染核心代码：

| 目录层级 | 职责说明 |
| :--- | :--- |
| `shared/common/` | 加载器无关与版本无关的基础设施：配置模型、JSON 持久化、GLSL 着色器资源、Profiler 采样器、[PersistentRingBuffer](../shared/common/src/main/java/com/renderpulse/client/gl/PersistentRingBuffer.java) 等 |
| `shared/mc1192/` | MC `1.19.2` 专属客户端管线与 Mixin（适配 `com.mojang.math.Matrix4f`、`PoseStack`、`GuiComponent`、`Registry`、私有 `Minecraft.fps` 访问器，以及 `LevelRenderer.renderLevel` `popPush("destroyProgress")` 阶段钩子） |
| `shared/mc1201/` | MC `1.20.1` 专属客户端管线与 Mixin（`org.joml.Matrix4f`、`GuiGraphics`、`BuiltInRegistries`） |
| `shared/mc1211/` | MC `1.21.1` 专属客户端管线与 Mixin（适配 `1.21.1` 事件/渲染签名及无 `refmap` 的 NeoForge/Forge 链） |
| `targets/<ver>-<loader>/` | 7 个独立构建工程（`1.19.2-forge`、`1.20.1-forge`、`1.20.1-neoforge`、`1.20.1-fabric`、`1.21.1-neoforge`、`1.21.1-fabric`、`1.21.1-forge`），仅负责生命周期事件、配置桥接与命令注册 |

### 条件 Mixin 加载（`RenderPulseMixinPlugin`）

`RenderPulseMixinPlugin` 实现了 `IMixinConfigPlugin`，在 `onLoad` 阶段探测字节码资源是否存于运行期类路径：

- `me/.../RenderSectionManager.class` → 启用 `EmbeddiumChunkMixin`
- `me/.../DefaultChunkRenderer.class`（1.19.2 下为 `RegionChunkRenderer.class`）→ 启用 `EmbeddiumHiZMixin`
- `net/irisshaders/iris/shadows/ShadowRenderer.class`（1.19.2 Oculus 为 `net/coderbot/iris/pipeline/ShadowRenderer.class`）→ 启用 `OculusShadowRendererMixin`
- `xaero/common/events/ClientEvents.class` → 启用 `XaeroWaypointsPassthroughMixin`

---

## 3. 单帧渲染调度时序 / Per-Frame Pipeline Order

```mermaid
flowchart LR
    A["WorldUpscaler.beginWorldPass<br/>(Redirect Main Target -> worldTarget)"] --> B["Terrain Chunks<br/>EmbeddiumHiZMixin + EmbeddiumChunkMixin"]
    B --> C["Entities & BlockEntities<br/>DenseEntityOptimizer / BerMeshCacheManager"]
    C --> D["Post-BlockEntities Stage<br/>(Forge Stage or popPush destroyProgress)"]
    D --> D1["1. Opaque BER VBOs"]
    D1 --> D2["2. InstancedBerRenderer"]
    D2 --> D3["3. Hi-Z 2.0 Compute Pyramid"]
    D3 --> D4["4. Translucent BER VBOs"]
    D4 --> E["GpuParticleRenderer<br/>(PersistentRingBuffer + Instanced Quads)"]
    E --> F["WorldUpscaler.endWorldPass<br/>(FSR 1.0 EASU + RCAS -> Main Target)"]
    F --> G["GpuHudCache<br/>(Offscreen HUD FBO + Xaero/YSM Passthrough)"]
```

> 在 Iris / Oculus 光影开启期间，**Shadow Pass** 由 `OculusShadowRendererMixin` 接入：先通过 `ShadowBerCacheBridge` 复用主通道已编译的静态 BER VBO，同时在 `EmbeddiumChunkMixin` 中跳过阴影通道重复的 `uploadChunks()` 突发上传。

---

## 4. 核心子系统实现细节 / Core Subsystem Internals

### 4.1 零距离按区块合并 BER GPU VBO 缓存（`BerMeshCacheManager` & `ShadowBerCacheBridge`）

在重度后期科技整合包中，大量机器、管道、线缆的 `BlockEntityRenderer`（BER）每帧仅在 CPU 端重放几乎静态的几何顶点，成为主要 Java 耗时来源。

1. **两帧顶点哈希自动分类（2-Frame Vertex Hashing）**：
   - 每个被捕获的 `BlockEntity` 首先进入 `PROBE_1` 状态，记录第 1 帧渲染出的顶点哈希、当时 `BlockState`、光照值与所属 `16×16×16` 区块段键（`SectionPos`）；第 2 帧再次采样比对。
   - 若连续两帧顶点与状态完全一致，则归入 `STATIC_CACHED`；若顶点发生位移/UV 变动或命中动态方块白名单/特殊渲染特征（如正在开合的箱子、信标光束、末地传送门等），则标为 `ANIMATED`、`BYPASS_UNSUPPORTED` 或 `BYPASS_EMPTY` 并永久或定时绕过。
2. **按 `Section × RenderType` 合批建 VBO**：
   - 同一 `16×16×16` 区块段内的静态 BER 按 `RenderType` 合并构建为常驻 GPU `VertexBuffer`（`CachedBerSection`），不透明 Pass 在实体前/块实体阶段先绘，为紧随其后的 Hi-Z 写入遮挡深度；半透明 Pass 在 Hi-Z 之后绘制。
3. **帧预算与即时失效**：
   - 通过 `MAX_CAPTURES_PER_FRAME = 8`、`MAX_CAPTURES_HEAVY_FRAME = 4`、`MAX_CAPTURE_BUDGET_NS = 1.5 ms` 与 `MAX_REBUILDS_PER_FRAME = 6` 控制单帧冷启动毛刺；方括号状态变化、光照更新或网络包更新触发对应 Section 即时失效重建。
4. **Shadow Pass 直接复用（`ShadowBerCacheBridge`）**：
   - 在 Iris/Oculus 阴影通道渲染 `BlockEntity` 时，若目标属于主通道已缓存静态 Section，直接标记命中并在阴影投影矩阵下重放同一 GPU VBO，消除阴影通道重复 Java BER 开销。

### 4.2 OpenGL 4.3+ Compute Shader Hi-Z 2.0 遮挡剔除（`HiZOcclusionCuller`）

1. **512×512 十级保守最大深度金字塔（Mip 0..9）**：
   - 在不透明地形与静态 BER VBO 绘制完成后，通过 3 个 Compute Shader 完成深度降采样与包围盒测试：
     - `mip0Prog`：从当前激活深度缓冲采样并构建 `512×512` 初始层级；
     - `downsampleProg`：逐级以 4 像素 `max` 操作生成保守最远深度金字塔（共 `HIZ_MIPS = 10` 级）；
     - `occProg`：读取世界空间 AABB，经当前帧 `ViewProjection` 变换到 NDC，根据屏幕投影尺寸选择合适 Mip 级别比较最小深度，输出可见性结果。
2. **零 CPU 停顿三缓冲 Coherent SSBO**：
   - 维护 `SLOTS = 3` 套环形槽位（单槽位上限 `MAX_OBJECTS = 12288`，地形区块提交上限 `MAX_CHUNK_SUBMISSIONS = 8192`），通过永久一致性映射 SSBO + `GLsync` 栅栏在 **下一帧** 无阻塞读取上一帧 GPU 测试结果（0 ns CPU Stall）。
3. **精细防闪烁与地形区块段裁剪**：
   - 机器/实体测试框施加 `AABB_INFLATE = 0.06f`（6 cm）保守膨胀；
   - `EmbeddiumHiZMixin` 对 Embeddium/Sodium `DefaultChunkRenderer.getVisibleFaces`（1.19.2 为 `RegionChunkRenderer`）中的 `16×16×16` 地形段施加 `CHUNK_AABB_INFLATE = 0.5f` 与 `chunkStreakFront/Back` 连续遮挡帧确认，仅在主通道启用，绝不误伤阴影通道。

### 4.3 仅限 3D 世界的离屏 AMD FSR 1.0 超分（`WorldUpscaler`）

与传统缩放整个游戏窗口分辨率的方案不同，RenderPulse 严格把低分辨率渲染隔离在 `GameRenderer.renderLevel()` 内部：

1. **无感目标重定向**：
   - `WorldUpscaler.beginWorldPass()` 创建缩放到 `85% / 75% / 67%`（偶数对齐，最小 `320×200`）的 `TextureTarget`（`worldTarget`），`MinecraftGetTargetMixin` 拦截 `Minecraft.getMainRenderTarget()` 使其返回 `worldTarget`；
   - **绝不修改** `Window` 的 `framebufferWidth/Height` 与 `guiScaledWidth/Height`，确保主菜单、字体、JEI、Xaero 小地图始终 100% 原生锐利渲染。
2. **光影与 Stencil 兼容关键修补**：
   - `RenderTargetViewportMixin` 在 `RenderTarget._bindWrite(false)` 后强制同步 `glViewport(0, 0, viewWidth, viewHeight)`，修复部分后处理/实体轮廓切回 Target 时视口错位问题；
   - 同步主目标的 Stencil 状态，并追踪 Iris 深度缓冲版本号（`getIrisDepthVersion`），避免 Iris 深度纹理复用到错误尺寸目标；
   - 当未开启光影且画面品质设为原生 `FABULOUS` 多目标透明链时主动旁路，避免与原生合成链冲突。
3. **两遍 FSR 1.0 着色器管线**：
   - Pass 1（`EASU`）：边缘自适应空间上采样（`worldTarget` → `easuTarget`）；
   - Pass 2（`RCAS`）：鲁棒对比度自适应锐化（`easuTarget` → 原生 `mainTarget`，支持 `upscaleSharpness` 动态开关）。

### 4.4 GPU 离屏 HUD 合成器（`GpuHudCache`）

- 将 2D HUD（原版血条/物品栏 + 各类模组 HUD）渲染到一张独立的透明 RGBA `TextureTarget`，在缓存有效帧跳过绝大部分 Java 端 GUI 重绘，仅通过单次全屏三角形着色器将其合成回主缓冲。
- **状态指纹即时刷新**：一旦玩家快捷栏槽位、准星指向方块/实体、状态数值或 Profiler 文本发生变化，立刻在下帧触发 HUD FBO 重捕；当 HUD 本身单帧捕捉耗时极低时，自动切入 `lightweightPassthrough` 避免无效切换开销。
- **动态层原生帧率透传**：通过 `YsmLiveHook` 与 `XaeroWaypointsPassthroughMixin` 将 YSM 纸娃娃和 Xaero 世界路径点剥离出静态 HUD 缓存，保持原生帧率实时绘制。

### 4.5 零停顿环形显存与 GPU 实例化（`PersistentRingBuffer`、`GpuParticleRenderer`、`InstancedBerRenderer`）

- **[PersistentRingBuffer](../shared/common/src/main/java/com/renderpulse/client/gl/PersistentRingBuffer.java)**：
  - 基于 OpenGL 4.4 `glBufferStorage`（或 `ARB_buffer_storage`）申请 `SLOTS = 3` 倍大小的 `GL_MAP_WRITE_BIT | GL_MAP_PERSISTENT_BIT | GL_MAP_COHERENT_BIT` 永久映射缓冲区；
  - 每帧切换槽位时通过 `GL32.glClientWaitSync` 等待 GPU 栅栏完成，消除每帧 `glBufferData` 引起的驱动管线阻塞；老旧驱动自动退化为 `GL_STREAM_DRAW`。
- **[GpuParticleRenderer](../shared/mc1201/src/main/java/com/renderpulse/client/particle/GpuParticleRenderer.java)**：
  - 拦截 `SingleQuadParticle` 的顶点数组装过程，每个粒子仅向环形缓冲写入 `16` 个 `float`（位置+尺寸、UV 矩形、颜色、旋转角+光照 UV）；
  - 顶点着色器内使用 `gl_VertexID` 与内置 `CORNERS[6]` 数组配合 `glDrawArraysInstanced` 在 GPU 直接展开 6 顶点公告板四边形，并接入空间网格粒子限流。
- **`InstancedBerRenderer`**：
  - 对符合白名单（如箱子、末影箱、床、潜影盒、钟、头颅等未处于动画态）的重复简单 `BlockEntity` 捕获单份网格 VBO，并通过实例缓冲区批量 `glDrawArraysInstanced` 绘制。

### 4.6 区块重建防抖合并与字节预算上传平滑（`EmbeddiumChunkMixin` & `LevelRendererChunkMixin`）

- **时间窗去重合并**：频繁变动红石/管道/机器更新导致的非紧急（`important == false`）`scheduleRebuild` / `setSectionDirty` 在配置时间窗口内折叠延迟，在重帧感知下分批平摊刷出（如原生路径每帧最多刷新 4 个延迟区块）。
- **双层字节预算上传（Chunk Upload Pacer）**：拦截 Embeddium `RenderSectionManager` 的网格上传队列，统计每个构建结果的顶点与索引缓冲字节数，限制单帧上传数量与千字节上限，防止工业区大规模状态变更瞬间拉爆 `1% Low FPS`。

### 4.7 稠密实体空间网格视觉去重（[DenseEntityOptimizer](../shared/mc1201/src/main/java/com/renderpulse/client/DenseEntityOptimizer.java)）

- 在客户端每帧清空 `Long2IntOpenHashMap`，对同一 `0.75m³` 单元格内的同类掉落物（`ItemEntity` 按格点坐标 + `Item` 引用哈希键）、同格经验球（`ExperienceOrb`）及超密普通生物农场执行**纯客户端渲染上限控制**。
- 严格保护核心游戏信息：**玩家、距玩家 `≤ 3m`（`distSq <= 9.0`）的生物、Boss（`maxHealth >= 100`）、自定义命名、发光、乘骑/被乘骑、受伤闪烁、拴绳、幼年体及已驯服生物**永不跳过渲染。

---

## 5. 内置遥测与自检工具 / Telemetry & Verification

模组内置无需外部 Profiler 即可定位渲染瓶颈的自检命令：

- `/renderpulse diag`（`RenderPulseDiagnostics`）：一次性输出 BER 静态/动画/跳过分类明细、Hi-Z 物体与地形剔除率、HUD 跳过率、粒子/区块平滑统计，自动生成瓶颈诊断结论并保存 JSON 至 `renderpulse-benchmarks/`。
- `/renderpulse bench [seconds]`（`RenderPulseBenchmark`）：原地自动执行 `OFF → BALANCED → ULTRA` 三阶段对照测试，记录 Avg FPS、`1% Low FPS`、`P99 Frametime` 与各子系统耗时用于客观 A/B 验收。
