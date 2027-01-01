package dev.adventurecraft.awakening.mixin.client.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.client.gl.GLBufferTarget;
import dev.adventurecraft.awakening.client.gl.GLDevice;
import dev.adventurecraft.awakening.client.renderer.ChunkBuilder;
import dev.adventurecraft.awakening.client.renderer.ChunkBuilderEntry;
import dev.adventurecraft.awakening.client.renderer.FailedChunkBuild;
import dev.adventurecraft.awakening.client.renderer.ChunkMesh;
import dev.adventurecraft.awakening.client.renderer.RenderSectionTree;
import dev.adventurecraft.awakening.common.*;
import dev.adventurecraft.awakening.entity.AC_Particle;
import dev.adventurecraft.awakening.extension.ExClass_66;
import dev.adventurecraft.awakening.extension.block.ExBlock;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.extension.client.render.ExGameRenderer;
import dev.adventurecraft.awakening.extension.client.render.ExWorldEventRenderer;
import dev.adventurecraft.awakening.extension.client.util.ExCameraView;
import dev.adventurecraft.awakening.extension.client.util.ExFrustum;
import dev.adventurecraft.awakening.extension.entity.ExEntity;
import dev.adventurecraft.awakening.extension.entity.ExMob;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunkCache;
import dev.adventurecraft.awakening.item.AC_ItemCursor;
import dev.adventurecraft.awakening.item.AC_Items;
import dev.adventurecraft.awakening.layout.IntRect;
import dev.adventurecraft.awakening.script.ScriptModelBase;
import dev.adventurecraft.awakening.util.GLUtil;
import dev.adventurecraft.awakening.util.MathF;
import dev.adventurecraft.awakening.world.BlockPos;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.longs.LongComparators;
import it.unimi.dsi.fastutil.longs.LongHeapPriorityQueue;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.particle.*;
import net.minecraft.client.renderer.Chunk;
import net.minecraft.client.renderer.DistanceChunkSorter;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.OffsettedRenderList;
import net.minecraft.client.renderer.Tesselator;
import net.minecraft.client.renderer.Textures;
import net.minecraft.client.renderer.culling.Culler;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.tileentity.TileEntityRenderDispatcher;
import net.minecraft.util.Mth;
import net.minecraft.world.ItemInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.dimension.Dimension;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.level.tile.entity.TileEntity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.*;
import org.lwjgl.util.vector.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.nio.IntBuffer;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

@Mixin(LevelRenderer.class)
public abstract class MixinWorldEventRenderer implements ExWorldEventRenderer {

    @Unique private static final int GL_QUERY_RESULT_NO_WAIT = 0x9194;

    @Unique private static final double CHUNK_SORT_THRESHOLD = 32.0;

    @Shadow public List renderableTileEntities;
    @Shadow private Level level;
    @Shadow private Textures textures;
    @Shadow private List<Chunk> dirtyChunks;
    @Shadow private Chunk[] chunks;
    @Shadow private int xChunks;
    @Shadow private int yChunks;
    @Shadow private int zChunks;
    @Shadow private Minecraft mc;
    @Shadow private IntBuffer occlusionCheckIds;
    @Shadow private boolean occlusionCheck;
    @Shadow private int ticks;
    @Shadow private int lastViewDistance;
    @Shadow private int noEntityRenderFrames;
    @Shadow private int totalEntities;
    @Shadow private int renderedEntities;
    @Shadow private int culledEntities;
    @Shadow int[] toRender;
    @Shadow IntBuffer resultBuffer;
    @Shadow private int totalChunks;
    @Shadow private int offscreenChunks;
    @Shadow private int occludedChunks;
    @Shadow private int renderedChunks;
    @Shadow private int emptyChunks;
    @Shadow private OffsettedRenderList[] renderLists;
    @Shadow double xOld;
    @Shadow double yOld;
    @Shadow double zOld;

    @Unique private long lastMovedTime = System.currentTimeMillis();

    @Unique private final List<ChunkMesh>[] renderBuffers = new List[ChunkMesh.MAX_TEXTURES];
    /** Dirty chunks waiting to be rebuilt, in no particular order. */
    @Unique private final ArrayList<Chunk> pendingChunks = new ArrayList<>();
    /** Max-heap of rebuild keys, so the worst of the chunks picked so far is on top. */
    @Unique private final LongHeapPriorityQueue rebuildHeap = new LongHeapPriorityQueue(LongComparators.OPPOSITE_COMPARATOR);
    @Unique private final ArrayList<Chunk> rebuildBuffer = new ArrayList<>();
    /**
     * Mesh tasks submitted whose mesh was not uploaded or dropped yet. Kept below {@link #MAX_MESH_TASKS}
     * so neither the executor nor {@link #completionList} holds a long queue of builds the camera has
     * since moved away from: chunks wait in {@link #pendingChunks} instead, where they are
     * re-prioritized every frame.
     */
    @Unique private final AtomicInteger meshTasks = new AtomicInteger();
    @Unique private static final int MAX_MESH_TASKS = 4 * Math.max(1, Runtime.getRuntime().availableProcessors());
    @Unique private final Queue<ChunkBuilderEntry> completionList = new ConcurrentLinkedQueue<>();
    /** Builds that threw on a worker, for the main thread to mark their chunks dirty again. */
    @Unique private final Queue<FailedChunkBuild> failedBuilds = new ConcurrentLinkedQueue<>();

    @Unique private final Queue<ChunkBuilder> builderPool = new ConcurrentLinkedQueue<>();

    @Unique private RenderSectionTree sectionTree;
    /** Occlusion query ids not held by a section, taken from {@link #occlusionCheckIds}. */
    @Unique private final IntArrayList freeQueryIds = new IntArrayList();
    @Unique private int nextSectionId;
    /** The tree's version that {@link #chunks} and {@link #sortedBoxes} hold. */
    @Unique private int sectionArraysVersion;
    /** Every allocated box, nearest first as of the last sort. */
    @Unique private final ArrayList<RenderSectionTree.Box> sortedBoxes = new ArrayList<>();
    @Unique private boolean boxesNeedSort;
    /** Counts box sorts; a box re-sorts its sections when it is in view in a newer epoch. */
    @Unique private int sortEpoch;
    /**
     * Sections in view with something to draw (or not built yet), roughly nearest first: written by
     * {@link #cull} each frame, walked by {@link #render} and {@link #renderChunks}.
     */
    @Unique private Chunk[] visibleSections = new Chunk[0];
    @Unique private int visibleCount;
    /** The C: line's counts that cull knows (total, offscreen, empty), for render to report. */
    @Unique private int cullTotal;
    @Unique private int cullOffscreen;
    @Unique private int cullEmpty;
    /**
     * Terrain texture ids by {@link ChunkMesh#textureId}, looked up by {@link #ac$loadTerrainTextures}
     * once per render call: renderChunks runs once per occlusion batch.
     */
    @Unique private final int[] terrainTextures = new int[ChunkMesh.MAX_TEXTURES];
    /** Section column of the camera at the last tree update. */
    @Unique private long treeCameraX;
    @Unique private long treeCameraZ;

    @Inject(
        method = "<init>",
        at = @At("TAIL")
    )
    private void doInit(Minecraft var1, Textures var2, CallbackInfo ci) {
        // Remove needless allocs
        this.renderLists = null;
        this.toRender = null;

        for (int i = 0; i < this.renderBuffers.length; i++) {
            this.renderBuffers[i] = new ArrayList<>();
        }

        if (this.occlusionCheck) {
            for (int i = this.occlusionCheckIds.limit() - 1; i >= 0; i--) {
                this.freeQueryIds.add(this.occlusionCheckIds.get(i));
            }
        }
        this.sectionTree = new RenderSectionTree(this::ac$createSection, this::ac$freeSection);
        this.sectionArraysVersion = this.sectionTree.version();
    }

