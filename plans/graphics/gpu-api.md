# Moving off legacy OpenGL: SDL_GPU, Vulkan or WebGPU

Which API should replace the fixed-function OpenGL that vanilla and AC draw with? This compares
three candidates: **SDL_GPU**, **Vulkan**, and **WebGPU** (the native `webgpu.h` API through
wgpu-native or Dawn). Not scheduled. Nothing here was built or timed, and code-size figures are
guesses.

**Recommendation:** first move all rendering onto our own shaders, behind a small render
layer, while still on GL. Then add **SDL_GPU** as the backend. Take WebGPU instead only if
hardware occlusion queries are needed before LWJGL ships SDL 3.6. Take Vulkan only for
features neither of the others has.

## Today (verified 2026-12-19)

This is the state with the windowing PR merged (the SDL3 build of the LWJGL3 injector); before
it, the project is on LWJGL 3.3.6 and a GLFW window.

- **Window:** the LWJGL3 injector gives an SDL3 window. `MixinMinecraft.init_createDisplay` sets
  `SDL_GL_*` attributes but asks for no GL version, and a GL 3 core experiment is commented
  out there.
- **Libraries:** LWJGL 3.4.3 (`lwjgl-sdl`, `-opengl`, `-stb`, `-openal`). Its SDL is 3.4.14.
- **Context on macOS (M4 Pro):** the log says `GL_VERSION: 2.1 Metal - 91.7`. That's Apple's
  legacy profile, implemented on Metal. Apple offers it or a 4.1 core profile without fixed
  function, nothing in between, so fixed function and modern GL can't share a context there.
- **How much GL there is**, counted as `GLnn.glXxx` call sites (no file imports GL statically):

  | Code | Files using `org.lwjgl.opengl` | GL call sites |
  |---|---|---|
  | Vanilla b1.7.3 | 74 | ~1,150 |
  | AC (`src/`) | 66 | ~680 |

  Mixins replace some vanilla methods, so the rows overlap a little.
- **What dominates:**
  - `glEnable`/`glDisable` (~490 together) and the rest of the fixed-function state: blend,
    alpha test, depth mask, fog, lights.
  - The matrix stack (~600 rotate, translate, scale, push and pop calls).
  - Immediate-mode colour and vertices, and vanilla's `Tesselator` drawing `GL_QUADS`.
  - Display lists in `ModelPart`, `Font`, `Chunk` and `OffsettedRenderList`.
- **AC-specific GL:** `glLineWidth` in 8 files (map editing, cutscene camera, hookshot, tile
  entity debug renderers), `ARB_occlusion_query` per render section, `NV_fog_distance` and
  `ARB_debug_output`.
- **Already modern:** `client/gl/GLDevice` wraps buffers (create, upload, copy, unsynchronized
  map) and builds a shared quad index buffer (`bindQuadElements`). Chunk meshes are VBOs built
  off-thread, though they're drawn with fixed-function pointers.

## The same work for all three

- **One switch for the whole frame.** None of them can draw into a frame alongside GL, and
  macOS has no GL interop with Metal or Vulkan to composite through. Every GL call in vanilla
  and AC moves before the first frame shows.
- **State becomes pipelines.** All three bake blend, depth, cull, vertex layout and shaders
  into immutable pipelines, so the GL state calls turn into a state key and a pipeline cache.
  Alpha test becomes `discard`, and fog and lighting become shader code.
- **The matrix stack moves to the CPU** (JOML or a small `PoseStack` of our own), with the
  result sent as a matrix per draw. Display lists become baked vertex buffers.
- **No quads, no triangle fans:** only point, line and triangle lists and strips. The quad
  index buffer in `GLDevice` already covers this.
- **No wide lines.** SDL_GPU and WebGPU have no line width. Vulkan has `wideLines`, but MoltenVK
  can't offer it because Metal has none. The `glLineWidth` users need lines expanded into
  quads in a vertex shader. Modern Minecraft draws its lines that way, as far as I remember;
  not checked.
