# Third-Party Notices & Attributions

RenderPulse incorporates or ports the following third-party open-source components:

---

## 1. AMD FidelityFX Super Resolution 1.0 (FSR 1.0 — EASU & RCAS)

Used in:
- `shared/common/src/main/java/com/renderpulse/client/upscale/WorldUpscalerShaders.java`

License: **MIT License**  
Copyright © 2021 Advanced Micro Devices, Inc. All rights reserved.

> Permission is hereby granted, free of charge, to any person obtaining a copy
> of this software and associated documentation files (the "Software"), to deal
> in the Software without restriction, including without limitation the rights
> to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
> copies of the Software, and to permit persons to whom the Software is
> furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in
> all copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
> IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
> FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
> AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
> LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
> OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
> THE SOFTWARE.

---

## 2. Minecraft Modding Toolchains & Runtime Integration

- **Minecraft**: Copyright © Mojang Studios / Microsoft.
- **SpongePowered Mixin**: MIT License.
- **Minecraft Forge / NeoForge / Fabric Loader & Fabric API**: respective open-source licenses (LGPL-2.1 / Apache-2.0 / MIT).
- **Compatibility Hooks**: Conditional `@Pseudo` Mixin integration for **Embeddium / Sodium / Rubidium**, **Oculus / Iris Shaders**, and **Xaero's Minimap** (`RenderPulseMixinPlugin`); RenderPulse bundles zero code from those mods.
