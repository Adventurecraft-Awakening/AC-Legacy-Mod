package dev.adventurecraft.awakening.extension.world;

import dev.adventurecraft.awakening.common.WorldGenProperties;

import java.util.Map;

import dev.adventurecraft.awakening.world.GameRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;

// TODO: cache GameRules lookups

public interface ExWorldProperties {

    String AC_VERSION_TAG = "acVersion";

    int AC_VERSION_0 = 0;

    int AC_VERSION_CURRENT = 1;

    WorldGenProperties getWorldGenProps();

    CompoundTag getTriggerData();

    String getPlayingMusic();

    void setPlayingMusic(String value);

    String getPlayerName();

    void setPlayerName(String value);

    float[] getBrightness();

    float getTempOffset();

    void setTempOffset(float value);

    long getTimeOfDay();

    void addToTimeOfDay(float var1);

    void setTimeOfDay(float var1);

    float getTimeRate();

    void setTimeRate(float var1);

    boolean addReplacementTexture(String key, String value);

    void revertTextures();

    CompoundTag getTextureReplacementTags();

    void loadTextureReplacements(Level world);

    float getSpawnYaw();

    void setSpawnYaw(float value);

    boolean isOverrideFogColor();

    void setOverrideFogColor(boolean value);

    default boolean getIceMelts() {
        return this.getGameRules().find(GameRules.MELT_ICE).getBool();
    }

    default boolean getLeavesDecay() {
        return this.getGameRules().find(GameRules.DECAY_LEAVES).getBool();
    }

    default boolean getMobsBurn() {
        return this.getGameRules().find(GameRules.SUNBURN_UNDEAD).getBool();
    }

    default boolean getEntityDescriptionHitbox() {
        return this.getGameRules().find(GameRules.ENTITY_DESCRIPTION_HITBOX).getBool();
    }

    default boolean getExtendedScriptPersistence() {
        return this.getGameRules().find(GameRules.EXTENDED_SCRIPT_PERSISTENCE).getBool();
    }

    default boolean getRepeatPathReached() {
        return this.getGameRules().find(GameRules.REPEAT_PATH_REACHED).getBool();
    }

    float getFogR();

    void setFogR(float value);

    float getFogG();

    void setFogG(float value);

    float getFogB();

    void setFogB(float value);

    boolean isOverrideFogDensity();

    void setOverrideFogDensity(boolean value);

    float getFogStart();

    void setFogStart(float value);

    float getFogEnd();

    void setFogEnd(float value);

    String getOverlay();

    void setOverlay(String value);

    Map<String, String> getReplacementTextures();

    boolean isOriginallyFromAC();

    default boolean getAllowsInventoryCrafting() {
        return this.getGameRules().find(GameRules.ALLOW_INVENTORY_CRAFTING).get();
    }

    default void setAllowsInventoryCrafting(boolean value) {
        this.getGameRules().find(GameRules.ALLOW_INVENTORY_CRAFTING).set(value);
    }

    String getOnNewSaveScript();

    void setOnNewSaveScript(String value);

    String getOnLoadScript();

    void setOnLoadScript(String value);

    String getOnUpdateScript();

    void setOnUpdateScript(String value);

    CompoundTag getGlobalScope();

    void setGlobalScope(CompoundTag value);

    CompoundTag getWorldScope();

    void setWorldScope(CompoundTag value);

    CompoundTag getMusicScope();

    void setMusicScope(CompoundTag value);

    void setHudEnabled(boolean arg);

    boolean getHudEnabled();

    /** The difficulty of this map or save, or null while it follows options. */
    @Nullable Integer getDifficulty();

    void setDifficulty(int value);

    /** If players can't change the difficulty in options. */
    boolean getDifficultyLock();

    void setDifficultyLock(boolean value);

    GameRules getGameRules();

    default boolean getCanSleep() {
        return this.getGameRules().find(GameRules.ALLOW_BED).getBool();
    }

    default boolean getCanUseHoe() {
        return this.getGameRules().find(GameRules.ALLOW_HOE).getBool();
    }

    default boolean getCanUseBonemeal() {
        return this.getGameRules().find(GameRules.ALLOW_BONEMEAL).getBool();
    }
}