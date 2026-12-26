package dev.adventurecraft.awakening.world.level.chunk;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.extension.world.level.tile.ExTileEntityTile;
import dev.adventurecraft.awakening.tile.entity.AC_TileEntityMusic;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityIO;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.tile.Tile;
import net.minecraft.world.level.tile.entity.MusicTileEntity;
import net.minecraft.world.level.tile.entity.TileEntity;

import java.util.ArrayList;
import java.util.List;

/**
 * The entities and tile entities of a chunk read from disk, still as NBT. Chunks are read on IO
 * workers, but entities may only be built on the main thread: their constructors and load methods
 * use the level, its scripts and a shared id counter. So the worker leaves the tags here, and
 * {@code LevelChunk.load} builds them when the chunk enters the level.
 * <p>
 * Tags that are not built, because that failed or has not happened yet, stay here, and saving the
 * chunk writes them back.
 */
public final class SavedEntities {

    private static final String ENTITIES_TAG = "Entities";
    private static final String TILE_ENTITIES_TAG = "TileEntities";

    private List<CompoundTag> entities;
    private List<CompoundTag> tileEntities;

    @FunctionalInterface
    interface Builder {
        void build(CompoundTag tag) throws Exception;
    }

    public SavedEntities(CompoundTag chunkTag) {
        this.entities = toList(chunkTag.getList(ENTITIES_TAG));
        this.tileEntities = toList(chunkTag.getList(TILE_ENTITIES_TAG));
    }

    /** Builds everything into {@code chunk}, which must not have entered its level yet. Main thread only. */
    public void build(LevelChunk chunk) {
        this.build(
            tag -> chunk.addEntity(loadEntity(tag, chunk.level)),
            tag -> chunk.addTileEntity(loadTileEntity(tag, chunk))
        );
    }

    void build(Builder entityBuilder, Builder tileEntityBuilder) {
        this.entities = buildEach(this.entities, entityBuilder);
        this.tileEntities = buildEach(this.tileEntities, tileEntityBuilder);
    }

    /** Adds the tags that are not built to a chunk's finished save tag. */
    public void appendTo(CompoundTag chunkTag) {
        ListTag entityList = chunkTag.getList(ENTITIES_TAG);
        this.entities.forEach(entityList::add);

        // The tile makes itself a new tile entity when something asks for the missing one.
        ListTag tileEntityList = chunkTag.getList(TILE_ENTITIES_TAG);
        List<CompoundTag> present = toList(tileEntityList);
        this.tileEntities.removeIf(tag -> {
            boolean replaced = present.stream().anyMatch(other -> isSameTile(tag, other));
            if (replaced) {
                ACMod.LOGGER.warn("Dropping saved {}, which failed to load and was replaced", describe(tag));
            }
            return replaced;
        });
        this.tileEntities.forEach(tileEntityList::add);
    }

    /** Returns the tags that failed to build. */
    private static List<CompoundTag> buildEach(List<CompoundTag> tags, Builder builder) {
        var failed = new ArrayList<CompoundTag>();
        for (CompoundTag tag : tags) {
            try {
                builder.build(tag);
            }
            catch (Exception e) {
                ACMod.LOGGER.error("Failed to load {}; keeping its saved data", describe(tag), e);
                failed.add(tag);
            }
        }
        return failed;
    }

    /** {@code EntityIO.loadStatic}, but throws instead of skipping the entity. */
    private static Entity loadEntity(CompoundTag tag, Level level) throws ReflectiveOperationException {
        var type = (Class<?>) EntityIO.idClassMap.get(tag.getString("id"));
        if (type == null) {
            throw new IllegalArgumentException("Unknown entity id");
        }
        var entity = (Entity) type.getConstructor(Level.class).newInstance(level);
        entity.load(tag);
        return entity;
    }

    /**
     * {@code TileEntity.loadStatic}, but throws instead of skipping, and sets the level before loading.
     * Also throws for an entity that belongs to another tile, which some maps have: tiles cast their
     * entity to the type they make.
     */
    private static TileEntity loadTileEntity(CompoundTag tag, LevelChunk chunk) throws ReflectiveOperationException {
        var type = (Class<?>) TileEntity.idClassMap.get(tag.getString("id"));
        if (type == null) {
            throw new IllegalArgumentException("Unknown tile entity id");
        }

        Tile tile = Tile.tiles[chunk.getTile(tag.getInt("x") & 15, tag.getInt("y"), tag.getInt("z") & 15)];
        Class<?> tileType = tile instanceof ExTileEntityTile entityTile ? entityTile.ac$tileEntityType() : null;
        if (type == AC_TileEntityMusic.class && tileType == MusicTileEntity.class) {
            // Vanilla's id for note blocks, "Music", is that of AC's music block here.
            type = tileType;
        }
        if (tileType != null && !tileType.isAssignableFrom(type)) {
            throw new IllegalArgumentException("The tile there is another one: " + tile.getName() + " (#" + tile.id + ")");
        }

        var entity = (TileEntity) type.getConstructor().newInstance();
        entity.level = chunk.level;
        entity.load(tag);
        return entity;
    }

    private static boolean isSameTile(CompoundTag a, CompoundTag b) {
        return a.getInt("x") == b.getInt("x") && a.getInt("y") == b.getInt("y") && a.getInt("z") == b.getInt("z");
    }

    private static List<CompoundTag> toList(ListTag list) {
        var tags = new ArrayList<CompoundTag>(list.size());
        for (int i = 0; i < list.size(); i++) {
            tags.add((CompoundTag) list.get(i));
        }
        return tags;
    }

    /** The id and position, for the log. */
    static String describe(CompoundTag tag) {
        String id = tag.getString("id");
        ListTag pos = tag.getList("Pos");
        if (pos.size() == 3 && pos.get(0) instanceof DoubleTag x && pos.get(1) instanceof DoubleTag y &&
            pos.get(2) instanceof DoubleTag z) {
            return "entity " + id + " at " + x.data + " " + y.data + " " + z.data;
        }
        return "tile entity " + id + " at " + tag.getInt("x") + " " + tag.getInt("y") + " " + tag.getInt("z");
    }
}