    @Unique
    private Chunk ac$createSection(int x, int y, int z) {
        var viz = new Chunk(this.level, this.renderableTileEntities, x, y, z, 16, -1);
        if (this.occlusionCheck) {
            if (this.freeQueryIds.isEmpty()) {
                throw new IllegalStateException("out of occlusion query ids");
            }
            viz.occlusion_id = this.freeQueryIds.popInt();
        }
        viz.occlusion_querying = false;
        viz.occlusion_visible = true;
        viz.visible = false;
        viz.id = this.nextSectionId++;
        viz.setDirty();
        this.dirtyChunks.add(viz);
        return viz;
    }

    /**
     * Deletes a section the tree freed. A pending rebuild of it is dropped: deleting clears its level,
     * which {@link #selectChunksToRebuild} checks, and builds already started are refused by the reset.
     */
    @Unique
    private void ac$freeSection(Chunk viz) {
        if (this.occlusionCheck) {
            this.freeQueryIds.push(viz.occlusion_id);
        }
        viz.delete();
    }

    /**
     * Allocates and frees sections for the camera's position, if it moved to another section column.
     * Rebuilds {@link #chunks} and {@link #sortedBoxes} if that changed anything, and asks for a sort.
     */
    @Unique
    private void ac$updateSectionTree(Entity camera) {
        long x = Mth.floor(camera.x);
        long z = Mth.floor(camera.z);
        if (x >> 4 == this.treeCameraX && z >> 4 == this.treeCameraZ) {
            return;
        }
        this.treeCameraX = x >> 4;
        this.treeCameraZ = z >> 4;

        long radius = ((ExGameOptions) this.mc.options).ofChunkRenderDistance() * 16L / 2;
        this.sectionTree.update(x, z, radius);
        if (this.sectionTree.version() == this.sectionArraysVersion) {
            return;
        }
        this.sectionArraysVersion = this.sectionTree.version();

        // In tree order, which is about allocation order, so loops over every section read memory
        // roughly in sequence.
        var chunks = new Chunk[this.sectionTree.sectionCount()];
        int[] index = {0};
        this.sectionTree.forEachSection(viz -> chunks[index[0]++] = viz);
        this.chunks = chunks;

        this.sortedBoxes.clear();
        this.sectionTree.collectBoxes(this.sortedBoxes);
        this.boxesNeedSort = true;
    }

    @Overwrite
    public void allChanged() {
        var options = (ExGameOptions) this.mc.options;
        Tile.LEAVES.setFancy(options.isLeavesFancy());

        this.lastViewDistance = this.mc.options.viewDistance;
        this.sectionTree.clear();
        this.chunks = new Chunk[0];
        this.sortedBoxes.clear();
        Arrays.fill(this.visibleSections, 0, this.visibleCount, null);
        this.visibleCount = 0;

        for (Chunk viz : this.dirtyChunks) {
            if (viz != null) {
                viz.dirty = false;
            }
        }
        this.dirtyChunks.clear();

        for (Chunk viz : this.pendingChunks) {
            viz.dirty = false;
        }
        this.pendingChunks.clear();

        this.renderableTileEntities.clear();

        if (this.level == null) {
            return;
        }
        ((ExChunkCache) this.level.chunkSource).resize();
        this.xChunks = options.ofChunkRenderDistance();

        // Makes the next tree update allocate, here or in cull() once there is a camera.
        this.treeCameraX = Long.MIN_VALUE;
        Entity entity = this.mc.cameraEntity;
        if (entity == null) {
            entity = this.mc.player;
        }
        if (entity != null) {
            this.ac$updateSectionTree(entity);
        }

        this.noEntityRenderFrames = 2;
    }

