package dev.adventurecraft.awakening.extension.client.entity.player;

import com.mojang.brigadier.CommandDispatcher;
import dev.adventurecraft.awakening.common.ServerCommandSource;

public interface ExAbstractClientPlayerEntity {

    void displayGUIPalette();

    CommandDispatcher<ServerCommandSource> getCommandDispatcher();

    /**
     * Runs a message that is one of this player's commands.
     *
     * @return whether it was one
     */
    boolean ac$runCommand(String message);

    ServerCommandSource createCommandSource();
}