- **All shaders are new;** there are none today.
- **The minimum spec rises.** GPUs that have GL 2.1 but no Vulkan, D3D12 or Metal stop working
  unless GL stays as a fallback backend. Mojang kept one for its Vulkan switch.

That makes this order the cheapest whichever API wins:

1. **A render layer on GL.** It holds a pipeline state key and cache, a CPU matrix stack,
   buffer and texture handles, and indexed draws. Port one subsystem at a time: terrain, then
   entities and models, GUI and font, particles, sky and weather. On macOS that means
   GLSL 1.20 in the 2.1 context, so code not yet ported keeps using fixed function meanwhile.
   This step alone delivers [floating-world-origin.md](floating-world-origin.md) and
   [circular-fog.md](circular-fog.md).
2. **A second backend behind the layer,** once nothing calls GL directly. GL can stay as the
   fallback.

Mojang went roughly this way. Rendering became shader-only on GL first (a GL 3.2 core
context from 1.17, from memory). Vulkan then arrived as a second backend, experimental in
26.2 and the default in 26.4, with GL kept as a fallback.

## Comparison

| | SDL_GPU | Vulkan | WebGPU (wgpu-native / Dawn) |
|---|---|---|---|
| **Java binding** | **Already on the classpath:** `org.lwjgl.sdl.SDLGPU` (~90 functions) in `lwjgl-sdl` 3.4.3 | `lwjgl-vulkan` (+ `lwjgl-vma`), same LWJGL release; hundreds of functions | **None in LWJGL.** Third-party: jWebGPU (JNI/FFM, wgpu or Dawn, updated Sep 2026), bahaa/webgpu-java (FFM, JDK 25.0.2+, experimental, Nov 2026), wgpu4j (Panama, stale since mid-2025), or our own with jextract. AC targets Java 25, so FFM works |
| **Natives** | Come with LWJGL | Come with LWJGL; MoltenVK bundled for macOS | Ours to ship for each OS and arch, unless the binding bundles them |
| **Window** | `SDL_ClaimWindowForGPUDevice` on our SDL3 window | `SDL_Vulkan_CreateSurface`, then our own swapchain and its recreation | Surface from SDL's native handles: `SDL_Metal_CreateView`/`GetLayer`, or the `SDL_PROP_WINDOW_*` HWND, X11 and Wayland properties |
| **macOS** | Native Metal | MoltenVK on Metal, with the portability subset's gaps (no triangle fans, no wide lines, others). Mojang says the layer costs no performance (reported second-hand) | Native Metal in both wgpu and Dawn |
| **Windows / Linux** | Vulkan or D3D12 / Vulkan | Vulkan | Vulkan or D3D12 / Vulkan (wgpu also has a GL/GLES backend) |
| **Minimum** | Vulkan 1.0 plus a short list; D3D12 FL 11_0 with binding tier 2; Metal on macOS 10.14+ | Ours to set; Mojang requires 1.2 with dynamic rendering and push descriptors | Whatever the implementation needs on each backend |
| **Who handles sync, memory, swapchain** | SDL | **Us**: barriers, semaphores, allocation, frames in flight | The implementation |
| **Uploads** | Transfer buffer, then a copy pass; `cycle` flags rename on write, like `MAP_INVALIDATE` | Staging buffers and barriers by hand, or host-visible device memory (ReBAR) where present | `writeBuffer`/`writeTexture` on the queue, or mapped staging buffers |
| **Binding resources** | Fixed slots; 4 uniform slots per stage, pushed per draw | Descriptor sets or push descriptors, push constants | Bind groups; push constants ("immediates") as a wgpu extension |
| **Shaders** | **One format per backend:** SPIR-V, MSL/metallib, DXIL. Build with `lwjgl-shaderc` + `lwjgl-spvc`; SDL_shadercross has no LWJGL binding | SPIR-V | WGSL. wgpu also takes SPIR-V and GLSL (from memory) |
| **Occlusion queries** | **Not in SDL 3.4** (what LWJGL ships). Added in SDL 3.6.0 | Yes | **Yes, in core** |
| **Timestamp queries** | Not in SDL 3.4. SDL 3.6 has them per pass, but a frequency of 0 means unsupported; the development PR listed Metal and D3D12 as open | Yes | Optional feature, per pass; finer-grained in wgpu as native extensions |
| **Headroom** | Compute and indirect draws; no bindless, mesh shaders, MDI count or ray tracing | Everything the driver exposes | Between the two: wgpu adds MDI and MDI count, push constants and more |
| **API stability** | Stable SDL3 ABI | Stable | Core `webgpu.h` called stable, Dawn implements it; **wgpu-native doesn't yet**; spec is a Candidate Recommendation Draft |
| **Per-call CPU cost** | Low | Lowest, and ours to waste | Highest: every call is validated, as the web requires (not measured) |
| **Debugging** | Debug mode enables Vulkan or Metal validation underneath; Xcode capture on macOS | Validation layers; RenderDoc (not on macOS) | Validation is always on; Xcode capture on macOS, RenderDoc elsewhere |
| **Precedent** | FNA3D has an SDL_GPU driver | Minecraft Java 26.4 | No Minecraft precedent. wgpu runs Bevy and Firefox's WebGPU; Dawn is Chrome's |
| **Code we'd write for the backend** | Smallest (guess) | Largest: a few thousand lines just to reach what the other two provide (guess) | Close to SDL_GPU, plus binding and surface plumbing (guess) |

