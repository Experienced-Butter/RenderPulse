# Contributing to RenderPulse

Thanks for wanting to improve **RenderPulse**!

## Core Principles (Non-Negotiable)
1. **100% Client-Side, Visual-Only & Server-Safe**: Never modify server ticks (`TPS` / `MSPT`), machine recipes/speed, pipe throughput, AI tick rates, or item pickup logic. Keep Forge/1.20.1-NeoForge `RenderPulseMod` completely free of client-only class references (isolate client registrations in `RenderPulseClientInit`).
2. **Never Mutate `Window` Framebuffer Size**: Any resolution scaling must remain strictly isolated to offscreen 3D `TextureTarget`s (`WorldUpscaler`).
3. **Never Hide Visible Drops/Entities by Distance Alone**: Dense entity optimization deduplicates **overlapping/stacked** instances per spatial cell so visible isolated items remain intact.
4. **No Heavy GL Stalls on Render Thread**: Avoid per-frame `glGet*` synchronization stalls, GPU buffer readbacks without fences, or unbounded per-frame allocations.

## Repository Architecture
- `shared/common/` — Loader-agnostic config model, JSON persistence, GLSL shaders, compatibility rules (`OculusCompat`, `ModCompatRules`, `SableCompat`, `ImmersivePortalsCompat`, `RenderPassContext`, `LightColorCache`), profiler, budget tracker, and shared `zh_cn`/`en_us` lang resources.
- `shared/mc1192/` — MC `1.19.2` pipelines & mixins (`com.mojang.math`, `PoseStack` UI, Oculus `1.6.x`, Embeddium `0.3.x`).
- `shared/mc1201/` — MC `1.20.1` pipelines & mixins (`org.joml`, `GuiGraphics`, Oculus `1.6.x` & `1.7+`, Iris `1.7.x` & `1.8.x`, Embeddium).
- `shared/mc1211/` — MC `1.21.1` pipelines & mixins (`DeltaTracker`, `DataComponents`, `ByteBufferBuilder`/`MeshData`, Sodium `0.6+/0.8+`, Iris `1.7.x` & `1.8.x`).
- `targets/<version>-<loader>/` — Minimal loader-specific entrypoint, config bridge, commands, and `mods.toml` / `fabric.mod.json`.

## Building Locally
- Install **Gradle 8.13+**, **JDK 17** (for `1.19.2-*` / `1.20.1-*`), and **JDK 21** (for `1.21.1-*`).
- Build an individual target:
  ```powershell
  cd targets/1.21.1-neoforge
  gradle build --no-daemon
  ```
- Or build all targets at once on Windows:
  ```powershell
  .\scripts\build-all.ps1
  ```
  (Reads `JAVA_HOME_17` / `JAVA_HOME_21` or accepts `-Jdk17` / `-Jdk21` / `-GradleExe`.)

## Pull Requests
- Keep edits scoped cleanly to `shared/*` or the affected `targets/*`.
- Test both the target you modified and any sibling target sharing the edited source directory.
- Attach `/renderpulse diag` or `/renderpulse bench` metrics when submitting performance changes.
