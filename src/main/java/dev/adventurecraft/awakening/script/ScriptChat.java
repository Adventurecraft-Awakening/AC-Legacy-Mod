package dev.adventurecraft.awakening.script;

import dev.adventurecraft.awakening.dom.Node;
import dev.adventurecraft.awakening.extension.client.gui.ExInGameHud;
import net.minecraft.client.Minecraft;

public class ScriptChat implements ScopeTransient {

    public void print(String var1, Object... var2) {
        var1 = String.format(var1, var2);
        ((ExInGameHud) Minecraft.instance.gui).addMessage(Node.text(var1));
    }
}
