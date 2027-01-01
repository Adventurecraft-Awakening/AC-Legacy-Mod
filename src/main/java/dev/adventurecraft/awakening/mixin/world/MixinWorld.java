package dev.adventurecraft.awakening.mixin.world;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.adventurecraft.awakening.ACMainThread;
import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.client.render.AC_TextureBinder;
import dev.adventurecraft.awakening.common.*;
import dev.adventurecraft.awakening.extension.block.ExBlock;
import dev.adventurecraft.awakening.extension.block.ExLadderBlock;
import dev.adventurecraft.awakening.extension.client.ExMinecraft;
import dev.adventurecraft.awakening.extension.client.ExTextureManager;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import dev.adventurecraft.awakening.extension.client.options.ExGameOptions;
import dev.adventurecraft.awakening.extension.client.render.block.ExFoliageColor;
import dev.adventurecraft.awakening.extension.client.render.block.ExGrassColor;
import dev.adventurecraft.awakening.extension.client.resource.language.ExTranslationStorage;
import dev.adventurecraft.awakening.extension.client.sound.ExSoundHelper;
import dev.adventurecraft.awakening.extension.entity.ExBlockEntity;
import dev.adventurecraft.awakening.extension.entity.ExEntity;
import dev.adventurecraft.awakening.extension.world.ExWorld;
import dev.adventurecraft.awakening.extension.world.ExWorldProperties;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunk;
import dev.adventurecraft.awakening.extension.world.chunk.ExChunkCache;
import dev.adventurecraft.awakening.image.ImageBuffer;
import dev.adventurecraft.awakening.image.ImageFormat;
import dev.adventurecraft.awakening.image.ImageLoadOptions;
import dev.adventurecraft.awakening.image.ImageLoader;
import dev.adventurecraft.awakening.item.AC_ItemCustom;
import dev.adventurecraft.awakening.script.EntityDescriptions;
import dev.adventurecraft.awakening.script.ScopeTag;
import dev.adventurecraft.awakening.script.Script;
import dev.adventurecraft.awakening.script.ScriptModel;
import dev.adventurecraft.awakening.tile.AC_Blocks;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityNpcPath;
import dev.adventurecraft.awakening.util.*;
import dev.adventurecraft.awakening.world.AC_LevelSource;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockShapes;
import net.minecraft.client.renderer.ptexture.*;
import net.minecraft.locale.I18n;
import net.minecraft.util.Mth;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.global.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.chunk.ChunkCache;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.storage.ChunkStorage;
import net.minecraft.world.level.dimension.Dimension;
import net.minecraft.world.level.material.Material;
import net.minecraft.world.level.storage.DimensionDataStorage;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.LevelIO;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.McRegionLevelStorageSource;
import net.minecraft.world.level.tile.LiquidTile;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.level.tile.entity.TileEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.NotImplementedException;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.Scriptable;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Slice;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Mixin(Level.class)
public abstract class MixinWorld implements ExWorld, LevelSource, Closeable {

    @Unique private static final int MAX_LIGHT = 15;

    @Shadow static int maxLoop;

    @Shadow public boolean instaTick;
    @Shadow public LevelData levelData;
    @Shadow public int difficulty;
    @Shadow public DimensionDataStorage dataStorage;
    @Shadow @Final @Mutable public Dimension dimension;
    @Shadow public Random random;
    @Shadow public ChunkSource chunkSource;
    @Shadow @Final @Mutable protected LevelIO levelIo;
    @Shadow public int skyDarken;
    @Shadow private ArrayList<AABB> boxes;
    @Shadow private Set<TickNextTickData> tickNextTickSet;
    @Shadow protected List<LevelListener> listeners;
    @Shadow public int saveInterval;
    @Shadow protected float oRainLevel;
    @Shadow protected float rainLevel;
    @Shadow protected float oThunderLevel;
    @Shadow protected float thunderLevel;
    @Shadow public List<Player> players;
    @Shadow public boolean isClientSide;
    @Shadow private int delayUntilNextMoodSound;
    @Shadow protected int randValue;
    @Shadow protected int lightingCooldown;
    @Shadow public boolean isNew;
    @Shadow private TreeSet<TickNextTickData> tickNextTickList;
    @Shadow public List<Entity> entities;
    @Shadow private List<LightUpdate> lightUpdates;
    @Shadow @Final @Mutable protected int addend;
    @Shadow private List<Entity> entitiesToRemove;
    @Shadow public List<TileEntity> tileEntityList;
    @Shadow private List<TileEntity> pendingTileEntities;
    @Shadow private boolean updatingTileEntities;
    @Shadow public List<Entity> globalEntities;
    @Shadow private long cloudColor;
    @Shadow private List<Entity> es;
    @Shadow private int maxRecurse;
    @Shadow private boolean spawnFriendlies;
    @Shadow private boolean spawnEnemies;
    @Shadow private long sessionId;

    public File levelDir;
    private int[] coordOrder;
    private int lightUpdateDrops;
    public ArrayList<String> musicList;
    public ArrayList<String> soundList;
    private LevelIO mapHandler;
    public AC_TriggerManager triggerManager;
    public boolean fogColorOverridden;
    public boolean fogDensityOverridden;
    boolean firstTick = true;
    boolean newSave;
    public AC_UndoStack undoStack;
    private ArrayList<CollisionList> collisionDebugLists;
    private ArrayList<AABB> rayCheckedBlocks;
    private ArrayList<RayDebugList> rayDebugLists;
    public Script script;
    public AC_JScriptHandler scriptHandler;
    public AC_MusicScripts musicScripts;
    public Scriptable scope;

    @Shadow
    public abstract int getTile(int i, int j, int k);

    @Shadow
    public abstract boolean isEmptyTile(int i, int j, int k);

    @Shadow
    public abstract LevelChunk getChunk(int i, int j);

    @Shadow
    public abstract int getLightLevel(int i, int j, int k);

    @Shadow
    public abstract boolean hasChunkAt(int x, int y, int z);

    @Shadow
    public abstract boolean isSkyLit(int i, int j, int k);

    @Shadow
    public abstract int getBrightness(LightLayer arg, int i, int j, int k);

    @Shadow
    public abstract void updateLight(LightLayer arg, int i, int j, int k, int l, int m, int n);

    @Shadow
    public abstract LevelChunk getChunkAt(int i, int j);

    @Shadow
    public abstract boolean hasChunksAt(int i, int j, int k, int l, int m, int n);

    @Shadow
    protected abstract boolean hasChunk(int i, int j);

    @Shadow
    public abstract void tick(Entity arg);

    @Shadow
    public abstract int getSkyDarken(float f);

    @Shadow
    public abstract void save(boolean bl, ProgressListener arg);

    @Shadow
    public abstract long getTime();

    @Shadow
    public abstract boolean isRaining();

    @Shadow
    public abstract boolean isThundering();

    @Shadow
    public abstract boolean isRainingAt(int i, int j, int k);

    @Shadow
    public abstract boolean addGlobalEntity(Entity arg);

    @Shadow
    public abstract boolean setTile(int i, int j, int k, int l);

    @Shadow
    public abstract void updateSkyBrightness();

    @Shadow
    protected abstract void setInitialSpawn();

