# Changelog

## [3.0.2] - 2026-12-05

### Create, Aeronautics & Physics Subworld Compatibility (All 7 Targets)
- **Fixed Create Mechanical Belt Items Disappearing (`create:belt`)**:
  - Excluded Create, Create addons (automatic `SafeBlockEntityRenderer` / `SmartBlockEntityRenderer` class-hierarchy detection), Create: Aeronautics (`aeronautics` / `simulated`), and Valkyrien Skies 2 (`valkyrienskies` / `clockwork` / `eureka`) dynamic BlockEntityRenderers from static 2-frame GPU VBO caching in `BerMeshCacheManager`, preventing idle/empty belts and dynamic machines from freezing stale geometry.
  - Added built-in `NEVER_CULL` protection for `create:belt`, `create:contraption`, and physics-vehicle namespaces in `BerCullingHelper` (overriding legacy 3.0.0/3.0.1 `detailBerPrefixes` configs too) so 20-block belts are never culled by controller distance or single-point Hi-Z occlusion.
- **Fixed Create: Aeronautics / VS2 / Contraption Subworld Rendering Corruption (e.g. Docking Connector Glitches)**:
  - Added fast main-world & Shipyard guards (`blockEntity.getLevel() != mc.level`, `|x/z| >= 10_000_000`, and live world-entity verification before VBO capture) at the top of `BlockEntityRenderDispatcherMixin`, `BerCullingHelper`, and `BerMeshCacheManager` so airships, physics subworlds, Create contraptions, and Ponder scenes bypass main-world culling and static VBO baking completely.
  - Guarded `HiZOcclusionCuller` against Shipyard/out-of-range chunk coordinates (`|chunkX/Z| >= 600_000` or Chebyshev distance `> 64`) and automatically yielded Chunk Hi-Z when local-origin physics subworld mods (`aeronautics` / `create_aeronautics` / `simulated`) are present.

### Performance & UX Polish
- **Create Factory Particle & Shader Shadow Refinement**: Added a generous near-field burst cap (`4m .. fullDist`, default 16 particles/tick per `2×2×2` cell) in `ParticleEngineMixin` to curb 1% Low spikes near dense single-chunk Create boilers/blaze burners without touching close-up `<4m` effects, plus a dedicated 16m shader shadow-pass detail cap for Create internal BERs (keeping main pass 100% intact).
- **GGTU Auto-Yield**: Automatically detects **GGTU** (`ggtu`) and yields RenderPulse's 3D FSR 1.0 upscaler to avoid dual-upscaler FBO/temporal-jitter conflicts.
- **`F6` Vanilla Compare (`OFF`) GUI Clarity**: Greys out and disables optimization sub-toggles, 3D FSR button, and tuning sliders when Preset = `OFF` (while preserving saved states, keeping `F8` Profiler HUD active, and preserving hover tooltips on disabled controls).

## [3.0.1] - 2026-12-05

### Bug Fixes & Compatibility
- **Fixed Forge 1.19.2 Startup Crash (`InvalidInjectionException`)**: Removed incorrect `remap = false` from `GlStateManagerBlendMixin` on MC 1.19.2 so `_blendFunc` (`m_84328_`) and `_blendFuncSeparate` (`m_84335_`) remap properly in SRG production environments (fixes GitHub Issues #1 and #2 on CTI & Enigmatica 9 Expert).
- **Fixed Full-UI Flicker with Gnetum / Exordium (All 7 Targets)**: Added dual Mixin-plugin + runtime auto-yield in `RenderPulseMixinPlugin`, `RenderPulsePlatform`, and `GpuHudCache` so RenderPulse automatically yields its offscreen GPU HUD Cache whenever **Gnetum** (`gnetum`) or **Exordium** (`exordium`) is installed, keeping all 3D world GPU optimizations active without HUD FBO contention.
- **Hardened MC 1.19.2 GL Shader & YSM Live Overlay State**: Cleared active `ShaderInstance` before custom GLSL passes in `GpuHudCache` and `WorldUpscaler` to prevent `ShaderInstance.lastProgramId` desync, and reinforced the 1.19.2 YSM extra-player live passthrough hook (`EventPriority.HIGHEST`, `GuiOverlayManager` fallback lookup, explicit 2D ortho/modelview matrix save/restore, and `endBatch()`).

## [3.0.0] - 2026-12-03

### Highlights
- Unified multi-loader monorepo (`shared/common`, `shared/mc1192`, `shared/mc1201`, `shared/mc1211`, `targets/*`) supporting **7 targets**:
  - **Forge**: `1.19.2`, `1.20.1`, `1.21.1`
  - **NeoForge**: `1.20.1` (Forge-compatible bridge), `1.21.1`
  - **Fabric**: `1.20.1`, `1.21.1`
- **Zero-Distance Section-Merged BER GPU VBO Cache**: Compiles static `BlockEntityRenderer` geometry into per-`SectionPos` static VBOs batched by `RenderType`, with 2-frame change detection and instant packet/block/light invalidation.
- **Oculus / Iris Shadow Pass VBO Reuse**: Reuses main-pass cached static BER VBOs in shader shadow passes.
- **Hi-Z 2.0 Compute Occlusion (`512×512`) + Terrain Chunk Section Culling**: Full-depth compute pyramid occluding machines, entities, and `16×16×16` Embeddium/Sodium terrain sections with fast-turn anti-flicker guards.
- **GPU Offscreen HUD Cache (`FBO`) + 6 Community UI Fixes**: Fixed HUD flicker, premultiplied alpha overexposure, `GL_FRAMEBUFFER_SRGB` washed-out menus, YSM paperdoll stall, Xaero in-world waypoint lag, and single-frame passthrough overhead.
- **Dense Drop/Mob Cell Deduplication**: Same-cell duplicate thinning without hiding visible sparse items/entities by distance or pixel size.
- **3D-Only Offscreen AMD FSR 1.0 (`EASU + RCAS`) Upscaler**: Default `OFF`; keeps `Window` dimensions and all 2D UI/HUD/fonts at 100% native resolution, compatible with Oculus/Iris depth buffer versioning (`WorldUpscaler`).
- **In-Game `F6` Config UI & Instant Hover Tooltips**: Bilingual (`zh_cn` / `en_us`) explanations, plus `/renderpulse diag` and `/renderpulse bench`.

### Verified Live Benchmarks
- **ATM9 (`1.20.1 Forge`, Shaders + FSR1 85%)**: Avg `41.9 → 72.1 FPS` (`+72%`), `1% Low 12.0 → 29.0 FPS` (`2.42×`), `P99 59.7 → 24.3 ms`.
- **ATM10 (`1.21.1 NeoForge`, 400+ mods, Iris Shaders ON, Native Res)**: Avg `61.6 → 81.6 FPS` (`+32.4%`), `1% Low 25.7 → 41.2 FPS` (`+60.0%`), `P99 29.1 → 20.1 ms`.
