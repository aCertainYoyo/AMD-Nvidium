# AMD-Nvidium

GPU-driven **Vulkan** terrain rendering backend for [Sodium](https://modrinth.com/mod/sodium) and [Iris Shaders](https://modrinth.com/mod/iris) on **AMD GPUs** for **Minecraft 26.3 (Fabric)**.

Built on Minecraft 26.3's native `RenderPearl` Vulkan backend, **AMD-Nvidium** brings Nvidium's persistent GPU chunk cache and hierarchical GPU occlusion culling to discrete **AMD Radeon RX** cards and integrated **AMD Ryzen / Steam Deck** APUs—with native **Wave32 / Wave64** hardware DPP subgroup optimization and full **Iris 1.12.3+ Vulkan** shaderpack support.

## Supported AMD Hardware & Pipelines

AMD-Nvidium automatically selects the optimal Vulkan pipeline for your AMD Radeon GPU:

1. **Hardware Mesh Shader Pipeline (`VK_EXT_mesh_shader`)** — *AMD RDNA 4 (RX 9000), RDNA 3 / 3.5 (RX 7000, Ryzen 780M / 880M / 890M / 8060S), and RDNA 2 (RX 6000, 680M / 660M, Steam Deck Van Gogh)*
   - Full Task + Mesh shader terrain pipeline over `VK_EXT_mesh_shader` and `bufferDeviceAddress`.
   - Independent `VK_EXT_subgroup_size_control` **Wave32** locking on 32-wide Compute and Mesh stages so RDNA 2/3/4 GPUs run at full SIMD occupancy with zero half-wave Wave64 waste.
   - Hardware single-wave **AMD DPP** `subgroupExclusiveAdd` / `subgroupAdd` compaction across `terrain/mesh.glsl`, `command_buffer_builder.comp`, and Iris indirect builders (eliminating 5-stage LDS barrier loops on all AMD Wave32 and Wave64 hardware, with an automatic LDS fallback).
   - Native `VK_KHR_fragment_shader_barycentric` support and uniform-control-flow barriers across quad-sorting mesh workgroups to prevent RADV / Adrenalin GPU hangs.
   - Optional sparse residency (`sparseResidencyBuffer`) on discrete Radeon RX cards with automatic contiguous VMA arena fallback on integrated Ryzen / Steam Deck APUs.

2. **Vulkan Compute-MDI Vertex-Pulling Pipeline (`VK_COMPUTE_MDI`)** — *AMD RDNA 1 (RX 5000), GCN 5 / Vega (RX Vega 56/64, Radeon VII, Ryzen Vega iGPUs), and GCN 4 / Polaris (RX 400/500)*
   - Runs the full GPU-driven Nvidium region/section depth occlusion pipeline, directional face-range culling, bitonic translucency sorting, and persistent GPU terrain cache **without requiring `VK_EXT_mesh_shader`, `bufferDeviceAddress`, or 8/16/64-bit shader integers**.
   - Expands visible chunk face slices on the GPU into 16-quad software meshlets and renders each terrain pass via indirect instanced vertex pulling (`vkCmdDrawIndexedIndirect`).

## Iris 1.12.3+ Vulkan Shaderpack Support

Instead of disabling GPU-driven rendering when a shader pack is active, AMD-Nvidium stays active alongside **Iris 1.12.3+ (Vulkan)** across all supported AMD GPUs:

- **Native `ExtendedShader` Indirect Execution**: Preserves Iris's extended terrain vertex attributes (`XHFPTerrainVertex`: `mc_Entity`, `iris_Normal`, `at_tangent`, `mc_midTexCoord`, `at_midBlock`, PBR normals/specular, and `mc_chunkFade` texel buffer timestamps) inside AMD-Nvidium's persistent GPU terrain arena and feeds compacted `VkDrawIndexedIndirectCommand` lists directly into Iris's unmodified `VulkanGraphicsPipeline` via `vkCmdDrawIndexedIndirectCount` (with automatic fallback to `vkCmdDrawIndexedIndirect`).
- **Hardware Depth Occlusion in Main GBuffer Passes**: Draws previous-frame visible solid terrain into Iris's GBuffer targets and Reverse-Z depth attachment, pauses Iris's `VkRenderPass` to run depth-only `RegionRasterizer` + `SectionRasterizer` occlusion tests and `iris_terrain_indirect.comp`, resumes Iris's `VkRenderPass` with `VK_ATTACHMENT_LOAD_OP_LOAD`, and renders disoccluded temporal solid, split alpha-cutout, and back-to-front sorted translucent passes.
- **Isolated GPU Shadow-Map Indirect Pipeline**: Runs a dedicated `iris_shadow_indirect.comp` pass against Iris's `AdvancedShadowCullingFrustum`, `SafeZoneCullingFrustum` (for voxelized / GI / path-traced packs), and `BoxCullingFrustum` without disturbing main-camera temporal visibility state, keeping cached `Region Keep Distance` terrain casting distant shadows beyond server view distance.

## Features

- **Auto-Prefer Vulkan**: Automatically selects Minecraft 26.3's built-in Vulkan backend when `Graphics API` is left on `Default` (with safe fallback to OpenGL if Vulkan is unavailable).
- **Live AMD Memory Budgeting & ReBAR / SAM Detection**: Uses `VK_EXT_memory_budget` to budget discrete Radeon VRAM accurately (both with and without Smart Access Memory / Resizable BAR, never confusing a 256 MiB PCIe BAR heap with full VRAM) and unified APU memory.
- **Minecraft 26.3 OIT Support**: Full support for both traditional alpha-blended translucency and Minecraft 26.3's Wavelet Order-Independent Transparency (`Improved Transparency`).
- **In-Game Toggle for Iris Support**: Toggle `Iris Vulkan Shaderpack Support` anytime in `Video Settings -> AMD-Nvidium`.

## Requirements

- **Minecraft**: `26.3`
- **Mod Loader**: Fabric Loader `>= 0.18.4` + Fabric API
- **Sodium**: `0.9.2` – `0.9.4+mc26.3`
- **Iris Shaders** *(optional)*: `1.12.3+mc26.3` (Vulkan)
- **Graphics API**: Vulkan (`Options -> Video Settings -> Graphics API -> Vulkan`, enabled automatically when left on `Default`)
- **Drivers**: Up-to-date AMD Software: Adrenalin Edition on Windows or Mesa `RADV` on Linux

## Building & Testing

Requires **JDK 25**:

```bash
./gradlew build
```

`./gradlew test` compiles every `VK_EXT_mesh_shader`, `VK_COMPUTE_MDI`, and `Iris` Vulkan GLSL shader permutation (in both single-wave AMD DPP `AMD_SINGLE_WAVE_32` mode and generic LDS fallback mode) to Vulkan 1.2 SPIR-V via `Shaderc` and validates descriptor reflection via `SPIRV-Cross`.

Built mod JARs are written to `build/libs/`.

## JVM Flags

| Property | Description |
|---|---|
| `-Damdnvidium.disable=true` | Start with AMD-Nvidium disabled (uses Sodium's renderer) |
| `-Damdnvidium.preferOpenGL=true` | Do not auto-switch `Default` Graphics API to Vulkan |
| `-Damdnvidium.forceSparse=true` | Force sparse buffer residency on integrated APUs supporting it |
| `-Damdnvidium.debug=true` | Enable verbose debug logging and SPIR-V debug symbols |

## License & Credits

Licensed under **LGPL-3.0** (see `LICENSE`).

Ported and adapted for AMD GPUs by **aCertainYoyo**, based on [Nvidium](https://github.com/MCRcortex/nvidium) by **Cortex** and the Minecraft 26.x continuation by **drouarb**.