    @Override
    public void initWorld(
        String mapName,
        LevelIO dimData,
        String saveName,
        long seed,
        Dimension dimension,
        @Nullable WorldGenProperties worldGenProps,
        ProgressListener progressListener
    ) {
        var self = (Level) (Object) this;
        this.addend = 1013904223;
        this.fogColorOverridden = false;
        this.fogDensityOverridden = false;
        this.firstTick = true;
        this.newSave = false;
        this.musicList = new ArrayList<>();
        this.soundList = new ArrayList<>();
        this.triggerManager = new AC_TriggerManager(self);
        this.undoStack = new AC_UndoStack();
        this.collisionDebugLists = new ArrayList<>();
        this.rayCheckedBlocks = new ArrayList<>();
        this.rayDebugLists = new ArrayList<>();
        File gameDir = Minecraft.getWorkingDirectory();
        File mapsDir = ACMainThread.getMapsDirectory();
        File levelDir = new File(mapsDir, mapName);
        ((ExTranslationStorage) I18n.getInstance()).loadMapTranslation(levelDir);
        this.mapHandler = new McRegionLevelStorageSource(mapsDir, mapName, false);
        this.levelDir = levelDir;
        this.lightUpdates = new ArrayList<>();
        this.entities = new ArrayList<>();
        this.entitiesToRemove = new ArrayList<>();
        this.tickNextTickList = new TreeSet<>();
        this.tickNextTickSet = new HashSet<>();
        this.tileEntityList = new ArrayList<>();
        this.pendingTileEntities = new ArrayList<>();
        this.players = new ArrayList<>();
        this.globalEntities = new ArrayList<>();
        this.cloudColor = 16777215L;
        this.random = RandomUtil.newXoshiro128PP();
        this.randValue = random.nextInt();
        this.sessionId = System.currentTimeMillis();
        this.saveInterval = 40;
        this.listeners = new ArrayList<>();
        this.boxes = new ArrayList<>();
        this.spawnEnemies = true;
        this.spawnFriendlies = true;
        this.delayUntilNextMoodSound = this.random.nextInt(12000);
        this.es = new ArrayList<>();
        this.levelIo = dimData;
        if (dimData != null) {
            this.dataStorage = new DimensionDataStorage(dimData);
            this.levelData = dimData.getLevelData();
        }
        else {
            this.dataStorage = new DimensionDataStorage(this.mapHandler);
        }

        if (this.levelData == null) {
            this.newSave = true;
            this.levelData = this.mapHandler.getLevelData();
        }

        if (!AC_TerrainImage.loadMap(levelDir)) {
            AC_TerrainImage.loadMap(new File(new File(gameDir, "saves"), saveName));
        }

        this.isNew = this.levelData == null;
        if (dimension != null) {
            this.dimension = dimension;
        }
        else if (this.levelData != null && this.levelData.getDimension() == -1) {
            this.dimension = Dimension.getNew(-1);
        }
        else {
            this.dimension = Dimension.getNew(0);
        }

        boolean newProps = false;
        if (this.levelData == null) {
            this.levelData = new LevelData(seed, saveName);
            if (worldGenProps != null) {
                worldGenProps.copyTo(((ExWorldProperties) this.levelData).getWorldGenProps());
            }
            newProps = true;
        }
        else {
            this.levelData.setLevelName(saveName);
        }

        var props = (ExWorldProperties) this.levelData;
        // Load current hud status
        ((ExInGameHud) Minecraft.instance.gui).setHudEnabled(props.getHudEnabled());

        props.getWorldGenProps().useImages = AC_TerrainImage.isLoaded;
        if (props.getTriggerData() != null) {
            this.triggerManager.loadFromTagCompound(props.getTriggerData());
        }

        this.dimension.setLevel(self);
        this.loadBrightness();
        this.chunkSource = this.createLevelSource();
        if (newProps) {
            this.setInitialSpawn();
        }

        this.updateSkyBrightness();
        this.prepareWeather();

        this.loadMapMusic();
        this.loadMapSounds();

        this.script = new Script(self);

        if (props.getGlobalScope() != null) {
            ScopeTag.loadScopeFromTag(this.script.globalScope, props.getGlobalScope());
        }

        this.scriptHandler = new AC_JScriptHandler(self, levelDir);
        this.scriptHandler.loadScripts(progressListener);

        this.musicScripts = new AC_MusicScripts(this.script, levelDir, this.scriptHandler);
        if (props.getMusicScope() != null) {
            ScopeTag.loadScopeFromTag(this.musicScripts.scope, props.getMusicScope());
        }

        this.scope = this.script.getNewScope();
        if (props.getWorldScope() != null) {
            ScopeTag.loadScopeFromTag(this.scope, props.getWorldScope());
        }

        this.loadSoundOverrides();
        EntityDescriptions.loadDescriptions(new File(levelDir, "entitys"));
        AC_ItemCustom.loadItems(new File(levelDir, "items"));
        AC_TileEntityNpcPath.lastEntity = null;
    }

    @Override
    public void loadMapTextures() {
        var texManager = ((ExTextureManager) Minecraft.instance.textures);
        Minecraft.instance.textures.reloadAll();

        for (Object oEntry : Minecraft.instance.textures.idMap.entrySet()) {
            var entry = (Map.Entry<String, Integer>) oEntry;
            String name = entry.getKey();
            int id = entry.getValue();
            try {
                texManager.loadTexture(id, name);
            }
            catch (IllegalArgumentException ex) {
                ACMod.LOGGER.error("Failed to load texture \"{}\".", name, ex);
            }
        }

        this.loadTextureAnimations();
        Level self = (Level) (Object) this;
        AC_TextureBinder.loadImages(texManager, AC_TextureFanFX.class, self);
        AC_TextureBinder.loadImages(texManager, FireTexture.class, self);
        AC_TextureBinder.loadImages(texManager, LavaTexture.class, self);
        AC_TextureBinder.loadImages(texManager, LavaSideTexture.class, self);
        AC_TextureBinder.loadImages(texManager, PortalTexture.class, self);
        AC_TextureBinder.loadImages(texManager, WaterTexture.class, self);
        AC_TextureBinder.loadImages(texManager, WaterSideTexture.class, self);
        ExGrassColor.loadGrass("/misc/grasscolor.png", self);
        ExFoliageColor.loadFoliage("/misc/foliagecolor.png", self);
        ((ExWorldProperties) this.levelData).loadTextureReplacements(self);
    }

    private void loadTextureAnimations() {
        var texManager = ((ExTextureManager) Minecraft.instance.textures);
        texManager.clearTextureAnimations();

        var file = new File(this.levelDir, "animations.txt");
        if (!file.exists()) {
            return;
        }

        Level self = (Level) (Object) this;
        try {
            var reader = new BufferedReader(new FileReader(file, StandardCharsets.ISO_8859_1));
            while (reader.ready()) {
                String line = reader.readLine();
                String[] elements = line.split(",", 7);
                if (elements.length == 7) {
                    try {
                        String animName = elements[0].trim();
                        String texName = elements[1].trim();
                        String imageName = elements[2].trim();
                        int x = Integer.parseInt(elements[3].trim());
                        int y = Integer.parseInt(elements[4].trim());
                        int w = Integer.parseInt(elements[5].trim());
                        int h = Integer.parseInt(elements[6].trim());
                        var instance = new AC_TextureAnimated(texName, x, y, w, h);
                        //noinspection DataFlowIssue
                        ((AC_TextureBinder) instance).loadImage(imageName, self);
                        texManager.registerTextureAnimation(animName, instance);
                    }
                    catch (Exception var12) {
                        var12.printStackTrace();
                    }
                }
            }
        }
        catch (IOException var13) {
            var13.printStackTrace();
        }
    }

