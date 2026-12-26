package dev.adventurecraft.awakening.world.level.chunk;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SavedEntitiesTest {

    private static CompoundTag entity(String id) {
        var pos = new ListTag();
        for (double d : new double[] {1.5, 64.0, -2.5}) {
            pos.add(new DoubleTag(d));
        }
        var tag = new CompoundTag();
        tag.putString("id", id);
        tag.putTag("Pos", pos);
        return tag;
    }

    private static CompoundTag tileEntity(String id, int x) {
        var tag = new CompoundTag();
        tag.putString("id", id);
        tag.putInt("x", x);
        tag.putInt("y", 64);
        tag.putInt("z", 3);
        return tag;
    }

    private static CompoundTag chunk(List<CompoundTag> entities, List<CompoundTag> tileEntities) {
        var entityList = new ListTag();
        entities.forEach(entityList::add);
        var tileEntityList = new ListTag();
        tileEntities.forEach(tileEntityList::add);
        var tag = new CompoundTag();
        tag.putTag("Entities", entityList);
        tag.putTag("TileEntities", tileEntityList);
        return tag;
    }

    private static List<String> ids(CompoundTag chunk, String key) {
        var ids = new ArrayList<String>();
        ListTag list = chunk.getList(key);
        for (int i = 0; i < list.size(); i++) {
            ids.add(((CompoundTag) list.get(i)).getString("id"));
        }
        return ids;
    }

    private static CompoundTag savedChunk() {
        return chunk(List.of(entity("Pig"), entity("NPC")), List.of(tileEntity("Sign", 1), tileEntity("Script", 2)));
    }

    @Test
    void entitiesNotBuiltYetAreSaved() {
        var saved = new SavedEntities(savedChunk());

        CompoundTag tag = chunk(List.of(), List.of());
        saved.appendTo(tag);
        assertEquals(List.of("Pig", "NPC"), ids(tag, "Entities"));
        assertEquals(List.of("Sign", "Script"), ids(tag, "TileEntities"));
    }

    @Test
    void builtEntitiesAreLeftToTheChunk() {
        var saved = new SavedEntities(savedChunk());
        var built = new ArrayList<String>();
        saved.build(tag -> built.add(tag.getString("id")), tag -> built.add(tag.getString("id")));
        assertEquals(List.of("Pig", "NPC", "Sign", "Script"), built);

        CompoundTag tag = chunk(List.of(), List.of());
        saved.appendTo(tag);
        assertEquals(List.of(), ids(tag, "Entities"));
        assertEquals(List.of(), ids(tag, "TileEntities"));
    }

    @Test
    void failedEntitiesAreSavedNextToTheBuiltOnes() {
        SavedEntities saved = buildFailing("NPC", "Script");

        CompoundTag tag = chunk(List.of(entity("Pig")), List.of(tileEntity("Sign", 1)));
        saved.appendTo(tag);
        assertEquals(List.of("Pig", "NPC"), ids(tag, "Entities"));
        assertEquals(List.of("Sign", "Script"), ids(tag, "TileEntities"));
    }

    @Test
    void aReplacedTileEntityIsDropped() {
        SavedEntities saved = buildFailing("Script");

        CompoundTag tag = chunk(List.of(), List.of(tileEntity("Timer", 2)));
        saved.appendTo(tag);
        assertEquals(List.of("Timer"), ids(tag, "TileEntities"));
    }

    @Test
    void describesIdAndPosition() {
        assertEquals("entity NPC at 1.5 64.0 -2.5", SavedEntities.describe(entity("NPC")));
        assertEquals("tile entity Script at 2 64 3", SavedEntities.describe(tileEntity("Script", 2)));
    }

    private static SavedEntities buildFailing(String... failing) {
        var saved = new SavedEntities(savedChunk());
        SavedEntities.Builder builder = tag -> {
            if (List.of(failing).contains(tag.getString("id"))) {
                throw new IllegalStateException("test");
            }
        };
        saved.build(builder, builder);
        return saved;
    }
}
