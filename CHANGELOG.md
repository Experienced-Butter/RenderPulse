# Changelog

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
