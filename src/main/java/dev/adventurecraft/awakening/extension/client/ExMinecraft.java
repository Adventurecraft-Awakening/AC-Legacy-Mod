package dev.adventurecraft.awakening.extension.client;

import dev.adventurecraft.awakening.client.gl.GLDevice;
import dev.adventurecraft.awakening.client.renderer.BlockAllocator;
import dev.adventurecraft.awakening.common.AC_CutsceneCamera;
import dev.adventurecraft.awakening.common.WorldGenProperties;
import dev.adventurecraft.awakening.common.gui.AC_GuiStore;

import java.io.File;
import java.net.URL;
import java.util.concurrent.Executor;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;

public interface ExMinecraft {

    Level getWorld(String saveName, long seed, String mapName, WorldGenProperties worldGenProps);

    void startWorld(String worldName, String saveName, long seed, String mapName);

    File getWorldFolder(String worldName);

    String getMapUsed(String worldName);

    void saveMapUsed(String worldName, String mapName);

    /** Takes the screenshot that the list of worlds shows next to the open save. */
    void saveLevelIcon();

    void loadSoundFromDir(String id, URL url);

    double getFrameTime();

    void updateStoreGUI();

    /**
     * Runs the shortcut on F1 or F3 to F5, which work in the game and in menus. Without a world
     * only F3 does anything.
     *
     * @return whether the key was one of them.
     */
    boolean ac$pressFunctionKey(int eventKey);

    boolean isCameraActive();

    void setCameraActive(boolean value);

    boolean isCameraPause();

    void setCameraPause(boolean value);

    AC_CutsceneCamera getCutsceneCamera();

    void setCutsceneCamera(AC_CutsceneCamera value);

    AC_CutsceneCamera getActiveCutsceneCamera();

    void setActiveCutsceneCamera(AC_CutsceneCamera value);

    Mob getCutsceneCameraEntity();

    AC_GuiStore getStoreGUI();

    GLDevice getGlDevice();

    BlockAllocator getChunkBlockAllocator();

    /**
     * Runs tasks on the main thread: at once when called there, otherwise in the next frame.
     */
    Executor getMainExecutor();
}