## Notes on the comparison

- **Occlusion queries.** AC reads back one query per section on the CPU, and
  [render-section-tree.md](../world/render-section-tree.md) keeps that.
  - **SDL_GPU** needs SDL 3.6 inside an LWJGL release, and LWJGL 3.4.3 is the newest on
    Maven Central. Guess: it comes with LWJGL 3.4.4 or later. Even then, results reach the CPU
    only through a transfer buffer and a fence. SDL's own notes call occlusion queries "a legacy
    feature" and point to Hi-Z culling instead.
  - **A CPU flood-fill** through each section's open faces avoids queries altogether. Modern
    Minecraft culls caves this way (from memory). It would walk the section tree from the
    camera outward with no GPU round trip, and it would remove the gap for SDL_GPU.
  - Decide this before the section tree's step 2.
- **Shader pipeline.** Whichever API is picked, compile all shaders in a Gradle task and ship
  the outputs in the jar, so no shader compiler runs on players' machines. For SDL_GPU that
  task is GLSL → SPIR-V (shaderc), then SPIR-V → MSL (spvc). spvc also reports each shader's
  resource layout. Resources must follow SDL's binding layout, described on
  `SDL_CreateGPUShader`. D3D12 shaders are optional, since SDL can pick Vulkan on Windows.
  SDL_shadercross does all of this, but it would have to run as a build-time CLI, and its
  public header was still changing in December 2026.
- **Performance.** AC's frame is CPU-bound in Java: sorting, culling and `renderChunks` (see
  the baseline in render-section-tree.md). No API fixes that by itself. The gains come from
  fewer, larger draws, which all three allow. WebGPU's per-call validation works against AC's
  many small draws until those are batched. Vulkan's extra headroom (bindless, GPU-driven
  culling) matters only once rendering is GPU-driven.
- **Web builds.** SDL 3.6 adds WebGPU as a *backend* of SDL_GPU for browsers. It doesn't
  matter for a desktop Java mod, but SDL_GPU code wouldn't be a dead end there.

## Open questions

- When does LWJGL ship SDL 3.6? Check the LWJGL changelog or a nightly's `SDLVersion`. It
  matters only if hardware occlusion queries stay.
