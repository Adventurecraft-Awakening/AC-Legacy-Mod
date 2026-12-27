package dev.adventurecraft.awakening.world;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameRulesTest {

    @Test
    void newMapsGetTheNewBehavior() {
        assertTrue(new GameRules().find(GameRules.ENTITY_DESCRIPTION_HITBOX).getBool());
        assertFalse(new GameRules().find(GameRules.SPAWNER_UPDATE_WITHOUT_MOBS).getBool());
    }

    @Test
    void existingMapsKeepTheOldBehavior() {
        var rules = new GameRules();
        rules.useOldValues();
        assertFalse(rules.find(GameRules.ENTITY_DESCRIPTION_HITBOX).getBool());
        assertTrue(rules.find(GameRules.SPAWNER_UPDATE_WITHOUT_MOBS).getBool());
        // The rules are copies, so other maps are not affected.
        assertTrue(new GameRules().find(GameRules.ENTITY_DESCRIPTION_HITBOX).getBool());
    }

    @Test
    void rulesWithoutAnOldValueKeepTheirDefault() {
        var rules = new GameRules();
        rules.useOldValues();
        for (GameRules.Key<?> key : rules.keySet()) {
            if (key != GameRules.ENTITY_DESCRIPTION_HITBOX && key != GameRules.SPAWNER_UPDATE_WITHOUT_MOBS) {
                assertEquals(value(new GameRules(), key), value(rules, key), key.id());
            }
        }
    }

    private static <R extends GameRules.Rule<R>> Object value(GameRules rules, GameRules.Key<R> key) {
        return rules.find(key).get();
    }
}
