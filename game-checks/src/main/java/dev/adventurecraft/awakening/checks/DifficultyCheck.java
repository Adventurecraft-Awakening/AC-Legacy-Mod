package dev.adventurecraft.awakening.checks;

import net.minecraft.client.Option;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.OptionButton;
import net.minecraft.client.gui.screens.OptionsScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.lwjgl.input.Mouse;

import static dev.adventurecraft.awakening.checks.ChatCheck.*;

/** Checks the difficulty of a save: its button, scripts that set or lock it, and a reload. Runs as a part of {@link ChatCheck}. */
final class DifficultyCheck {

    /** Needs an open save without a difficulty. It is open again afterwards. */
    static void addSteps() {
        once(() -> mc.options.difficulty = 1);
        difficultyIs(1, 1, "a save without a difficulty follows the options");

        send("/eval world.difficultyLock = true");
        once(() -> mc.options.difficulty = 2);
        difficultyIs(1, 2, "a lock keeps the difficulty");
        send("/eval world.difficultyLock = false");
        once(() -> mc.options.difficulty = 1);

        once(() -> {
            var button = openOptions();
            press(button.id);
            expect(button.message.endsWith("Normal"), "the button shows the new difficulty", button.message);
        });
        difficultyIs(2, 1, "the button changes only the save");

        send("/eval world.difficulty = 3");
        difficultyIs(3, 1, "a script changes only the save");
        send("/eval world.difficulty = 4");
        message("a wrong difficulty", "must be from 0 to 3");
        difficultyIs(3, 1, "a wrong difficulty changes nothing");

        send("/eval world.difficultyLock = true");
        once(() -> {
            var button = openOptions();
            press(button.id);
            expect(!button.active && button.message.endsWith("Hard"), "a script locks the button", button.message);
        });
        hover();
        shot("locked difficulty");
        difficultyIs(3, 1, "the locked button changes nothing");

        quit();
        title();
        once(() -> {
            var button = openOptions();
            expect(button.active && button.message.endsWith("Easy"), "the title screen has the one of the options", button.message);
        });
        hover();
        shot("difficulty in the title screen");

        once(() -> mc.setScreen(new TitleScreen()));
        once(() -> mc.selectLevel(SAVE, SAVE, 0));
        inWorld("the same save");
        difficultyIs(3, 1, "the difficulty is saved");
        once(() -> expect(!openOptions().active, "the lock is saved", ""));
    }

    private static void difficultyIs(int level, int options, String what) {
        waitTicks(2); // Each tick sets the one of the level.
        once(() -> expect(
            mc.level.difficulty == level && mc.options.difficulty == options,
            what,
            mc.level.difficulty + ", options: " + mc.options.difficulty));
    }

    /** Opens the options, and returns the button for the difficulty. */
    private static Button openOptions() {
        mc.setScreen(new OptionsScreen(null, mc.options));
        for (Object o : mc.screen.buttons) {
            if (o instanceof OptionButton b && b.getOption() == Option.DIFFICULTY) return b;
        }
        throw new IllegalStateException("no button for the difficulty");
    }

    /** Long enough for the tooltip. */
    private static void hover() {
        once(() -> Mouse.setCursorPosition(mc.width / 2 - 100, mc.height - 275));
        waitTicks(20);
        drawn();
    }
}