- Keep GL as a fallback backend after the switch? It depends on how many players have
  GL-2.1-only hardware, and nothing measures that today.
- A spike would turn the guesses above into numbers: draw the terrain pass through SDL_GPU on
  the SDL3 window, and compare lines of code and main-thread time per frame against GL.
  Adding a jWebGPU version of the same spike would measure WebGPU's validation cost.
- Not checked:
  - whether SDL 3.6's Metal and D3D12 backends report timestamps;
  - how modern Minecraft draws wide lines;
  - whether current wgpu-native and Dawn releases accept SPIR-V input.

## Sources

- [SDL3 GPU category: requirements, shader formats, uniform slots](https://wiki.libsdl.org/SDL3/CategoryGPU)
- [SDL 3.6.0 change notes, 2026-12-18](https://discourse.libsdl.org/t/sdl-added-change-notes-for-sdl-3-6-0/70493) and [README-GPU-3.6.md](https://github.com/libsdl-org/SDL/blob/main/docs/README-GPU-3.6.md)
- [thatcosmonaut/SDL PR #247 (query work, open backend items)](https://github.com/thatcosmonaut/SDL/pull/247)
- [CNA-PLAT-005: no occlusion queries in SDL_GPU 3.5](https://libcna.com/known-issues/limitations/cna-plat-005.html), [CNA-PLAT-017: FNA3D's SDL_GPU driver, tried first and used on Apple](https://libcna.com/known-issues/limitations/cna-plat-017.html)
- [Introducing SDL_shadercross](https://moonside.games/posts/introducing-sdl-shadercross/) and [its resource processing rewrite, Dec 2026](https://discourse.libsdl.org/t/sdl-shadercross-rewrite-resource-processing/70428)
- [Minecraft Wiki: 26.2 Snapshot 1 (Vulkan backend, requirements, MoltenVK, GL fallback)](https://minecraft.wiki/w/Java_Edition_26.2_Snapshot_1) and [26.4 Snapshot 1 (Vulkan default)](https://minecraft.wiki/w/Java_Edition_26.4_Snapshot_1)
- [Speaway: Minecraft Java moving to Vulkan (third party; MoltenVK cost)](https://speaway.com/articles/minecraft-java-opengl-to-vulkan)
- [W3C WebGPU, Candidate Recommendation Draft 2026-11-16](https://www.w3.org/TR/webgpu/)
- [webgpu-native/webgpu-headers](https://github.com/webgpu-native/webgpu-headers) and [its 1.0 roadmap, #281](https://github.com/webgpu-native/webgpu-headers/issues/281)
- [gfx-rs/wgpu-native (README: not yet on the stable header)](https://github.com/gfx-rs/wgpu-native), [Dawn's emdawnwebgpu README (core `webgpu.h` stable)](https://github.com/google/dawn/blob/main/src/emdawnwebgpu/pkg/README.md)
- [wgpu Features (native-only extensions)](https://docs.rs/comfy/latest/comfy/wgpu_types/struct.Features.html), [go-webgpu (immediates replacing push constants)](https://pkg.go.dev/github.com/go-webgpu/webgpu/wgpu), [wgpu.rs](https://wgpu.rs/)
- [jWebGPU](https://github.com/xpenatan/jWebGPU), [webgpu-java](https://github.com/bahaa/webgpu-java), [wgpu4j](https://github.com/Mr-Zombii/wgpu4j), [java-to-webgpu](https://github.com/MonstrousSoftware/java-to-webgpu)
- [Apple OpenGL capabilities tables](https://developer.apple.com/opengl/OpenGL-Capabilities-Tables.pdf)
- LWJGL 3.4.3 on Maven Central: `lwjgl-sdl` (SDL 3.4.14, `SDLGPU`, `SDLMetal`), `lwjgl-vulkan` (MoltenVK in natives-macos-arm64), `lwjgl-shaderc`, `lwjgl-spvc`