    @Overwrite
    public int render(Mob entity, int renderPass, double deltaTime) {
        var options = (ExGameOptions) this.mc.options;
        if (this.mc.options.viewDistance != this.lastViewDistance) {
            // TODO: don't delete all meshes when only viewdist changes
            this.allChanged();
        }

        this.ac$loadTerrainTextures();
        if (renderPass == 0) {
            this.totalChunks = this.cullTotal;
            this.offscreenChunks = this.cullOffscreen;
            this.occludedChunks = 0;
            this.renderedChunks = 0;
            this.emptyChunks = this.cullEmpty;
        }

        double peX = entity.xOld + (entity.x - entity.xOld) * deltaTime;
        double peY = entity.yOld + (entity.y - entity.yOld) * deltaTime;
        double peZ = entity.zOld + (entity.z - entity.zOld) * deltaTime;
        if (renderPass != 0 || !this.occlusionCheck || !this.mc.options.advancedOpengl || this.mc.options.anaglyph3d) {
            int chunkCount = this.renderChunks(0, this.visibleCount, renderPass, deltaTime);
            return chunkCount;
        }

        int vizStart0 = 0;
        int vizEnd0 = Math.min(20, this.visibleCount);
        this.checkOcclusionQueryResult(vizStart0, vizEnd0, entity.x, entity.y, entity.z);

        for (int vizIndex = vizStart0; vizIndex < vizEnd0; ++vizIndex) {
            this.visibleSections[vizIndex].occlusion_visible = true;
        }

        int queryCount = 0;
        int chunkCount = this.renderChunks(vizStart0, vizEnd0, renderPass, deltaTime);
        int vizEnd = vizEnd0;
        int vizOffset = 0;
        int vizStep = 30;

        int vizLimit = this.xChunks / 2;
        while (vizEnd < this.visibleCount) {
            int vizStart = vizEnd;
            if (vizOffset < vizLimit) {
                ++vizOffset;
            }
            else {
                --vizOffset;
            }

            vizEnd += vizOffset * vizStep;
            if (vizEnd <= vizStart) {
                vizEnd = vizStart + 10;
            }
            vizEnd = Math.min(vizEnd, this.visibleCount);

            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_FOG);
            GL11.glColorMask(false, false, false, false);
            GL11.glDepthMask(false);
            this.checkOcclusionQueryResult(vizStart, vizEnd, entity.x, entity.y, entity.z);
            boolean isOcclusionFancy = options.isOcclusionFancy();

            for (int vizIndex = vizStart; vizIndex < vizEnd; ++vizIndex) {
                Chunk viz = this.visibleSections[vizIndex];
                if (viz.isEmpty()) {
                    viz.visible = false;
                    continue;
                }
                if (!viz.visible) {
                    continue;
                }

                var exViz = (ExClass_66) viz;
                if (isOcclusionFancy && !exViz.isInFrustrumFully()) {
                    viz.occlusion_visible = true;
                    continue;
                }
                if (!viz.visible || viz.occlusion_querying) {
                    continue;
                }

                if (exViz.isVisibleFromPosition()) {
                    double dX = Math.abs(exViz.visibleFromX() - entity.x);
                    double dY = Math.abs(exViz.visibleFromY() - entity.y);
                    double dZ = Math.abs(exViz.visibleFromZ() - entity.z);
                    double len = dX + dY + dZ;
                    if (len < 10.0D + vizIndex / 1000.0D) {
                        viz.occlusion_visible = true;
                        continue;
                    }
                    exViz.isVisibleFromPosition(false);
                }

                double dX = viz.xRender - peX;
                double dY = viz.yRender - peY;
                double dZ = viz.zRender - peZ;

                ARBOcclusionQuery.glBeginQueryARB(GL15.GL_SAMPLES_PASSED, viz.occlusion_id);
                var ts = Tesselator.instance;
                ts.begin();
                exViz.ac$renderQueryBox(ts, dX, dY, dZ);
                ts.end();
                ARBOcclusionQuery.glEndQueryARB(GL15.GL_SAMPLES_PASSED);
                viz.occlusion_querying = true;
                ++queryCount;
            }

            GL11.glColorMask(true, true, true, true);
            GL11.glDepthMask(true);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glEnable(GL11.GL_ALPHA_TEST);
            GL11.glEnable(GL11.GL_FOG);

            chunkCount += this.renderChunks(vizStart, vizEnd, renderPass, deltaTime);
        }
        return chunkCount;
    }

    @Unique
    private void checkOcclusionQueryResult(int vizStart, int vizEnd, double x, double y, double z) {
        var glCaps = GLContext.getCapabilities();
        boolean noWait = glCaps.GL_ARB_query_buffer_object || glCaps.OpenGL44;
        IntBuffer buffer = this.resultBuffer;
        buffer.clear();

        for (int vizIndex = vizStart; vizIndex < vizEnd; ++vizIndex) {
            Chunk viz = this.visibleSections[vizIndex];
            if (!viz.occlusion_querying) {
                continue;
            }

            int queryResult;
            if (noWait) {
                buffer.put(0, -1);
                ARBOcclusionQuery.glGetQueryObjectuivARB(viz.occlusion_id, GL_QUERY_RESULT_NO_WAIT, buffer);
                queryResult = buffer.get(0);
                if (queryResult == -1) {
                    continue;
                }
                viz.occlusion_querying = false;
            }
            else {
                ARBOcclusionQuery.glGetQueryObjectuivARB(viz.occlusion_id, GL15.GL_QUERY_RESULT_AVAILABLE, buffer);
                if (buffer.get(0) == 0) {
                    continue;
                }
                viz.occlusion_querying = false;

                ARBOcclusionQuery.glGetQueryObjectuivARB(viz.occlusion_id, GL15.GL_QUERY_RESULT, buffer);
                queryResult = buffer.get(0);
            }

            boolean wasVisible = viz.occlusion_visible;
            viz.occlusion_visible = queryResult > 0;
            if (wasVisible && viz.occlusion_visible) {
                ((ExClass_66) viz).setVisibleFromPosition(x, y, z, true);
            }
        }
    }

    @Unique
    private void ac$loadTerrainTextures() {
        Textures texMan = this.mc.textures;
        int[] textures = this.terrainTextures;
        textures[0] = texMan.loadTexture("/terrain.png");
        textures[2] = texMan.loadTexture("/terrain2.png");
        textures[3] = texMan.loadTexture("/terrain3.png");
    }

    @Overwrite
    private int renderChunks(int vizStart, int vizEnd, int renderPass, double deltaTime) {
        for (List<ChunkMesh> buffer : this.renderBuffers) {
            buffer.clear();
        }

        for (int vizIndex = vizStart; vizIndex < vizEnd; ++vizIndex) {
            Chunk viz = this.visibleSections[vizIndex];
            if (renderPass == 0) {
                // Total, offscreen and fully empty sections were counted by cull.
                if (viz.empty[renderPass]) {
                    ++this.emptyChunks;
                }
                else if (this.occlusionCheck && !viz.occlusion_visible) {
                    ++this.occludedChunks;
                }
                else {
                    ++this.renderedChunks;
                }
            }

            if (this.occlusionCheck && !viz.occlusion_visible) {
                continue;
            }

            var renderList = ((ExClass_66) viz).getRenderList(renderPass);
            if (renderList == null) {
                continue;
            }

            //noinspection ForLoopReplaceableByForEach
            for (int i = 0; i < renderList.size(); i++) {
                ChunkMesh mesh = renderList.get(i);
                this.renderBuffers[mesh.textureId].add(mesh);
            }
        }

        Mob entity = this.mc.cameraEntity;
        double eprprX = entity.xOld + (entity.x - entity.xOld) * deltaTime;
        double eprprY = entity.yOld + (entity.y - entity.yOld) * deltaTime;
        double eprprZ = entity.zOld + (entity.z - entity.zOld) * deltaTime;

        GL11.glPushMatrix();
        GL11.glTranslated(-eprprX, -eprprY, -eprprZ);

        GLDevice device = ((ExMinecraft) this.mc).getGlDevice();

        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);

        int renderCount = 0;

        int[] textures = this.terrainTextures;

        List<ChunkMesh>[] buffers = this.renderBuffers;
        for (int texId = 0; texId < buffers.length; texId++) {
            List<ChunkMesh> list = buffers[texId];
            if (list.isEmpty()) {
                continue;
            }

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, textures[texId]);

            //noinspection ForLoopReplaceableByForEach
            for (int j = 0; j < list.size(); j++) {
                ChunkMesh mesh = list.get(j);
                mesh.draw(device);
            }
            renderCount += list.size();
        }

        // Need to unbind buffers; unexpecting places may try to read from it.
        device.unbind(GLBufferTarget.ARRAY_BUFFER);
        device.unbind(GLBufferTarget.ELEMENT_BUFFER);

        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);

        GL11.glPopMatrix();

        return renderCount;
    }

    @Overwrite
    public void renderSameAsLast(int var1, double var2) {
        // Do not draw RenderLists
    }


    @Redirect(
        method = "renderSky",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glCallList(I)V",
            remap = false,
            ordinal = 0
        )
    )
    private void configurableSky1(int list) {
        if (!((ExGameOptions) this.mc.options).ofSky()) {
            return;
        }
        // The sky plane is 16 above the camera and reaches 384 out. Beyond its edge the clear
        // colour shows, which is the fog colour, so if the sky's fog ends past the edge the plane
        // stops half-fogged in a hard line above the horizon. Stretch it so that even with
        // eye-plane fog, at up to 60 degrees off the view direction, the edge is fully fogged.
        final float planeExtent = 384.0F;
        float fogEnd = ((ExGameRenderer) this.mc.gameRenderer).ac$getSkyFogEnd();
        float scale = fogEnd == Float.POSITIVE_INFINITY ? 1.0F : Math.max(1.0F, 2.0F * fogEnd / planeExtent);
        GL11.glPushMatrix();
        GL11.glScalef(scale, 1.0F, scale);
        GL11.glCallList(list);
        GL11.glPopMatrix();
    }

    /**
     * The dark disc under the sky. Like modern Minecraft, draw it only while the camera is below
     * the horizon: above it, the background below the horizon is the clear colour, which is the
     * fog colour, so terrain fades into it instead of ending against dark blue.
     */
    @Redirect(
        method = "renderSky",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glCallList(I)V",
            remap = false,
            ordinal = 2
        )
    )
    private void configurableSky2(int list, float partialTick) {
        if (!((ExGameOptions) this.mc.options).ofSky()) {
            return;
        }
        // b1.7.3 has no horizon height; modern Minecraft uses 63 (sea level) for normal worlds.
        final double horizonHeight = 63.0;
        if (this.mc.cameraEntity.getPos(partialTick).y < horizonHeight) {
            GL11.glCallList(list);
        }
    }

    @Redirect(
        method = "renderSky",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glCallList(I)V",
            remap = false,
            ordinal = 1
        )
    )
    private void configurableStars(int list) {
        if (((ExGameOptions) this.mc.options).ofStars()) {
            GL11.glCallList(list);
        }
    }

    @Inject(
        method = "renderClouds",
        at = @At("HEAD"),
        cancellable = true
    )
    private void configurableClouds(float alpha, CallbackInfo ci) {
        if (((ExGameOptions) this.mc.options).isCloudsOff()) {
            ci.cancel();
        }
    }

    @Redirect(
        method = "renderClouds",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/client/Options;fancyGraphics:Z"
        )
    )
    private boolean fancyClouds(Options instance) {
        return ((ExGameOptions) instance).isCloudsFancy();
    }

    @Redirect(
        method = "renderClouds",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/dimension/Dimension;getCloudHeight()F"
        )
    )
    private float redirectCloudHeight(Dimension instance) {
        float height = instance.getCloudHeight();
        height += ((ExGameOptions) this.mc.options).ofCloudsHeight() * 25.0F;
        return height;
    }

    @Overwrite
    public void renderAdvancedClouds(float deltaTime) {
        GL11.glDisable(GL11.GL_CULL_FACE);
        Mob camera = this.mc.cameraEntity;
        double cloudBaseY = camera.yOld + (camera.y - camera.yOld) * deltaTime;
        Tesselator ts = Tesselator.instance;
        int tileWidth = 12;
        int tileHeight = 4;
        double cloudX =
            (camera.xo + (camera.x - camera.xo) * deltaTime + ((double) this.ticks + deltaTime) * 0.03) / tileWidth;
        double cloudZ = (camera.zo + (camera.z - camera.zo) * deltaTime) / tileWidth + 0.33;
        double cloudY = this.level.dimension.getCloudHeight() - cloudBaseY + 0.33;
        cloudY += ((ExGameOptions) this.mc.options).ofCloudsHeight() * 25.0;
        int cloudWrapX = Mth.floor(cloudX / 2048.0);
        int cloudWrapZ = Mth.floor(cloudZ / 2048.0);
        cloudX -= cloudWrapX * 2048;
        cloudZ -= cloudWrapZ * 2048;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, this.textures.loadTexture("/environment/clouds.png"));
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        Vec3 cloudColor = this.level.getCloudColor(deltaTime);
        float red = (float) cloudColor.x;
        float green = (float) cloudColor.y;
        float blue = (float) cloudColor.z;
        if (this.mc.options.anaglyph3d) {
            float r3D = (red * 30.0F + green * 59.0F + blue * 11.0F) / 100.0F;
            float g3D = (red * 30.0F + green * 70.0F) / 100.0F;
            float b3D = (red * 30.0F + blue * 70.0F) / 100.0F;
            red = r3D;
            green = g3D;
            blue = b3D;
        }

        double uvScale = 1 / 256.0;
        double baseU = Mth.floor(cloudX) * uvScale;
        double baseV = Mth.floor(cloudZ) * uvScale;

        double cloudFracX = cloudX - Mth.floor(cloudX);
        double cloudFracZ = cloudZ - Mth.floor(cloudZ);
        int patchWidth = 8;
        int patchBound = 3;
        double xOffset = 0; //1.0 / 1024.0; TODO this offset seemed to make things worse
        GL11.glScaled(tileWidth, 1.0, tileWidth);

        for (int renderPass = 0; renderPass < 2; ++renderPass) {
            if (renderPass == 0) {
                GL11.glColorMask(false, false, false, false);
            }
            else if (this.mc.options.anaglyph3d) {
                if (GameRenderer.currentRenderLayer == 0) {
                    GL11.glColorMask(false, true, true, true);
                }
                else {
                    GL11.glColorMask(true, false, false, true);
                }
            }
            else {
                GL11.glColorMask(true, true, true, true);
            }

            ts.begin();

            double y0 = cloudY + 0.0;
            double y1 = y0 + tileHeight;

            for (int xPatch = -patchBound + 1; xPatch <= patchBound; ++xPatch) {

                double startU = xPatch * patchWidth;
                double x0 = startU - cloudFracX;
                double x1 = x0 + patchWidth;

                double u0 = startU * uvScale + baseU;
                double u1 = (startU + patchWidth) * uvScale + baseU;

                for (int zPatch = -patchBound + 1; zPatch <= patchBound; ++zPatch) {

                    double startV = zPatch * patchWidth;
                    double z0 = startV - cloudFracZ;
                    double z1 = z0 + patchWidth;

                    double v0 = startV * uvScale + baseV;
                    double v1 = (startV + patchWidth) * uvScale + baseV;

                    ts.color(red * 0.9F, green * 0.9F, blue * 0.9F, 0.8F);
                    if (xPatch > -1) {
                        ts.normal(-1.0F, 0.0F, 0.0F);

                        for (int pX = 0; pX < patchWidth; ++pX) {
                            double vX = x0 + pX;
                            double vU = (startU + pX + 0.5) * uvScale + baseU;
                            ts.vertexUV(vX, y0, z1, vU, v1);
                            ts.vertexUV(vX, y1, z1, vU, v1);
                            ts.vertexUV(vX, y1, z0, vU, v0);
                            ts.vertexUV(vX, y0, z0, vU, v0);
                        }
                    }

                    if (xPatch <= 1) {
                        ts.normal(1.0F, 0.0F, 0.0F);

                        for (int pX = 0; pX < patchWidth; ++pX) {
                            double vX = x0 + pX + 1.0 - xOffset;
                            double vU = (startU + pX + 0.5) * uvScale + baseU;
                            ts.vertexUV(vX, y0, z1, vU, v1);
                            ts.vertexUV(vX, y1, z1, vU, v1);
                            ts.vertexUV(vX, y1, z0, vU, v0);
                            ts.vertexUV(vX, y0, z0, vU, v0);
                        }
                    }

                    ts.color(red * 0.8F, green * 0.8F, blue * 0.8F, 0.8F);
                    if (zPatch > -1) {
                        ts.normal(0.0F, 0.0F, -1.0F);

                        for (int pZ = 0; pZ < patchWidth; ++pZ) {
                            double vZ = z0 + pZ;
                            double vV = (startV + pZ + 0.5) * uvScale + baseV;
                            ts.vertexUV(x0, y1, vZ, u0, vV);
                            ts.vertexUV(x1, (y1), vZ, u1, vV);
                            ts.vertexUV(x1, y0, vZ, u1, vV);
                            ts.vertexUV(x0, y0, vZ, u0, vV);
                        }
                    }

                    if (zPatch <= 1) {
                        ts.normal(0.0F, 0.0F, 1.0F);

                        for (int pZ = 0; pZ < patchWidth; ++pZ) {
                            double vZ = z0 + pZ + 1.0 - xOffset;
                            double vV = (startV + pZ + 0.5) * uvScale + baseV;
                            ts.vertexUV(x0, y1, vZ, u0, vV);
                            ts.vertexUV(x1, y1, vZ, u1, vV);
                            ts.vertexUV(x1, y0, vZ, u1, vV);
                            ts.vertexUV(x0, y0, vZ, u0, vV);
                        }
                    }

                    if (y0 > -tileHeight - 1) {
                        ts.color(red * 0.7F, green * 0.7F, blue * 0.7F, 0.8F);
                        ts.normal(0.0F, -1.0F, 0.0F);

                        ts.vertexUV(x0, y0, z1, u0, v1);
                        ts.vertexUV(x1, y0, z1, u1, v1);
                        ts.vertexUV(x1, y0, z0, u1, v0);
                        ts.vertexUV(x0, y0, z0, u0, v0);
                    }

                    if (y0 <= tileHeight + 1) {
                        ts.color(red, green, blue, 0.8F);
                        ts.normal(0.0F, 1.0F, 0.0F);

                        double vY = y1 - xOffset;
                        ts.vertexUV(x0, vY, z1, u0, v1);
                        ts.vertexUV(x1, vY, z1, u1, v1);
                        ts.vertexUV(x1, vY, z0, u1, v0);
                        ts.vertexUV(x0, vY, z0, u0, v0);
                    }
                }
            }

            ts.end();
        }

        GL11.glColor4f(1.0F, 1.0F, 1.0F, 1.0F);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_CULL_FACE);
    }

    @Overwrite
    public boolean updateDirtyChunks(Mob camera, boolean force) {
        var options = (ExGameOptions) this.mc.options;

        // TODO: throttle by time taken to copy world data, not amount
        //       e.g. alloc 12ms of every frame to copying+uploads
        int targetFrameUpdates = 1;
        if (options.ofChunkUpdatesDynamic() && !this.isMoving(camera)) {
            if (((ExMinecraft) this.mc).isCameraActive()) {
                targetFrameUpdates *= 2;
            }
            else {
                targetFrameUpdates *= 3;
            }
        }

        // TODO: build+upload nearby chunks here (yes, on main thread)

        this.requeueFailedBuilds();
        this.pendingChunks.addAll(this.dirtyChunks);
        this.dirtyChunks.clear();
        int freeTasks = MAX_MESH_TASKS - this.meshTasks.get();
        if (freeTasks > 0) {
            this.selectChunksToRebuild(camera, Math.min(freeTasks, 256));
        }

        // Request each section's chunks on its own: one box around sections far apart asks for
        // chunks nothing reads. Chunks shared with other sections are skipped in requestChunk.
        if (this.level.chunkSource instanceof ExChunkCache cache) {
            for (Chunk viz : this.rebuildBuffer) {
                IntRect bounds = getChunkBounds(viz);
                cache.ac$requestChunks(bounds.x >> 4, bounds.y >> 4, bounds.right() >> 4, bounds.bot() >> 4, false);
            }
        }

        for (Chunk viz : this.rebuildBuffer) {
            if (!viz.dirty || viz.level == null) {
                continue;
            }
            if (((ExClass_66) viz).ac$buildIfAir()) {
                continue;
            }
            // TODO: only read when all chunks are loaded (re-add viz to dirtyChunks if not ready)
            ChunkBuilder threadBuilder = this.rentChunkBuilder();
            int build = ((ExClass_66) viz).ac$startBuild();
            // Cleared before the read, not after: the read loads chunks, which decorates and relights
            // them, and a change made meanwhile must queue this section again.
            viz.dirty = false;
            try {
                ((ExClass_66) viz).ac$readWorldData(threadBuilder);
            }
            catch (RuntimeException | Error e) {
                // The read began the builder's tesselators and took no slot. Hand the build back through the
                // retry queue, which rebuilds it a limited number of times unless it is dirty again already.
                this.discardFailedBuilder(threadBuilder, e);
                this.failedBuilds.add(new FailedChunkBuild(viz, build));
                throw e;
            }

            this.meshTasks.incrementAndGet();
            ACMod.CHUNK_MESH_EXECUTOR.submit(() -> {
                try {
                    ((ExClass_66) viz).ac$generateMesh(threadBuilder);
                }
                catch (RuntimeException | Error e) {
                    // Nothing reads this task's Future, so log the failure here.
                    ACMod.LOGGER.error("Failed to build mesh for chunk at {} {} {}", viz.x, viz.y, viz.z, e);
                    this.discardFailedBuilder(threadBuilder, e);
                    this.meshTasks.decrementAndGet();
                    this.failedBuilds.add(new FailedChunkBuild(viz, build));
                    throw e;
                }
                this.completionList.add(new ChunkBuilderEntry(threadBuilder, viz, build));
            });
        }
        this.rebuildBuffer.clear();

        this.uploadPendingChunks(camera, force);
        return true;
    }

    /** Bits of a rebuild key that hold the chunk's index in {@link #pendingChunks}. */
    @Unique private static final int REBUILD_INDEX_BITS = 24;
    /** Distances squared are clamped below this, leaving room for the invisible bit above them. */
    @Unique private static final long REBUILD_MAX_DIST_SQR = (1L << 37) - 1;

    /**
     * Moves the {@code limit} best chunks of {@link #pendingChunks} into {@link #rebuildBuffer}, best first:
     * visible and empty chunks before invisible ones, then nearest to the camera, using the current camera position.
     */
    @Unique
    private void selectChunksToRebuild(Mob camera, int limit) {
        ArrayList<Chunk> pending = this.pendingChunks;
        if (pending.size() >= 1 << REBUILD_INDEX_BITS) {
            throw new IllegalStateException("too many pending chunks: " + pending.size());
        }

        // Drop sections the tree freed (deleting clears their level); building them would be wasted.
        pending.removeIf(viz -> viz.level == null);

        LongHeapPriorityQueue heap = this.rebuildHeap;
        heap.clear();
        for (int i = 0; i < pending.size(); i++) {
            Chunk viz = pending.get(i);
            double dx = camera.x - viz.xm;
            double dy = camera.y - viz.ym;
            double dz = camera.z - viz.zm;
            long priority = Math.min((long) (dx * dx + dy * dy + dz * dz), REBUILD_MAX_DIST_SQR);
            // cull() skips empty chunks, so their visible flag may be out of date.
            if (!viz.visible && !viz.isEmpty()) {
                priority |= REBUILD_MAX_DIST_SQR + 1;
            }
            long key = (priority << REBUILD_INDEX_BITS) | i;

            if (heap.size() < limit) {
                heap.enqueue(key);
            }
            else if (key < heap.firstLong()) {
                heap.dequeueLong();
                heap.enqueue(key);
            }
        }

        // The heap yields the worst key first, so fill both arrays from the back.
        int count = heap.size();
        var picked = new Chunk[count];
        var pickedIndices = new int[count];
        for (int n = count - 1; n >= 0; n--) {
            int index = (int) (heap.dequeueLong() & ((1L << REBUILD_INDEX_BITS) - 1));
            picked[n] = pending.get(index);
            pickedIndices[n] = index;
        }
        Collections.addAll(this.rebuildBuffer, picked);

        // Swap-remove from the highest index down, so each swap moves a chunk that stays pending.
        IntArrays.quickSort(pickedIndices);
        for (int n = count - 1; n >= 0; n--) {
            int index = pickedIndices[n];
            Chunk last = pending.removeLast();
            if (index < pending.size()) {
                pending.set(index, last);
            }
        }
    }

    @Unique
    private ChunkBuilder rentChunkBuilder() {
        ChunkBuilder b = this.builderPool.poll();
        if (b == null) {
            b = new ChunkBuilder();
        }
        return b;
    }

    /**
     * Marks the chunks whose build threw dirty again, so they are rebuilt, unless a newer build or a
     * block change already took over (see {@link ExClass_66#ac$retryFailedBuild}).
     */
    @Unique
    private void requeueFailedBuilds() {
        FailedChunkBuild failed;
        while ((failed = this.failedBuilds.poll()) != null) {
            var viz = failed.chunk();
            if (((ExClass_66) viz).ac$retryFailedBuild(failed.build()) && !viz.dirty) {
                viz.setDirty();
                this.dirtyChunks.add(viz);
            }
        }
    }

    /** Time per frame spent uploading finished meshes, unless forced; the rest wait for the next frame. */
    @Unique private static final long UPLOAD_BUDGET_NANOS = 4_000_000L;

    @Unique
    private void uploadPendingChunks(Mob camera, boolean force) {
        long deadline = System.nanoTime() + UPLOAD_BUDGET_NANOS;
        while (force || System.nanoTime() - deadline < 0) {
            ChunkBuilderEntry entry = this.completionList.poll();
            if (entry == null) {
                break;
            }
            var chunk = (ExClass_66) entry.chunk();
            ChunkBuilder builder = entry.builder();
            try {
                if (chunk.ac$acceptBuild(entry.build())) {
                    chunk.ac$submitMesh(builder);
                }
                else {
                    // A newer build was already submitted, or the chunk was moved or deleted while this one
                    // was built. Its GL buffers would show stale terrain, or (for a deleted chunk) never be freed.
                    builder.discard();
                }
            }
            catch (RuntimeException | Error e) {
                // The submit or discard stopped halfway: return what the builder still holds, free its slot and
                // let the failure go on. Entries not yet polled stay in the list for the next frame.
                this.discardFailedBuilder(builder, e);
                this.meshTasks.decrementAndGet();
                throw e;
            }
            this.builderPool.add(builder);
            this.meshTasks.decrementAndGet();
        }
    }

    /**
     * Returns the blocks of a builder whose build failed. The builder must not be pooled: its renderers may
     * hold state of the block that threw, such as a fixed texture. A failure of the discard itself is added
     * to {@code failure} as suppressed.
     */
    @Unique
    private void discardFailedBuilder(ChunkBuilder builder, Throwable failure) {
        try {
            builder.discard();
        }
        catch (RuntimeException | Error discardError) {
            failure.addSuppressed(discardError);
        }
    }

    @Unique
    private static IntRect getChunkBounds(Chunk chunk) {
        var pos = new Coord(chunk.x, chunk.y, chunk.z);
        var size = new Coord(chunk.xs, chunk.ys, chunk.zs);
        var pad = new Coord(2);
        var origin = pos.sub(pad);
        var end = size.add(pad);
        return new IntRect(origin.x, origin.z, end.x, end.z);
    }

    @Unique
    private boolean isMoving(Mob entity) {
        boolean moving = this.isMovingNow(entity);
        if (moving) {
            this.lastMovedTime = System.currentTimeMillis();
            return true;
        }
        return System.currentTimeMillis() - this.lastMovedTime < 2000L;
    }

    @Unique
    private boolean isMovingNow(Mob entity) {
        double threshold = 0.001D;
        if (entity.jumping) {
            return true;
        }
        if (entity.isSneaking()) {
            return true;
        }
        if (entity.oAttackAnim > threshold) {
            return true;
        }
        if (this.mc.mouseHandler.xd != 0) {
            return true;
        }
        if (this.mc.mouseHandler.yd != 0) {
            return true;
        }
        if (Math.abs(entity.x - entity.xo) > threshold) {
            return true;
        }
        if (Math.abs(entity.y - entity.yo) > threshold) {
            return true;
        }
        return Math.abs(entity.z - entity.zo) > threshold;
    }

    @Unique
    private boolean isActingNow() {
        if (Mouse.isButtonDown(0)) {
            return true;
        }
        return Mouse.isButtonDown(1);
    }

    @Inject(
        method = "skyColorChanged",
        at = @At("HEAD"),
        cancellable = true
    )
    public void cancelOnNull(CallbackInfo ci) {
        if (this.chunks == null) {
            ci.cancel();
        }
    }

    @Override
    public void setAllRenderersVisible() {
        if (this.chunks != null) {
            for (Chunk class66 : this.chunks) {
                class66.occlusion_visible = true;
            }
        }
    }

    @Override
    public int renderAllSortedRenderers(int var1, double var2) {
        this.ac$loadTerrainTextures();
        return this.renderChunks(0, this.visibleCount, var1, var2);
    }

    /**
     * @author TechPizza
     * @reason sections live in {@link #sectionTree}, not a wrap-around grid; sections that aren't
     * allocated are skipped, since they start dirty when allocated
     */
    @Overwrite
    public void setDirty(int x0, int y0, int z0, int x1, int y1, int z1) {
        // Section coordinates, as longs so that turning them back into blocks can't overflow.
        long sx1 = x1 >> 4;
        long sy1 = y1 >> 4;
        long sz1 = z1 >> 4;
        for (long sx = x0 >> 4; sx <= sx1; sx++) {
            for (long sy = y0 >> 4; sy <= sy1; sy++) {
                for (long sz = z0 >> 4; sz <= sz1; sz++) {
                    Chunk viz = this.sectionTree.get(sx * 16, sy * 16, sz * 16);
                    if (viz != null && !viz.dirty) {
                        this.dirtyChunks.add(viz);
                        viz.setDirty();
                    }
                }
            }
        }
    }

    @Override
    public void updateAllTheRenderers() {
        if (this.chunks == null) {
            return;
        }
        for (Chunk item : this.chunks) {
            if (!item.dirty) {
                this.dirtyChunks.add(item);
            }
            item.setDirty();
        }
    }

    /**
     * @author TechPizza
     * @reason fog-based culling
     */
    @Overwrite
    public void cull(Culler culler, float a) {
        // Sections deeper than the fog end would draw only fog. Eye depth is never more than the
        // radial distance, so this holds for both fast (eye-plane) and fancy (radial) fog.
        // Fully fogged terrain hid the sky's dark disc, so culling right at the fog end showed a
        // hard edge from high up; 1.2 was picked in game for that (1.5 showed a wide band of
        // fog-coloured terrain against the disc). Above the horizon the disc is no longer
        // drawn (configurableSky2), so a smaller factor may do now.
        float fogCullFactor = 1.2f;
        float fogEnd = ((ExGameRenderer) this.mc.gameRenderer).ac$getTerrainFogEnd();
        float fogCullDepth = fogEnd * fogCullFactor;
        var fogView = (culler instanceof ExCameraView view && fogEnd != Float.POSITIVE_INFINITY) ? view : null;
        // Without the 3-way test (another Culler), every box is partial and each section is tested.
        var view = culler instanceof ExCameraView v ? v : null;

        Entity camera = this.mc.cameraEntity;
        if (camera != null) {
            this.ac$updateSectionTree(camera);
            this.ac$sortBoxes(camera);
        }

        final int regionSize = RenderSectionTree.REGION_BLOCKS;
        final int height = RenderSectionTree.HEIGHT_BLOCKS;
        for (RenderSectionTree.Region region : this.sectionTree.regions()) {
            long x = region.x;
            long z = region.z;
            int state = view != null ? view.classifyBox(x, 0, z, x + regionSize, height, z + regionSize) : ExFrustum.PARTIAL;
            if (state != ExFrustum.OUTSIDE && fogView != null && fogView.isBoxBeyondDepth(x, 0, z, x + regionSize, height, z + regionSize, fogCullDepth)) {
                state = ExFrustum.OUTSIDE;
            }
            region.cullState = state;
        }

        boolean fancy = ((ExGameOptions) this.mc.options).isOcclusionFancy();
        Arrays.fill(this.visibleSections, 0, this.visibleCount, null);
        int visibleCount = 0;
        int offscreen = 0;
        int empty = 0;
        final int boxSize = RenderSectionTree.BOX_BLOCKS;
        for (RenderSectionTree.Box box : this.sortedBoxes) {
            long x = box.x;
            long y = box.y;
            long z = box.z;
            int state = box.region.cullState;
            if (state == ExFrustum.PARTIAL && view != null) {
                state = view.classifyBox(x, y, z, x + boxSize, y + boxSize, z + boxSize);
            }
            if (state != ExFrustum.OUTSIDE && fogView != null && fogView.isBoxBeyondDepth(x, y, z, x + boxSize, y + boxSize, z + boxSize, fogCullDepth)) {
                state = ExFrustum.OUTSIDE;
            }

            if (state == ExFrustum.OUTSIDE) {
                offscreen += box.sections.length;
                if (box.inView) {
                    // Cleared once as the box leaves, so culled boxes cost nothing per section after.
                    // A section coming back into view draws until a new query finds it occluded.
                    box.inView = false;
                    for (Chunk viz : box.sections) {
                        viz.visible = false;
                        viz.occlusion_querying = false;
                        viz.occlusion_visible = true;
                        ((ExClass_66) viz).ac$setInFrustumFully(false);
                    }
                }
                continue;
            }
            box.inView = true;
            // Sections of a box wholly within the fog depth can't be beyond it.
            var sectionFogView = fogView != null && !fogView.isBoxWithinDepth(x, y, z, x + boxSize, y + boxSize, z + boxSize, fogCullDepth) ? fogView : null;

            if (box.sortEpoch != this.sortEpoch) {
                box.sortEpoch = this.sortEpoch;
                if (box.sortedSections == null) {
                    box.sortedSections = box.sections.clone();
                }
                if (camera != null) {
                    Arrays.sort(box.sortedSections, new DistanceChunkSorter(camera));
                }
                box.skipMaskStale = true;
            }

            // Empty sections are skipped without touching them, by the box's mask. A dirty empty
            // section is still culled: its visibility sets its rebuild priority.
            Chunk[] sections = box.sortedSections;
            if (box.skipMaskStale) {
                box.skipMaskStale = false;
                long mask = 0;
                for (int i = 0; i < sections.length; i++) {
                    if (sections[i].isEmpty() && !sections[i].dirty) {
                        mask |= 1L << i;
                    }
                }
                box.skipMask = mask;
            }
            long skip = box.skipMask;
            empty += Long.bitCount(skip);
            for (int i = 0; i < sections.length; i++) {
                if ((skip & (1L << i)) != 0) {
                    continue;
                }
                Chunk viz = sections[i];
                if (state == ExFrustum.INSIDE) {
                    viz.visible = true;
                    ((ExClass_66) viz).ac$setInFrustumFully(fancy);
                }
                else {
                    viz.cull(culler);
                }
                if (viz.visible && sectionFogView != null && sectionFogView.isBoundingBoxBeyondDepth(viz.bb, fogCullDepth)) {
                    viz.visible = false;
                }
                if (!viz.visible) {
                    ++offscreen;
                    continue;
                }
                if (viz.isEmpty()) {
                    ++empty;
                    continue;
                }
                if (visibleCount == this.visibleSections.length) {
                    this.visibleSections = Arrays.copyOf(this.visibleSections, Math.max(256, visibleCount * 2));
                }
                this.visibleSections[visibleCount++] = viz;
            }
        }
        this.visibleCount = visibleCount;
        this.cullTotal = this.sectionTree.sectionCount();
        this.cullOffscreen = offscreen;
        this.cullEmpty = empty;
    }

    /**
     * Sorts the boxes by distance from the camera when the tree changed or the camera moved more than
     * {@link #CHUNK_SORT_THRESHOLD} (squared) since the last sort. Each box sorts its own sections the
     * next time it is in view.
     */
    @Unique
    private void ac$sortBoxes(Entity camera) {
        double dx = camera.x - this.xOld;
        double dy = camera.y - this.yOld;
        double dz = camera.z - this.zOld;
        if (!this.boxesNeedSort && dx * dx + dy * dy + dz * dz <= CHUNK_SORT_THRESHOLD) {
            return;
        }
        this.boxesNeedSort = false;
        this.xOld = camera.x;
        this.yOld = camera.y;
        this.zOld = camera.z;
        this.sortEpoch++;

        long x = Mth.floor(camera.x);
        long y = Mth.floor(camera.y);
        long z = Mth.floor(camera.z);
        this.sortedBoxes.sort((a, b) -> Long.compare(a.centreDistanceSqr(x, y, z), b.centreDistanceSqr(x, y, z)));
    }

    @Overwrite
    public void renderEntities(Vec3 cameraPos, Culler culler, float partialTick) {
        if (this.noEntityRenderFrames > 0) {
            --this.noEntityRenderFrames;
            return;
        }
        Minecraft mc = this.mc;
        Mob camera = mc.cameraEntity;
        Level level = this.level;

        TileEntityRenderDispatcher.instance.prepare(level, this.textures, mc.font, camera, partialTick);
        EntityRenderDispatcher.INSTANCE.prepare(level, this.textures, mc.font, camera, mc.options, partialTick);
        this.totalEntities = 0;
        this.renderedEntities = 0;
        this.culledEntities = 0;

        EntityRenderDispatcher.xOff = camera.xOld + (camera.x - camera.xOld) * partialTick;
        EntityRenderDispatcher.yOff = camera.yOld + (camera.y - camera.yOld) * partialTick;
        EntityRenderDispatcher.zOff = camera.zOld + (camera.z - camera.zOld) * partialTick;
        TileEntityRenderDispatcher.xOff = camera.xOld + (camera.x - camera.xOld) * partialTick;
        TileEntityRenderDispatcher.yOff = camera.yOld + (camera.y - camera.yOld) * partialTick;
        TileEntityRenderDispatcher.zOff = camera.zOld + (camera.z - camera.zOld) * partialTick;

        this.renderScriptModels(partialTick);

        var allEntities = (List<Entity>) level.getAllEntities();
        this.totalEntities = allEntities.size();

        for (Entity entity : (List<Entity>) level.globalEntities) {
            ++this.renderedEntities;
            if (entity.shouldRender(cameraPos)) {
                EntityRenderDispatcher.INSTANCE.render(entity, partialTick);
            }
        }

        var exMc = (ExMinecraft) mc;
        boolean cameraPaused = (exMc.isCameraActive() && exMc.isCameraPause());

        for (Entity entity : allEntities) {
            if (!entity.shouldRender(cameraPos)) {
                continue;
            }
            if (!entity.noCulling && !culler.isVisible(entity.bb)) {
                continue;
            }
            if (entity == camera && !this.mc.options.thirdPersonView && !camera.isSleeping()) {
                continue;
            }
            int eX = (int) Math.floor(entity.x);
            int eY = MathF.clamp((int) Math.floor(entity.y), 0, 127);
            int eZ = (int) Math.floor(entity.z);
            if (!level.hasChunkAt(eX, eY, eZ)) {
                continue;
            }

            float tickTime = partialTick;
            if (cameraPaused || (AC_DebugMode.active && !(entity instanceof Player)) ||
                ((ExEntity) entity).getStunned() > 0) {
                tickTime = 1.0F;
            }
            EntityRenderDispatcher.INSTANCE.render(entity, tickTime);
            ++this.renderedEntities;
        }

        for (TileEntity entity : (List<TileEntity>) this.renderableTileEntities) {
            TileEntityRenderDispatcher.instance.render(entity, partialTick);
        }
    }

    @Unique
    private void renderScriptModels(float partialTick) {
        var transform = GLUtil.getModelViewMatrix(new Matrix4f());
        transform.translate(
            (float) -EntityRenderDispatcher.xOff,
            (float) -EntityRenderDispatcher.yOff,
            (float) -EntityRenderDispatcher.zOff
        );

        GL11.glPushMatrix();
        ScriptModelBase.renderAll(partialTick, transform);
        GL11.glPopMatrix();
    }

    /* TODO: Optifine messes with this. Figure out where to put it?
    @Inject(method = "method_1548", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/render/WorldEventRenderer;field_1808:[Lnet/minecraft/class_66;",
            shift = At.Shift.BEFORE,
            ordinal = 8))
    private void checkFarPlane(
            LivingEntity var1,
            int var2,
            double var3,
            CallbackInfoReturnable<Integer> cir,
            @Local(name = "var25") int var25) {

        if (this.field_1808[var25].field_252) {
            float var37 = ((ExGameRenderer) this.client.gameRenderer).getFarPlane() * 1.25F;
            this.field_1808[var25].field_252 = this.field_1808[var25].method_299(var1) > var37;
        }
    }
    */

    @ModifyExpressionValue(
        method = "renderClouds",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/entity/Mob;yOld:D",
            ordinal = 0
        )
    )
    private double changeCameraY(
        double value, @Local(
            ordinal = 0,
            argsOnly = true
        ) float var1
    ) {
        var exClient = (ExMinecraft) this.mc;
        if (exClient.isCameraActive()) {
            AC_CutsceneCameraPoint point = exClient.getCutsceneCamera().getCurrentPoint(var1);
            return point.posY;
        }
        return value;
    }

    @ModifyExpressionValue(
        method = "renderClouds",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/entity/Mob;xo:D",
            ordinal = 0
        )
    )
    private double changeCameraX(
        double value, @Local(
            ordinal = 0,
            argsOnly = true
        ) float var1
    ) {
        var exClient = (ExMinecraft) this.mc;
        if (exClient.isCameraActive()) {
            AC_CutsceneCameraPoint point = exClient.getCutsceneCamera().getCurrentPoint(var1);
            return (double) point.posX + (double) (((float) this.ticks + var1) * 0.03F);
        }
        return value;
    }

    @ModifyExpressionValue(
        method = "renderClouds",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/entity/Mob;xo:D",
            ordinal = 0
        )
    )
    private double changeCameraZ(
        double value, @Local(
            ordinal = 0,
            argsOnly = true
        ) float var1
    ) {
        var exClient = (ExMinecraft) this.mc;
        if (exClient.isCameraActive()) {
            AC_CutsceneCameraPoint point = exClient.getCutsceneCamera().getCurrentPoint(var1);
            return point.posZ;
        }
        return value;
    }

    @Override
    public void drawCursorSelection(Mob entity, ItemInstance stack, float deltaTime) {
        if (!AC_ItemCursor.bothSet) {
            return;
        }
        if (stack == null || stack.id < AC_Items.cursor.id || stack.id > AC_Items.cursor.id + 20) {
            return;
        }

        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(1.0F, 0.6F, 0.0F, 0.4F);
        GL11.glLineWidth(3.0F);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        BlockPos c0 = AC_ItemCursor.one().min(AC_ItemCursor.two());
        BlockPos c1 = AC_ItemCursor.one().max(AC_ItemCursor.two());
        int x1 = c0.x();
        int y1 = c0.y();
        int z1 = c0.z();
        int x2 = c1.x() + 1;
        int y2 = c1.y() + 1;
        int z2 = c1.z() + 1;
        double dX = entity.xOld + (entity.x - entity.xOld) * (double) deltaTime;
        double dY = entity.yOld + (entity.y - entity.yOld) * (double) deltaTime;
        double dZ = entity.zOld + (entity.z - entity.zOld) * (double) deltaTime;
        Tesselator ts = Tesselator.instance;

        double pX1 = (double) x1 - dX;
        double pX2 = (double) x2 - dX;
        double pY1 = (double) y1 - dY;
        double pY2 = (double) y2 - dY;
        double pZ1 = (double) z1 - dZ;
        double pZ2 = (double) z2 - dZ;

        ts.begin(GL11.GL_LINE_STRIP);

        for (int x = x1; x <= x2; ++x) {
            double pX = (double) x - dX;
            ts.vertex(pX, pY1, pZ1);
            ts.vertex(pX, pY2, pZ1);
            ts.vertex(pX, pY2, pZ2);
            ts.vertex(pX, pY1, pZ2);
            ts.vertex(pX, pY1, pZ1);
        }

        for (int y = y1; y <= y2; ++y) {
            double pY = (double) y - dY;
            ts.vertex(pX1, pY, pZ1);
            ts.vertex(pX2, pY, pZ1);
            ts.vertex(pX2, pY, pZ2);
            ts.vertex(pX1, pY, pZ2);
            ts.vertex(pX1, pY, pZ1);
        }

        for (int z = z1; z <= z2; ++z) {
            double pZ = (double) z - dZ;
            ts.vertex(pX1, pY1, pZ);
            ts.vertex(pX2, pY1, pZ);
            ts.vertex(pX2, pY2, pZ);
            ts.vertex(pX1, pY2, pZ);
            ts.vertex(pX1, pY1, pZ);
        }

        ts.end();

        GL11.glLineWidth(1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
    }

    @Override
    public void drawEntityPath(Entity entity, Mob viewEntity, float deltaTime) {
        if (!(entity instanceof IEntityPather pather)) {
            return;
        }

        Path path = pather.getCurrentPath();
        if (path == null) {
            return;
        }

        double vX = viewEntity.xOld + (viewEntity.x - viewEntity.xOld) * (double) deltaTime;
        double vY = viewEntity.yOld + (viewEntity.y - viewEntity.yOld) * (double) deltaTime;
        double vZ = viewEntity.zOld + (viewEntity.z - viewEntity.zOld) * (double) deltaTime;
        Tesselator ts = Tesselator.instance;
        ts.begin(GL11.GL_LINE_STRIP);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        if (entity instanceof PathfinderMob mob && mob.getTarget() != null) {
            GL11.glColor4f(1.0F, 0.0F, 0.0F, 0.4F);
        }
        else {
            GL11.glColor4f(1.0F, 1.0F, 0.0F, 0.4F);
        }

        GL11.glLineWidth(5.0F);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        ts.vertex(entity.x - vX, entity.y - vY, entity.z - vZ);

        for (int i = path.pos; i < path.length; ++i) {
            Node node = path.nodes[i];
            ts.vertex((double) node.x - vX + 0.5D, (double) node.y - vY + 0.5D, (double) node.z - vZ + 0.5D);
        }

        ts.end();
        GL11.glLineWidth(1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
    }

    @Override
    public void drawEntityFOV(Mob entity, Mob viewEntity, float deltaTime) {
        if (entity == viewEntity) {
            return;
        }

        double dX = viewEntity.xOld + (viewEntity.x - viewEntity.xOld) * (double) deltaTime;
        double dY = viewEntity.yOld + (viewEntity.y - viewEntity.yOld) * (double) deltaTime;
        double dZ = viewEntity.zOld + (viewEntity.z - viewEntity.zOld) * (double) deltaTime;
        Tesselator ts = Tesselator.instance;
        ts.begin(GL11.GL_LINE_STRIP);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        if (((ExMob) entity).getExtraFov() > 0.0F) {
            GL11.glColor4f(1.0F, 0.5F, 0.0F, 0.4F);
        }
        else {
            GL11.glColor4f(0.0F, 1.0F, 0.0F, 0.4F);
        }

        GL11.glLineWidth(5.0F);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        float fov = Math.min(((ExMob) entity).getFov() / 2.0F + ((ExMob) entity).getExtraFov(), 180.0F);
        double rX = 5.0D * Math.sin(-Math.PI * (double) (entity.yRot - fov) / 180.0D) + entity.x;
        double rZ = 5.0D * Math.cos(-Math.PI * (double) (entity.yRot - fov) / 180.0D) + entity.z;
        double rdY = entity.y - dY + (double) entity.getHeadHeight();
        ts.vertex(rX - dX, rdY, rZ - dZ);
        ts.vertex(entity.x - dX, rdY, entity.z - dZ);
        rX = 5.0D * Math.sin(-Math.PI * (double) (entity.yRot + fov) / 180.0D) + entity.x;
        rZ = 5.0D * Math.cos(-Math.PI * (double) (entity.yRot + fov) / 180.0D) + entity.z;
        ts.vertex(rX - dX, rdY, rZ - dZ);
        ts.end();
        GL11.glLineWidth(1.0F);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_BLEND);
    }

    @Overwrite
    public void spawnParticle(String type, double x, double y, double z, double vX, double vY, double vZ) {
        this.spawnParticleR(type, x, y, z, vX, vY, vZ);
    }

    @Override
    public Particle spawnParticleR(String name, double x, double y, double z, double vX, double vY, double vZ) {
        if (this.mc == null) {
            return null;
        }
        ParticleEngine particleEngine = this.mc.particleEngine;
        if (particleEngine == null) {
            return null;
        }
        Mob camera = this.mc.cameraEntity;
        if (camera == null) {
            return null;
        }

        double dX = camera.x - x;
        double dY = camera.y - y;
        double dZ = camera.z - z;
        double dMax = 16384.0D;
        if (dX * dX + dY * dY + dZ * dZ > dMax * dMax) {
            return null;
        }
        Particle particle = switch (name) {
            case "bubble" -> new BubbleParticle(this.level, x, y, z, vX, vY, vZ);
            case "smoke" -> new SmokeParticle(this.level, x, y, z, vX, vY, vZ);
            case "note" -> new NoteParticle(this.level, x, y, z, vX, vY, vZ);
            case "portal" -> new PortalParticle(this.level, x, y, z, vX, vY, vZ);
            case "explode" -> new ExplosionParticle(this.level, x, y, z, vX, vY, vZ);
            case "flame" -> new FlameParticle(this.level, x, y, z, vX, vY, vZ);
            case "lava" -> new LavaParticle(this.level, x, y, z);
            case "footstep" -> new FootprintParticle(this.textures, this.level, x, y, z);
            case "splash" -> new SplashParticle(this.level, x, y, z, vX, vY, vZ);
            case "largesmoke" -> new SmokeParticle(this.level, x, y, z, vX, vY, vZ, 2.5F);
            case "reddust" -> new RedDustParticle(this.level, x, y, z, (float) vX, (float) vY, (float) vZ);
            case "snowballpoof" -> new BreakingItemParticle(this.level, x, y, z, Item.SNOWBALL);
            case "snowshovel" -> new SnowShovelParticle(this.level, x, y, z, vX, vY, vZ);
            case "slime" -> new BreakingItemParticle(this.level, x, y, z, Item.SLIMEBALL);
            case "heart" -> new HeartParticle(this.level, x, y, z, vX, vY, vZ);
            case "ac_particle" -> new AC_Particle(this.level, x, y, z, vX, vY, vZ);
            default -> null;
        };

        if (particle != null) {
            particleEngine.add(particle);
        }

        return particle;
    }

    public void resetAll() {
        this.doReset(false);
    }

    public void resetForDeath() {
        this.doReset(true);
    }

    private void doReset(boolean var1) {
        AC_DebugMode.triggerResetActive = true;

        // TODO: iterate actual loaded chunks from level, not visuals from renderer
        for (Chunk item : this.chunks) {
            int x = item.x;
            int y = item.y;
            int z = item.z;
            if (!this.level.hasChunkAt(x, y, z)) {
                continue;
            }

            LevelChunk chunk = this.level.getChunkAt(x, z);
            for (int bX = 0; bX < 16; ++bX) {
                for (int bZ = 0; bZ < 16; ++bZ) {
                    for (int bY = 0; bY < 16; ++bY) {
                        int bId = chunk.getTile(bX, y + bY, bZ);
                        if (bId <= 0) {
                            continue;
                        }
                        ((ExBlock) Tile.tiles[bId]).reset(this.level, x + bX, y + bY, z + bZ, var1);
                    }
                }
            }
        }

        AC_DebugMode.triggerResetActive = false;
    }
}
