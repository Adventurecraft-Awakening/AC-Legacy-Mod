# Moving off legacy OpenGL: SDL_GPU, Vulkan or WebGPU

Which API should replace the fixed-function OpenGL that vanilla and AC draw with: **SDL_GPU**,
**Vulkan** or **WebGPU** (native `webgpu.h` via wgpu-native or Dawn)?

**Status:** not scheduled; nothing built or timed. Code-size statements are guesses.

**Recommendation:** first move all rendering onto our own shaders behind a small render layer,
still on GL. Then add **SDL_GPU** as the backend. Take WebGPU instead only if hardware occlusion
queries are needed before LWJGL ships SDL 3.6. Take Vulkan only for features neither other has.

## Where we are

- SDL3 window from the LWJGL3 injector; LWJGL 3.4.3 (SDL 3.4.14). No shaders.
- macOS (M4 Pro) offers a `2.1 Metal - 91.7` context or a 4.1 core profile without fixed function, so the two
  can't share a context there.
- `GLnn.glXxx` call sites (2026-12-19): vanilla b1.7.3 ~1,150 in 74 files, AC ~680 in 66 files. Mostly
  fixed-function state, the matrix stack, immediate mode and `Tesselator` `GL_QUADS`, and display lists.
- Already modern: [GLDevice](../../src/main/java/dev/adventurecraft/awakening/client/gl/GLDevice.java) (buffers,
  shared quad index buffer) and VBO chunk meshes built off-thread, though drawn with fixed-function pointers.

## The same work for all three

- **One switch for the whole frame.** None can draw into a frame alongside GL, and macOS has no GL interop with
  Metal or Vulkan, so all GL calls move before the first frame shows.
- **State becomes pipelines:** a state key and pipeline cache. Alpha test becomes `discard`; fog and lighting
  become shader code.