    @Override
    public ImageBuffer loadMapTexture(String name) {
        var file = new File(this.levelDir, name);
        if (file.exists()) {
            try {
                return ImageLoader.load(file, ImageLoadOptions.withFormat(ImageFormat.RGBA_U8));
            }
            catch (Exception ex) {
                ACMod.LOGGER.error("Failed to load map texture \"{}\":", file.getPath(), ex);
            }
        }
        return null;
    }

    @Overwrite
    public ChunkSource createLevelSource() {
        ChunkStorage io;
        if (this.levelIo == null) {
            io = this.mapHandler.readDimension(this.dimension);
        }
        else {
            io = this.levelIo.readDimension(this.dimension);
            if (this.mapHandler != null) {
                io = new MapChunkLoader(this.mapHandler.readDimension(this.dimension), io);
            }
        }

        Level self = (Level) (Object) this;
        var cache = UnsafeUtil.allocateInstance(ChunkCache.class);
        ((ExChunkCache) cache).init(self, io, this.dimension.createRandomLevelSource());
        return cache;
    }

    @Redirect(
        method = "setInitialSpawn",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/LevelData;setSpawnXYZ(III)V"
        )
    )
    private void spawnAtUncoveredBlock(LevelData instance, int x, int y, int z) {
        // Above the block: respawning doesn't push the player out of it while its chunk is unloaded.
        this.levelData.setSpawnXYZ(x, this.getFirstUncoveredBlockY(x, z) + 1, z);
    }

    @Inject(
        method = "validateSpawn",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/LevelData;setSpawnZ(I)V",
            shift = At.Shift.AFTER
        )
    )
    private void spawnAtUncoveredBlock(CallbackInfo ci, @Local(ordinal = 0) int x, @Local(ordinal = 1) int z) {
        this.levelData.setSpawnY(this.getFirstUncoveredBlockY(x, z));
    }

    public int getFirstUncoveredBlockY(int x, int z) {
        int y = 127;
        while (this.isEmptyTile(x, y, z) && y > 0) {
            --y;
        }
        return y;
    }

    @Overwrite
    public int getTopTile(int x, int z) {
        int y = this.getFirstUncoveredBlockY(x, z);
        return this.getTile(x, y, z);
    }

    @Redirect(
        method = "saveLevel",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/storage/LevelIO;saveWithPlayers(Lnet/minecraft/world/level/storage/LevelData;Ljava/util/List;)V"
        )
    )
    private void modifySave(LevelIO instance, LevelData worldProperties, List<Player> list) {
        var exProps = (ExWorldProperties) worldProperties;
        ScopeTag scopeTag = this.script.scopeTag;
        exProps.setGlobalScope(scopeTag.getTagFromScope(this.script.globalScope));
        exProps.setWorldScope(scopeTag.getTagFromScope(this.scope));
        exProps.setMusicScope(scopeTag.getTagFromScope(this.musicScripts.scope));

        if (this.levelIo != null) {
            this.levelIo.saveWithPlayers(worldProperties, list);
        }

        if (AC_DebugMode.levelEditing || this.levelIo == null) {
            this.mapHandler.saveWithPlayers(worldProperties, list);
        }
    }

    public @Override boolean outOfBounds(int x, int z) {
        return Math.max(Math.abs(x), Math.abs(z)) > 32000000;
    }

    public @Override int ac$getLightUpdateCount() {
        return this.lightUpdates.size();
    }

    public @Override int ac$getLightUpdateDrops() {
        return this.lightUpdateDrops;
    }

    public @Override boolean ac$hasChunk(int x, int z) {
        return this.hasChunk(x, z);
    }

    @Override
    public boolean setBlockAndMetadataTemp(int x, int y, int z, int id, int meta) {
        if (this.outOfBounds(x, z)) {
            return false;
        }

        if (y < 0 || y >= 128) {
            return false;
        }
        LevelChunk chunk = this.getChunk(x >> 4, z >> 4);
        return ((ExChunk) chunk).setBlockIDWithMetadataTemp(x & 15, y, z & 15, id, meta);
    }

    @Override
    public boolean ac$setTileAndDataNoUpdate(int x, int y, int z, int id, int meta, boolean dropItems) {
        if (this.outOfBounds(x, z)) {
            return false;
        }

        if (y < 0 || y >= 128) {
            return false;
        }
        LevelChunk chunk = this.getChunk(x >> 4, z >> 4);
        return ((ExChunk) chunk).ac$setTileAndData(x & 15, y, z & 15, id, meta, dropItems);
    }

    public @Override <E extends TileEntity> E ac$tryGetTileEntity(int x, int y, int z, Class<E> type) {
        LevelChunk chunk = this.getChunk(x >> 4, z >> 4);
        if (chunk != null) {
            return ((ExChunk) chunk).ac$tryGetTileEntity(x & 15, y, z & 15, type);
        }
        return null;
    }

    public @Override <E extends TileEntity> E ac$getTileEntity(int x, int y, int z, Class<E> type) {
        LevelChunk chunk = this.getChunk(x >> 4, z >> 4);
        if (chunk != null) {
            return ((ExChunk) chunk).ac$getTileEntity(x & 15, y, z & 15, type);
        }
        return null;
    }

    public @Override void getTileColumn(ByteBuffer buffer, int x, int y0, int z, int y1) {
        throw new NotImplementedException();
    }

    public @Override void getDataColumn(DataType type, NibbleBuffer buffer, int x, int y0, int z, int y1) {
        throw new NotImplementedException();
    }

    private @Unique int getNeighborBrightness(int x, int y, int z) {
        int id = this.getTile(x, y, z);
        if (!ExBlock.neighborLit[id]) {
            return -1;
        }

        int n = this.getClampedRawBrightness(x, y + 1, z, 0);
        n = this.getClampedRawBrightness(x + 1, y, z, n);
        n = this.getClampedRawBrightness(x - 1, y, z, n);
        n = this.getClampedRawBrightness(x, y, z + 1, n);
        n = this.getClampedRawBrightness(x, y, z - 1, n);
        return n;
    }

    private @Unique int getClampedRawBrightness(int x, int y, int z, int value) {
        if (value >= MAX_LIGHT || outOfBounds(x, z)) {
            return MAX_LIGHT;
        }
        if (y < 0) {
            return value;
        }
        return Math.max(value, this.getChunkBrightness(x, y, z));
    }

    @Overwrite
    public int getRawBrightness(int x, int y, int z, boolean checkNeighbors) {
        if (outOfBounds(x, z)) {
            return MAX_LIGHT;
        }

        if (checkNeighbors) {
            int n = this.getNeighborBrightness(x, y, z);
            if (n != -1) {
                return n;
            }
        }
        if (y < 0) {
            return 0;
        }
        return this.getChunkBrightness(x, y, z);
    }

    private @Unique int getChunkBrightness(int x, int y, int z) {
        y = Math.min(y, 127);

        LevelChunk chunk = this.getChunk(x >> 4, z >> 4);
        x &= 15;
        z &= 15;
        return chunk.getRawBrightness(x, y, z, this.skyDarken);
    }

    /**
     * @author TechPizza
     * @reason perf
     */
    @Overwrite
    public void updateLightIfOtherThan(LightLayer lightType, int x, int y, int z, int value) {
        if (this.dimension.hasCeiling && lightType == LightLayer.SKY) {
            return;
        }

        if (!this.hasChunkAt(x, y, z)) {
            return;
        }

        if (lightType == LightLayer.SKY) {
            if (this.isSkyLit(x, y, z)) {
                value = 15;
            }
        }
        else if (lightType == LightLayer.BLOCK) {
            int id = this.getTile(x, y, z);
            var tile = (ExBlock) Tile.tiles[id];
            if (tile != null) {
                // A block is at least as bright as it emits, as in vanilla. Taking the smaller
                // made value 0 next to every non-emitting block, so dark water, glass or leaves
                // were never queued and light from edits didn't enter them.
                int light = tile.getBlockLightValue(this, x, y, z);
                value = Math.max(value, light);
            }
        }

        if (this.getBrightness(lightType, x, y, z) != value) {
            this.updateLight(lightType, x, y, z, x, y, z);
        }
    }

    @Override
    public float getLightValue(int x, int y, int z) {
        int raw = this.getLightLevel(x, y, z);
        float torch = AC_PlayerTorch.getTorchLight(x, y, z);
        return Math.max(raw, Math.min(torch, 15.0F));
    }

    @Environment(EnvType.CLIENT)
    @Overwrite
    public float getBrightness(int x, int y, int z, int max) {
        float value = Math.max(this.getLightValue(x, y, z), max);
        return LightUtil.remapValue(this.dimension.brightnessRamp, value);
    }

    @Overwrite
    public float getBrightness(int x, int y, int z) {
        float value = this.getLightValue(x, y, z);
        return LightUtil.remapValue(this.dimension.brightnessRamp, value);
    }

    @Override
    public int getLightUpdateHash(int x, int y, int z) {
        if (!this.hasChunkAt(x, y, z)) {
            return 0;
        }
        LevelChunk levelChunk = this.getChunkAt(x, z);
        return ((ExChunk) levelChunk).getLightUpdateHash(x, y, z);
    }

    @Overwrite
    public HitResult clip(Vec3 pointA, Vec3 pointB, boolean var3, boolean var4) {
        return this.rayTraceBlocks2(pointA, pointB, var3, var4, true);
    }

    @Override
    public HitResult rayTraceBlocks2(
        Vec3 pointA,
        Vec3 pointB,
        boolean blockCollidableFlag,
        boolean useCollisionShapes,
        boolean collideWithClip
    ) {
        if (Double.isNaN(pointA.x) || Double.isNaN(pointA.y) || Double.isNaN(pointA.z)) {
            return null;
        }
        if (Double.isNaN(pointB.x) || Double.isNaN(pointB.y) || Double.isNaN(pointB.z)) {
            return null;
        }

        // Copy coords because pointA is mutated by method.
        double paX = pointA.x;
        double paY = pointA.y;
        double paZ = pointA.z;

        HitResult hit = this.rayTraceBlocksCore(
            pointA,
            pointB,
            blockCollidableFlag,
            useCollisionShapes,
            collideWithClip
        );

        if (AC_DebugMode.renderRays) {
            this.recordRayDebugList(paX, paY, paZ, pointB.x, pointB.y, pointB.z, hit);
        }
        return hit;
    }

    @Override
    public void recordRayDebugList(double aX, double aY, double aZ, double bX, double bY, double bZ, HitResult hit) {

        var blocksCollisionsArray = saveAsFloatArray(this.rayCheckedBlocks);
        this.rayCheckedBlocks.clear();

        var list = new RayDebugList(aX, aY, aZ, bX, bY, bZ, blocksCollisionsArray, hit);
        this.rayDebugLists.add(list);
    }

    @Unique
    public boolean isClippingBlock(int id) {
        return id == AC_Blocks.clipBlock.id || ExLadderBlock.isLadderID(id);
    }

    @Override
    public HitResult rayTraceBlocksCore(
        Vec3 pointA,
        Vec3 pointB,
        boolean blockCollidableFlag,
        boolean useCollisionShapes,
        boolean collideWithClip
    ) {
        int bX = Mth.floor(pointB.x);
        int bY = Mth.floor(pointB.y);
        int bZ = Mth.floor(pointB.z);
        int aX = Mth.floor(pointA.x);
        int aY = Mth.floor(pointA.y);
        int aZ = Mth.floor(pointA.z);
        Level self = (Level) (Object) this;

        int aId = this.getTile(aX, aY, aZ);
        Tile aBlock = Tile.tiles[aId];
        AABB aAabb = null;
        if (aBlock != null && (!useCollisionShapes || (aAabb = aBlock.getAABB(self, aX, aY, aZ)) != null) &&
            (aId > 0 && (collideWithClip || !this.isClippingBlock(aId)) &&
                aBlock.mayPick(this.getData(aX, aY, aZ), blockCollidableFlag)
            )) {

            if (aAabb != null && AC_DebugMode.renderRays) {
                this.rayCheckedBlocks.add(aAabb);
            }

            HitResult hit = aBlock.clip(self, aX, aY, aZ, pointA, pointB);
            if (hit != null) {
                return hit;
            }
        }

        int stepsLeft = 200;

        while (stepsLeft-- >= 0) {
            if (Double.isNaN(pointA.x) || Double.isNaN(pointA.y) || Double.isNaN(pointA.z)) {
                return null;
            }
            if (aX == bX && aY == bY && aZ == bZ) {
                return null;
            }

            boolean moveX = true;
            boolean moveY = true;
            boolean moveZ = true;
            double startX = 999.0D;
            double startY = 999.0D;
            double startZ = 999.0D;
            if (bX > aX) {
                startX = (double) aX + 1.0D;
            }
            else if (bX < aX) {
                startX = (double) aX + 0.0D;
            }
            else {
                moveX = false;
            }

            if (bY > aY) {
                startY = (double) aY + 1.0D;
            }
            else if (bY < aY) {
                startY = (double) aY + 0.0D;
            }
            else {
                moveY = false;
            }

            if (bZ > aZ) {
                startZ = (double) aZ + 1.0D;
            }
            else if (bZ < aZ) {
                startZ = (double) aZ + 0.0D;
            }
            else {
                moveZ = false;
            }

            double distX = 999.0D;
            double distY = 999.0D;
            double distZ = 999.0D;
            double deltaX = pointB.x - pointA.x;
            double deltaY = pointB.y - pointA.y;
            double deltaZ = pointB.z - pointA.z;
            if (moveX) {
                distX = (startX - pointA.x) / deltaX;
            }

            if (moveY) {
                distY = (startY - pointA.y) / deltaY;
            }

            if (moveZ) {
                distZ = (startZ - pointA.z) / deltaZ;
            }

            int side;
            if (distX < distY && distX < distZ) {
                if (bX > aX) {
                    side = 4;
                }
                else {
                    side = 5;
                }

                pointA.x = startX;
                pointA.y += deltaY * distX;
                pointA.z += deltaZ * distX;
            }
            else if (distY < distZ) {
                if (bY > aY) {
                    side = 0;
                }
                else {
                    side = 1;
                }

                pointA.x += deltaX * distY;
                pointA.y = startY;
                pointA.z += deltaZ * distY;
            }
            else {
                if (bZ > aZ) {
                    side = 2;
                }
                else {
                    side = 3;
                }

                pointA.x += deltaX * distZ;
                pointA.y += deltaY * distZ;
                pointA.z = startZ;
            }

            aX = Mth.floor(pointA.x);
            if (side == 5) {
                --aX;
            }

            aY = Mth.floor(pointA.y);
            if (side == 1) {
                --aY;
            }

            aZ = Mth.floor(pointA.z);
            if (side == 3) {
                --aZ;
            }

            int id = this.getTile(aX, aY, aZ);
            Tile block = Tile.tiles[id];
            AABB aabb = null;
            if (block != null && (!useCollisionShapes || (aabb = block.getAABB(self, aX, aY, aZ)) != null) && id != 0 &&
                block.mayPick(this.getData(aX, aY, aZ), blockCollidableFlag) &&
                // TODO: is getRenderShape check needed after mayPick?
                ((ExBlock) block).getRenderShape(this, aX, aY, aZ) != BlockShapes.NONE) {

                if (aabb != null && AC_DebugMode.renderRays) {
                    this.rayCheckedBlocks.add(aabb);
                }

                HitResult hit = block.clip(self, aX, aY, aZ, pointA, pointB);
                if (hit != null && (collideWithClip || !this.isClippingBlock(block.id))) {
                    return hit;
                }
            }
        }
        return null;
    }

    @Redirect(
        method = "addEntity",
        at = @At(
            value = "INVOKE",
            target = "Ljava/util/List;add(Ljava/lang/Object;)Z",
            ordinal = 1
        )
    )
    private <E> boolean spawnIfNotExisting(List<E> instance, E entity) {
        if (!instance.contains(entity)) {
            return instance.add(entity);
        }
        return false;
    }

    @Redirect(
        method = "getCubes",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/tile/Tile;addAABBs(Lnet/minecraft/world/level/Level;IIILnet/minecraft/world/phys/AABB;Ljava/util/ArrayList;)V"
        )
    )
    private void guardBoxCollide(
        Tile block,
        Level world,
        int x,
        int y,
        int z,
        AABB aabb,
        ArrayList<AABB> output,
        @Local(argsOnly = true) Entity entity
    ) {

        if (((ExEntity) entity).getCollidesWithClipBlocks() || !this.isClippingBlock(block.id)) {
            block.addAABBs(world, x, y, z, aabb, output);
        }
    }

    @Inject(
        method = "getCubes",
        at = @At("RETURN")
    )
    private void recordCollision(Entity entity, AABB aabb, CallbackInfoReturnable<List<AABB>> cir) {
        if (!AC_DebugMode.renderCollisions) {
            return;
        }

        var collisionsArray = saveAsFloatArray(cir.getReturnValue());
        this.collisionDebugLists.add(new CollisionList(entity, aabb, collisionsArray));
    }

    @Unique
    private static float[] saveAsFloatArray(List<AABB> boxList) {
        int size = boxList.size();
        if (size == 0) {
            return null;
        }

        var boxArray = new float[size * 6];
        for (int i = 0; i < size; i++) {
            AABB box = boxList.get(i);
            boxArray[i * 6 + 0] = (float) box.x0;
            boxArray[i * 6 + 1] = (float) box.y0;
            boxArray[i * 6 + 2] = (float) box.z0;
            boxArray[i * 6 + 3] = (float) box.x1;
            boxArray[i * 6 + 4] = (float) box.y1;
            boxArray[i * 6 + 5] = (float) box.z1;
        }
        return boxArray;
    }

    @Overwrite
    public float getTimeOfDay(float var1) {
        var props = (ExWorldProperties) this.levelData;
        return this.dimension.getTimeOfDay(props.getTimeOfDay(), var1 * props.getTimeRate());
    }

    @Inject(
        method = "getFogColor",
        at = @At("RETURN")
    )
    private void changeFogColor(float dt, CallbackInfoReturnable<Vec3> cir) {
        Vec3 rgb = cir.getReturnValue();
        var props = (ExWorldProperties) this.levelData;
        if (props.isOverrideFogColor()) {
            if (this.fogColorOverridden) {
                rgb.x = props.getFogR();
                rgb.y = props.getFogG();
                rgb.z = props.getFogB();
            }
            else {
                rgb.x = (double) (1.0F - dt) * rgb.x + (double) (dt * props.getFogR());
                rgb.y = (double) (1.0F - dt) * rgb.y + (double) (dt * props.getFogG());
                rgb.z = (double) (1.0F - dt) * rgb.z + (double) (dt * props.getFogB());
            }
        }
    }

    @Overwrite
    public int getTopSolidBlock(int x, int z) {
        LevelChunk chunk = this.getChunkAt(x, z);

        int y = 127;
        while (this.getMaterial(x, y, z).blocksMotion() && y > 0) {
            --y;
        }

        x &= 15;
        z &= 15;

        while (y > 0) {
            int id = chunk.getTile(x, y, z);
            Material mat = id != 0 ? Tile.tiles[id].material : Material.AIR;
            if (mat.blocksMotion() || mat.isLiquid()) {
                return y + 1;
            }
            --y;
        }

        return -1;
    }

    @Inject(
        method = "tickEntities",
        at = @At("HEAD")
    )
    private void clearCollisionList(CallbackInfo ci) {
        this.collisionDebugLists.clear();
    }

    // This injection will be inverted at the target since the expression only captured the field access
    @ModifyExpressionValue(
        method = "tickEntities",
        at = @At(
            value = "FIELD",
            target = "Lnet/minecraft/world/entity/Entity;removed:Z",
            ordinal = 2
        )
    )
    private boolean fixupRemoveCondition(boolean value, @Local Entity entity) {
        ExMinecraft mc = (ExMinecraft) Minecraft.instance;
        return !(!entity.removed && (!mc.isCameraActive() || !mc.isCameraPause()) &&
            (!AC_DebugMode.active || entity instanceof Player)
        );
    }

    @Inject(
        method = "tickEntities",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;tick(Lnet/minecraft/world/entity/Entity;)V",
            shift = At.Shift.AFTER
        )
    )
    private void fixupBoundingBox(CallbackInfo ci) {
        AABB.resetPool();
    }

    @Redirect(
        method = "tickEntities",
        slice = @Slice(
            from = @At(
                value = "FIELD",
                target = "Lnet/minecraft/world/level/Level;tileEntityList:Ljava/util/List;"
            )
        ),
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getChunk(II)Lnet/minecraft/world/level/chunk/LevelChunk;"
        )
    )
    private LevelChunk ignoreIfKilledOnSave(Level instance, int j, int i, @Local TileEntity var5) {
        if (((ExBlockEntity) var5).isKilledFromSaving()) {
            return null;
        }
        // A removed entity may have been replaced already, and the new one must stay in the chunk.
        if (var5.isRemoved() && this.ac$tryGetTileEntity(var5.x, var5.y, var5.z, null) != var5) {
            return null;
        }
        LevelChunk chunk = this.getChunk(var5.x >> 4, var5.z >> 4);
        return chunk;
    }

    @Overwrite
    public void tick(Entity entity, boolean tick) {
        int eX = Mth.floor(entity.x);
        int eZ = Mth.floor(entity.z);
        int var5 = 32;
        if (tick && !this.hasChunksAt(eX - var5, 0, eZ - var5, eX + var5, 128, eZ + var5)) {
            return;
        }

        entity.xOld = entity.x;
        entity.yOld = entity.y;
        entity.zOld = entity.z;
        entity.yRotO = entity.yRot;
        entity.xRotO = entity.xRot;
        if (tick && entity.inChunk) {
            int stunned = ((ExEntity) entity).getStunned();
            if (stunned > 0) {
                ((ExEntity) entity).setStunned(stunned - 1);
            }
            else if (entity.riding != null) {
                entity.rideTick();
            }
            else {
                entity.tick();
            }
        }

        if (Double.isNaN(entity.x) || Double.isInfinite(entity.x)) {
            entity.x = entity.xOld;
        }

        if (Double.isNaN(entity.y) || Double.isInfinite(entity.y)) {
            entity.y = entity.yOld;
        }

        if (Double.isNaN(entity.z) || Double.isInfinite(entity.z)) {
            entity.z = entity.zOld;
        }

        if (Double.isNaN(entity.xRot) || Double.isInfinite(entity.xRot)) {
            entity.xRot = entity.xRotO;
        }

        if (Double.isNaN(entity.yRot) || Double.isInfinite(entity.yRot)) {
            entity.yRot = entity.yRotO;
        }

        int ecX = (int) Math.floor(entity.x / 16.0D);
        int ecY = (int) Math.floor(entity.y / 16.0D);
        int ecZ = (int) Math.floor(entity.z / 16.0D);
        if (!entity.inChunk || entity.xChunk != ecX || entity.yChunk != ecY || entity.zChunk != ecZ) {
            if (entity.inChunk && this.hasChunk(entity.xChunk, entity.zChunk)) {
                this.getChunk(entity.xChunk, entity.zChunk).removeEntity(entity, entity.yChunk);
            }

            if (this.hasChunk(ecX, ecZ)) {
                entity.inChunk = true;
                this.getChunk(ecX, ecZ).addEntity(entity);
            }
            else {
                entity.inChunk = false;
            }
        }

        if (tick && entity.inChunk && entity.rider != null) {
            if (!entity.rider.removed && entity.rider.riding == entity) {
                this.tick(entity.rider);
            }
            else {
                entity.rider.riding = null;
                entity.rider = null;
            }
        }
    }

    /**
     * Replaces the block's entity, in the chunk at once, even while tile entities tick. Vanilla put a
     * new entity in its chunk after the tick; until then lookups found none, or the replaced one.
     * Only the list that is being ticked has to wait.
     */
    @Overwrite
    public void setTileEntity(int x, int y, int z, TileEntity entity) {
        if (entity.isRemoved() || this.ac$tryGetTileEntity(x, y, z, null) == entity) {
            return;
        }
        this.removeTileEntity(x, y, z);

        (this.updatingTileEntities ? this.pendingTileEntities : this.tileEntityList).add(entity);
        this.getChunk(x >> 4, z >> 4).setTileEntity(x & 15, y, z & 15, entity);
    }

    /** Also takes the entity out of its chunk at once; see {@link #setTileEntity}. */
    @Overwrite
    public void removeTileEntity(int x, int y, int z) {
        TileEntity entity = this.ac$tryGetTileEntity(x, y, z, null);
        if (entity == null) {
            return;
        }

        if (this.updatingTileEntities) {
            // The tick takes removed entities off the list.
            entity.setRemoved();
        }
        else {
            this.tileEntityList.remove(entity);
        }
        this.getChunk(x >> 4, z >> 4).removeTileEntity(x & 15, y, z & 15);
    }

    @Overwrite
    public boolean updateLights() {
        if (this.maxRecurse >= 50) {
            return false;
        }
        ++this.maxRecurse;
        var self = (Level) (Object) this;
        try {
            int n = 1024 * 64;
            while (!this.lightUpdates.isEmpty()) {
                if (n <= 0) {
                    return true;
                }
                LightUpdate l = this.lightUpdates.removeLast();

                int w = l.x1 - l.x0 + 1;
                int h = l.y1 - l.y0 + 1;
                int d = l.z1 - l.z0 + 1;
                int volume = w * h * d;
                n -= volume;

                l.update(self);
            }
            return false;
        }
        finally {
            --this.maxRecurse;
        }
    }

    @Overwrite
    public void updateLight(LightLayer lightType, int x0, int y0, int z0, int x1, int y1, int z1, boolean expand) {
        if (this.dimension.hasCeiling && lightType == LightLayer.SKY) {
            return;
        }
        ++maxLoop;

        try {
            if (maxLoop == 50) {
                return;
            }

            int x = (x1 + x0) / 2;
            int z = (z1 + z0) / 2;
            if (!this.hasChunkAt(x, 64, z)) {
                return;
            }

            if (this.getChunkAt(x, z).isEmpty()) {
                return;
            }

            if (expand) {
                int count = Math.min(this.lightUpdates.size(), 5);
                for (int i = 0; i < count; ++i) {
                    LightUpdate update = this.lightUpdates.get(this.lightUpdates.size() - i - 1);
                    if (update.type == lightType && update.expandToContain(x0, y0, z0, x1, y1, z1)) {
                        return;
                    }
                }
            }

            this.lightUpdates.add(new LightUpdate(lightType, x0, y0, z0, x1, y1, z1));

            final int maxUpdates = 1000000;
            if (this.lightUpdates.size() > maxUpdates) {
                ACMod.LOGGER.warn("More than " + maxUpdates + " updates, aborting lighting updates");
                this.lightUpdates.clear();
                this.lightUpdateDrops++;
            }
        }
        finally {
            --maxLoop;
        }
    }

    @Override
    public void ac$setDifficulty(int value) {
        ((ExWorldProperties) this.levelData).setDifficulty(value);
        // The next tick does this too, but scripts may read it before.
        this.difficulty = value;
    }

    @Override
    public void ac$preTick() {
        if (this.firstTick) {
            var props = (ExWorldProperties) this.levelData;

            if (this.newSave && !props.getOnNewSaveScript().isEmpty()) {
                this.scriptHandler.runScript(props.getOnNewSaveScript(), this.scope);
            }

            if (!props.getOnLoadScript().isEmpty()) {
                this.scriptHandler.runScript(props.getOnLoadScript(), this.scope);
            }

            this.firstTick = false;
        }
    }

    @Overwrite
    public void tick() {
        var props = (ExWorldProperties) this.levelData;

        ScriptModel.updateAll();
        if (!props.getOnUpdateScript().isEmpty()) {
            this.scriptHandler.runScript(props.getOnUpdateScript(), this.scope);
        }

        this.fogColorOverridden = props.isOverrideFogColor();
        this.fogDensityOverridden = props.isOverrideFogDensity();
        this.tickWeather();
        this.chunkSource.tick();

        int var1 = this.getSkyDarken(1.0F);
        if (var1 != this.skyDarken) {
            this.skyDarken = var1;

            for (LevelListener worldListener : this.listeners) {
                worldListener.skyColorChanged();
            }
        }

        long var4 = this.levelData.getTime() + 1L;
        if (var4 % (long) this.saveInterval == 0L) {
            this.save(false, null);
        }

        this.levelData.setTime(var4);
        props.addToTimeOfDay(props.getTimeRate());
        this.tickPendingTicks(false);
        this.tickTiles();
        if (this.levelData.isRaining()) {
            this.DoSnowModUpdate();
        }

        this.script.processContinuations();
    }

    @Overwrite
    private void prepareWeather() {
        if (this.levelData.isRaining()) {
            this.rainLevel = 1.0F;
            if (this.levelData.isThundering()) {
                this.thunderLevel = 1.0F;
            }
        }
    }

    @Overwrite
    public void tickWeather() {
        if (this.dimension.hasCeiling) {
            return;
        }

        if (this.lightingCooldown > 0) {
            --this.lightingCooldown;
        }

        this.oRainLevel = this.rainLevel;
        this.rainLevel = MathF.saturate(this.rainLevel + (this.levelData.isRaining() ? 0.01f : -0.01f));

        this.oThunderLevel = this.thunderLevel;
        this.thunderLevel = MathF.saturate(this.thunderLevel + (this.levelData.isThundering() ? 0.01f : -0.01f));
    }

    @Overwrite
    public void tickTiles() {
        int dist = ((ExGameOptions) Minecraft.instance.options).ofChunkSimulationDistance();
        for (Player player : this.players) {
            int cX = (int) Math.floor(player.x / 16.0D);
            int cZ = (int) Math.floor(player.z / 16.0D);

            for (int x = -dist; x < dist; ++x) {
                for (int z = -dist; z < dist; ++z) {
                    this.updateChunk(x + cX, z + cZ);
                }
            }
        }

        if (this.delayUntilNextMoodSound > 0) {
            --this.delayUntilNextMoodSound;
        }
    }

    @Unique
    protected void updateChunk(int cX, int cZ) {
        LevelChunk chunk = this.getChunk(cX, cZ);
        if (((ExChunk) chunk).getLastUpdated() == this.getTime()) {
            return;
        }
        Level self = (Level) (Object) this;

        int bX = cX * 16;
        int bZ = cZ * 16;
        ((ExChunk) chunk).setLastUpdated(this.getTime());

        if (this.random.nextInt(100000) == 0 && this.isRaining() && this.isThundering()) {
            this.randValue = this.randValue * 3 + 1013904223;
            int r = this.randValue >> 2;
            int lX = bX + (r & 15);
            int lZ = bZ + (r >> 8 & 15);
            int lY = this.getTopSolidBlock(lX, lZ);
            if (this.isRainingAt(lX, lY, lZ)) {
                this.addGlobalEntity(new LightningBolt(self, lX, lY, lZ));
                this.lightingCooldown = 2;
            }
        }

        for (int i = 0; i < 80; ++i) {
            this.randValue = this.randValue * 3 + 1013904223;
            int r = this.randValue >> 2;
            int lX = r & 15;
            int lZ = r >> 8 & 15;
            int lY = r >> 16 & 127;
            int id = chunk.blocks[lX << 11 | lZ << 7 | lY] & 255;
            if (Tile.shouldTick[id]) {
                Tile.tiles[id].tick(self, lX + bX, lY, lZ + bZ, this.random);
            }
        }
    }

    @Overwrite
    public boolean tickPendingTicks(boolean force) {
        Level self = (Level) (Object) this;
        int size = Math.min(this.tickNextTickList.size(), 1000);

        for (int i = 0; i < size; ++i) {
            TickNextTickData entry = this.tickNextTickList.first();
            if (!force && entry.delay > this.levelData.getTime()) {
                break;
            }

            if (entry != this.tickNextTickList.removeFirst()) {
                throw new AssertionError();
            }
            if (!this.tickNextTickSet.remove(entry)) {
                continue;
            }

            int eX = entry.x;
            int eY = entry.y;
            int eZ = entry.z;
            int eD = 8;
            if (this.hasChunksAt(eX - eD, eY - eD, eZ - eD, eX + eD, eY + eD, eZ + eD)) {
                int id = this.getTile(entry.x, entry.y, entry.z);
                if (id == entry.priority && id > 0) {
                    Tile.tiles[id].tick(self, eX, eY, eZ, this.random);
                    AABB.resetPool();
                }
            }
        }

        return !this.tickNextTickList.isEmpty();
    }

    @Override
    public void ac$addToTickNextTick(int x, int y, int z, int tileId, int delay, int radius) {
        int n = radius;
        if (!this.hasChunksAt(x - n, y - n, z - n, x + n, y + n, z + n)) {
            return;
        }
        if (this.instaTick) {
            // Springs in world generation tick at once so that their liquid flows out. Only
            // liquids do; other ticks are dropped, as during the rest of decoration. Fire, for one,
            // schedules its next tick from its tick, so ticking it at once recurses until it burns
            // out, which never happens on a flammable block. Its random ticks pick it up later.
            int id = this.getTile(x, y, z);
            if (id > 0 && id == tileId && Tile.tiles[id] instanceof LiquidTile) {
                Tile.tiles[id].tick((Level) (Object) this, x, y, z, this.random);
            }
            return;
        }
        if (ACMod.chunkIsDecorating) {
            return;
        }

        var entry = new TickNextTickData(x, y, z, tileId);
        if (tileId > 0) {
            entry.delay((long) delay + this.levelData.getTime());
        }
        if (this.tickNextTickSet.add(entry)) {
            this.tickNextTickList.add(entry);
        }
    }

    @Overwrite
    public void addToTickNextTick(int x, int y, int z, int tileId, int delay) {
        this.ac$addToTickNextTick(x, y, z, tileId, delay, 8);
    }

    @Overwrite
    public void checkSession() {
        if (this.levelIo != null) {
            this.levelIo.checkSession();
        }
        else {
            this.mapHandler.checkSession();
        }
    }

    @Unique
    private void DoSnowModUpdate() {
        if (this.isClientSide) {
            return;
        }

        if (this.coordOrder == null) {
            this.initCoordOrder();
        }
        int[] coordOrder = this.coordOrder;

        for (Player player : this.players) {
            int pX = Mth.floor(player.x / 16.0D);
            int pZ = Mth.floor(player.z / 16.0D);
            int range = 9;

            for (int x = -range; x <= range; ++x) {
                int t = x + (int) this.getTime();
                for (int z = -range; z <= range; ++z) {
                    int hash = t + z * 2;
                    if (hash % 14 != 0 || !this.hasChunk(x + pX, z + pZ)) {
                        continue;
                    }
                    hash /= 14;
                    int hX = x + pX;
                    int hZ = z + pZ;
                    hash += hX * hX * 3121 + hX * 45238971 + hZ * hZ * 418711 + hZ * 13761;
                    int order = coordOrder[Math.abs(hash) % coordOrder.length];
                    int bX = hX * 16 + order % 16;
                    int bZ = hZ * 16 + order / 16;
                    this.SnowModUpdate(bX, bZ);
                }
            }
        }
    }

    @Unique
    public boolean SnowModUpdate(int x, int z) {
        int y = Math.max(0, this.getTopSolidBlock(x, z));

        int idDown = this.getTile(x, y - 1, z);
        if (this.getTemperatureValue(x, z) < 0.5f) {
            if (!this.isEmptyTile(x, y, z)) {
                return false;
            }
            if (idDown != 0 && Tile.tiles[idDown].isSolidRender()) {
                if (!this.getMaterial(x, y - 1, z).blocksMotion()) {
                    return false;
                }
                if (this.getBrightness(LightLayer.BLOCK, x, y, z) > 11) {
                    return false;
                }
                this.setTile(x, y, z, Tile.SNOW_LAYER.id);
            }
            else if (idDown == Tile.FLOWING_WATER.id && this.getData(x, y - 1, z) == 0) {
                if (this.getBrightness(LightLayer.BLOCK, x, y, z) > 11) {
                    return false;
                }
                this.setTile(x, y - 1, z, Tile.ICE.id);
            }
            return true;
        }

        int id = this.getTile(x, y, z);
        if (id == Tile.SNOW_LAYER.id) {
            this.setTile(x, y, z, 0);
            return true;
        }
        else if (idDown == Tile.SNOW.id) {
            this.setTile(x, y - 1, z, Tile.SNOW_LAYER.id);
            return true;
        }
        else if (idDown == Tile.ICE.id) {
            this.setTile(x, y - 1, z, Tile.FLOWING_WATER.id);
            return true;
        }
        return false;
    }

    @Override
    public boolean cancelBlockUpdate(TickNextTickData entry) {
        return this.tickNextTickSet.remove(entry);
    }

    @Override
    public void loadMapMusic() {
        this.musicList.clear();

        File musicDir = new File(this.levelDir, "music");
        File[] files = musicDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isFile() && file.getName().endsWith(".ogg")) {
                    String fileName = file.getName().toLowerCase();
                    String name = String.format("music/%s", fileName);
                    Minecraft.instance.soundEngine.addStreaming(name, file);

                    String musicName = String.format("music.%s", fileName.replace(".ogg", ""));
                    this.musicList.add(musicName);
                }
            }
        }

        // TODO: play after level is initialized
        String playingMusic = ((ExWorldProperties) this.levelData).getPlayingMusic();
        if (!playingMusic.isEmpty()) {
            var level = (Level) (Object) this;
            ((ExSoundHelper) Minecraft.instance.soundEngine).playMusicFromStreaming(level, playingMusic, 0, 0);
        }
    }

    public void loadMapSounds() {
        this.soundList.clear();

        File soundDir = new File(this.levelDir, "sound");
        File[] files = soundDir.listFiles();
        if (files == null) {
            return;
        }

        for (File file : files) {
            if (file.isFile() && file.getName().endsWith(".ogg")) {
                String fileName = file.getName().toLowerCase();
                String name = String.format("sound/%s", fileName);
                Minecraft.instance.soundEngine.add(name, file);

                String soundName = String.format("sound.%s", fileName.replace(".ogg", ""));
                this.soundList.add(soundName);
            }
        }
    }

    public void loadSoundOverrides() {
        // TODO: unload sounds?

        Minecraft.instance.bgLoader.forceReload();
        File var1 = new File(this.levelDir, "soundOverrides");
        if (var1.exists()) {
            Minecraft.instance.bgLoader.loadAll(var1, "");
        }
    }

    @Override
    public void loadBrightness() {
        // TODO: add brightness control per dimension
        float[] dimBrightness = ((ExWorldProperties) this.levelData).getBrightness().clone();
        float[] lightTable = new float[dimBrightness.length];
        float baseValue = 0.05F; // TODO: based on dimension

        float ofBrightness = ((ExGameOptions) Minecraft.instance.options).ofBrightness();
        float factor = 3.0F * (1.0F - ofBrightness);

        for (int i = 0; i < lightTable.length; ++i) {
            float original = LightHelper.solveLightValue(dimBrightness[i], 3.0F, 0.05F);
            lightTable[i] = LightHelper.calculateLight(original, factor, baseValue);
        }

        AoHelper.setLightLevels(lightTable[0], lightTable[1]);

        System.arraycopy(lightTable, 0, this.dimension.brightnessRamp, 0, lightTable.length);
    }

    @Override
    public void close() {
        this.script.close();
    }

    @Override
    public Entity getEntityByID(int id) {
        for (Entity entity : this.entities) {
            if (entity.id == id) {
                return entity;
            }
        }
        return null;
    }

    @Override
    public float getFogStart(float start, float deltaTime) {
        var props = (ExWorldProperties) this.levelData;
        if (props.isOverrideFogDensity()) {
            if (this.fogDensityOverridden) {
                return props.getFogStart();
            }
            return deltaTime * props.getFogStart() + (1.0F - deltaTime) * start;
        }
        return start;
    }

    @Override
    public float getFogEnd(float end, float deltaTime) {
        var props = (ExWorldProperties) this.levelData;
        if (props.isOverrideFogDensity()) {
            if (this.fogDensityOverridden) {
                return props.getFogEnd();
            }
            return deltaTime * props.getFogEnd() + (1.0F - deltaTime) * end;
        }
        return end;
    }

    @Override
    public float getTemperatureValue(int x, int z) {
        if (outOfBounds(x, z)) {
            return 0.0f;
        }
        var chunk = (ExChunk) this.getChunk(x >> 4, z >> 4);
        float tempValue = chunk.getTemperatureValue(x & 15, z & 15);
        float tempOffset = ((ExWorldProperties) this.levelData).getTempOffset();
        return tempValue + tempOffset;
    }

    @Override
    public void setTemperatureValue(int x, int z, float value) {
        if (outOfBounds(x, z)) {
            return;
        }
        var chunk = (ExChunk) this.getChunk(x >> 4, z >> 4);
        chunk.setTemperatureValue(x & 15, z & 15, value);
    }

    @Override
    public void resetCoordOrder() {
        this.coordOrder = null;
    }

    @Unique
    private void initCoordOrder() {
        var rng = new Random(this.getTime());
        this.coordOrder = new int[256];

        int i = 0;
        while (i < 256) {
            this.coordOrder[i] = i++;
        }

        for (i = 0; i < 255; ++i) {
            int var3 = rng.nextInt(256 - i);
            int var4 = this.coordOrder[i];
            this.coordOrder[i] = this.coordOrder[i + var3];
            this.coordOrder[i + var3] = var4;
        }
    }

    @Override
    public File getLevelDir() {
        return this.levelDir;
    }

    @Override
    public @Nullable File getSaveDir() {
        return this.levelIo instanceof LevelStorage storage ? storage.getFolder() : null;
    }

    @Override
    public String[] getScriptFiles() {
        String[] names = this.scriptHandler.getFileNames();
        Arrays.sort(names);
        return names;
    }

    @Override
    public float getTimeOfDay() {
        return (float) ((ExWorldProperties) this.levelData).getTimeOfDay();
    }

    @Override
    public void setTimeOfDay(long value) {
        ((ExWorldProperties) this.levelData).setTimeOfDay((float) value);
    }

    @Override
    public float getSpawnYaw() {
        return ((ExWorldProperties) this.levelData).getSpawnYaw();
    }

    @Override
    public void setSpawnYaw(float value) {
        ((ExWorldProperties) this.levelData).setSpawnYaw(value);
    }

    @Override
    public AC_UndoStack getUndoStack() {
        return this.undoStack;
    }

    @Override
    public ArrayList<String> getMusicList() {
        return this.musicList;
    }

    @Override
    public ArrayList<String> getSoundList() {
        return this.soundList;
    }

    @Override
    public AC_TriggerManager getTriggerManager() {
        return this.triggerManager;
    }

    @Override
    public Script getScript() {
        return this.script;
    }

    @Override
    public AC_JScriptHandler getScriptHandler() {
        return this.scriptHandler;
    }

    @Override
    public AC_MusicScripts getMusicScripts() {
        return this.musicScripts;
    }

    @Override
    public Scriptable getScope() {
        return this.scope;
    }

    @Override
    public ArrayList<CollisionList> getCollisionDebugLists() {
        return this.collisionDebugLists;
    }

    @Override
    public ArrayList<RayDebugList> getRayDebugLists() {
        return this.rayDebugLists;
    }
}