- The matrix stack moves to the CPU, see [below](#posestack-for-entities). Display lists become vertex buffers. Those
  of models are gone already.
- **No wide lines** (Vulkan has `wideLines`, MoltenVK doesn't): the `glLineWidth` users need lines expanded into
  quads in a vertex shader.
- **Higher minimum spec:** GL 2.1-only GPUs stop working unless GL stays as a fallback.

So the cheapest order, whichever API wins:

1. **A render layer on GL:** pipeline state key and cache, CPU matrix stack, buffer and texture handles, indexed
   draws. Port terrain, then entities and models, GUI and font, particles, sky and weather. On macOS that means
   GLSL 1.20 in the 2.1 context, so unported code keeps fixed function meanwhile. This step alone delivers
   [floating-world-origin.md](floating-world-origin.md) and [circular-fog.md](circular-fog.md), and allows the fixes in
   [texture-bleeding.md](texture-bleeding.md): tiles in texture arrays, which the 2.1 context and all three APIs have.
2. **A second backend behind the layer,** once nothing calls GL directly.

Mojang went roughly this way: shader-only GL first (from memory: GL 3.2 core from 1.17), then Vulkan,
experimental in 26.2 and default in 26.4, with GL kept as fallback.

## PoseStack for entities

The goal is a `PoseStack` on the CPU for all entities. It waits for the render layer (User, 2027-01-01).

- **Done without it:** each mob is one draw, and script models that follow each other with the same texture and color share one.
  Nothing in a vanilla model but `ModelPart` moves anything, so the parts are moved on the CPU, and the GL matrix only has where the
  mob stands. On an M4 Pro a mob takes 6.9 µs, 10.9 µs with a buffer for each part, and 19 µs with the display lists of vanilla.
- **What it adds:** mobs with the same texture could share a draw, and shaders need the matrix anyway. What it saves beyond
  that wasn't measured.
- **With shaders: one static mesh for each mob** (User, 2027-01-01). All parts are in one vertex buffer, each corner has the number of its
  part, and the shader moves it with the matrix of that part. Then only the matrices are sent for each frame, and a mob is still one draw.
  - Without shaders that takes a draw for each part, as fixed function has one matrix for each draw. So until then the corners are
    sent for each frame: about 5 KB for a mob, so about 16 MB/s for 50 mobs at 60 FPS (calculated).
  - All timings here are from a Mac, where the CPU and GPU share memory. Not measured with a graphics card of its own memory.
  - `f5f5ac77` has a `ModelMesh` with a buffer for each part, to start from.
  - To check: how many matrices fit into the uniforms of GLSL 1.20. Script models can have many bones, such as 46 in a werewolf.
- **Ruled out: fewer matrix calls alone.** One `glMultMatrixf` instead of the calls to translate and rotate each part saved nothing
  (10.6 µs against 10.4 µs). The draws cost the time, not the matrices.
- **Size** (counted 2027-01-01): 202 matrix calls in 30 methods of 22 entity and tile entity renderers of vanilla, 65 for held items, and
  about 20 files of AC. Two ways:
  - **Redirect the calls:** one mixin for all those renderers sends them to a stack in Java, which loads its matrix into GL before anything
    draws the old way. Guess: 150 to 250 lines. Each draw that is missed ends up in the wrong place.
  - **Use it directly in the renderers:** the clean end state, but it overwrites most of those methods. #160 has a `PoseStack` that only
    a few renderers use, and emulates the other calls.

## What decides it

| | SDL_GPU | Vulkan | WebGPU |
|---|---|---|---|
| **Java binding, natives** | Already on the classpath (`org.lwjgl.sdl.SDLGPU`) | `lwjgl-vulkan` + `lwjgl-vma` | None in LWJGL: third party or our own with jextract; natives ours to ship unless bundled |
| **macOS** | Native Metal | MoltenVK, with portability gaps | Native Metal |
| **Sync, memory, swapchain** | SDL | Us | The implementation |
| **Occlusion queries** | Not before SDL 3.6 | Yes | Yes, in core |
| **Timestamp queries** | Not before SDL 3.6 | Yes | Optional feature |
| **Shaders** | One format per backend (SPIR-V, MSL, DXIL) | SPIR-V | WGSL |
| **Headroom** | Compute, indirect; no bindless, mesh shaders, MDI count or ray tracing | Everything | Between the two (wgpu adds MDI count and more) |
| **API stability** | Stable | Stable | wgpu-native isn't on the stable header yet |
| **Per-call CPU cost** | Low | Lowest | Highest: every call validated (not measured) |
| **Backend code to write** | Smallest (guess) | Largest, a few thousand lines just to match the others (guess) | Close to SDL_GPU, plus binding and surface plumbing (guess) |

- **Performance.** AC's frame is CPU-bound in Java (baseline in
  [render-section-tree.md](../world/render-section-tree.md)), which no API fixes by itself. Gains come from
  fewer, larger draws, which all three allow. Until then, WebGPU's per-call validation works against AC.
  Vulkan's headroom matters only once rendering is GPU-driven.
- **Occlusion queries.** AC reads back one query per section on the CPU.
  - SDL_GPU needs SDL 3.6 in an LWJGL release (guess: LWJGL 3.4.4 or later). Results then reach the
    CPU only through a transfer buffer and fence; SDL calls occlusion queries "a legacy feature"
    and points to Hi-Z culling.
  - **Alternative: a CPU flood-fill** through each section's open faces, walking the section tree
    from the camera, so SDL_GPU's gap disappears. Modern Minecraft culls caves this way (from memory).
- **Shader pipeline:** compile all shaders in a Gradle task and ship the outputs in the jar. For
  SDL_GPU: GLSL → SPIR-V (`lwjgl-shaderc`), then → MSL (`lwjgl-spvc`, which also reports the
  resource layout); follow the binding layout on `SDL_CreateGPUShader`. D3D12 shaders are optional,
  since SDL can pick Vulkan on Windows. Not SDL_shadercross: it has no LWJGL binding, and its public
  header was still changing (December 2026).

## Open questions

- When does LWJGL ship SDL 3.6? Check its changelog or a nightly's `SDLVersion`. Matters only if
  hardware occlusion queries stay.
- Keep GL as a fallback? Depends on how many players have GL 2.1-only hardware; not measured.
- A spike would replace the guesses: draw the terrain pass through SDL_GPU and compare lines of
  code and main-thread time per frame against GL. A jWebGPU version would measure WebGPU's
  validation cost.
- Not checked: whether SDL 3.6's Metal and D3D12 backends report timestamps; how modern Minecraft
  draws wide lines; whether current wgpu-native and Dawn accept SPIR-V.

## Sources

- SDL: [GPU category](https://wiki.libsdl.org/SDL3/CategoryGPU),
  [3.6.0 change notes](https://discourse.libsdl.org/t/sdl-added-change-notes-for-sdl-3-6-0/70493),
  [README-GPU-3.6.md](https://github.com/libsdl-org/SDL/blob/main/docs/README-GPU-3.6.md),
  [PR #247, open query backend items](https://github.com/thatcosmonaut/SDL/pull/247),
  [no occlusion queries in SDL_GPU 3.5](https://libcna.com/known-issues/limitations/cna-plat-005.html),
  [FNA3D's SDL_GPU driver](https://libcna.com/known-issues/limitations/cna-plat-017.html)
- SDL_shadercross: [introduction](https://moonside.games/posts/introducing-sdl-shadercross/),
  [rewrite, Dec 2026](https://discourse.libsdl.org/t/sdl-shadercross-rewrite-resource-processing/70428)
- Minecraft: [26.2 Snapshot 1](https://minecraft.wiki/w/Java_Edition_26.2_Snapshot_1) (Vulkan,
  MoltenVK, GL fallback), [26.4 Snapshot 1](https://minecraft.wiki/w/Java_Edition_26.4_Snapshot_1),
  [Speaway on MoltenVK cost (third party)](https://speaway.com/articles/minecraft-java-opengl-to-vulkan)
- WebGPU: [W3C spec, CR Draft 2026-11-16](https://www.w3.org/TR/webgpu/),
  [webgpu-headers](https://github.com/webgpu-native/webgpu-headers),
  [1.0 roadmap](https://github.com/webgpu-native/webgpu-headers/issues/281),
  [wgpu-native](https://github.com/gfx-rs/wgpu-native),
  [Dawn's emdawnwebgpu README](https://github.com/google/dawn/blob/main/src/emdawnwebgpu/pkg/README.md),
  [wgpu features](https://docs.rs/comfy/latest/comfy/wgpu_types/struct.Features.html),
  [go-webgpu](https://pkg.go.dev/github.com/go-webgpu/webgpu/wgpu), [wgpu.rs](https://wgpu.rs/)
- Java bindings: [jWebGPU](https://github.com/xpenatan/jWebGPU),
  [webgpu-java](https://github.com/bahaa/webgpu-java),
  [wgpu4j](https://github.com/Mr-Zombii/wgpu4j),
  [java-to-webgpu](https://github.com/MonstrousSoftware/java-to-webgpu)
- [Apple OpenGL capabilities tables](https://developer.apple.com/opengl/OpenGL-Capabilities-Tables.pdf)
