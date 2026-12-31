package dev.adventurecraft.awakening.client.gui;

import dev.adventurecraft.awakening.js.CodeSite;
import dev.adventurecraft.awakening.js.ScopeInspector.Parameter;
import dev.adventurecraft.awakening.js.ScopeInspector.Signature;
import dev.adventurecraft.awakening.js.TypeLabel;
import org.junit.jupiter.api.Test;
import org.mozilla.javascript.ast.Name;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CallHintTest {

    private static final List<Signature> OVERLOADS = List.of(signature(), signature("a"), signature("a", "b", "c"));

    private final CallHint hint = new CallHint();

    private static Signature signature(String... names) {
        var parameters = Arrays.stream(names).map(name -> new Parameter(TypeLabel.NONE, name)).toList();
        return new Signature(parameters, TypeLabel.NONE);
    }

    private void type(String function, int argument, int count) {
        this.type(0, function, argument, count);
    }

    private void type(int start, String function, int argument, int count) {
        this.hint.update(new CodeSite.Call(new Name(start, function), argument, count), OVERLOADS, TypeLabel.NONE);
    }

    private void check(String counter, String text) {
        assertEquals(counter, this.hint.getCounter());
        assertEquals(text, this.hint.getText().text());
    }

    @Test
    void selectsTheFirstWithEnoughParameters() {
        this.type("f", 0, 0);
        this.check("1/3", "f()");
        this.type("f", 0, 1);
        this.check("2/3", "f(a)");
        this.type("f", 1, 2);
        this.check("3/3", "f(a, b, c)");
        this.type("f", 0, 2); // The cursor went back.
        this.check("3/3", "f(a, b, c)");
        this.type("f", 8, 9);
        this.check("3/3", "f(a, b, c)");
    }

    @Test
    void keepsWhatWasPickedInTheSameCall() {
        this.type("f", 0, 0);
        assertTrue(this.hint.moveSelection(-1));
        this.check("3/3", "f(a, b, c)");
        this.type("f", 0, 1);
        this.check("3/3", "f(a, b, c)");
        assertTrue(this.hint.moveSelection(1));
        this.type("f", 1, 2);
        this.check("1/3", "f()");
        this.type("g", 0, 1);
        this.check("2/3", "g(a)");
    }

    @Test
    void staysDismissedInTheSameArgument() {
        assertFalse(this.hint.dismiss());
        this.type("f", 0, 0);
        assertTrue(this.hint.dismiss());
        this.type("f", 0, 1);
        assertNull(this.hint.getText());
        assertFalse(this.hint.moveSelection(1)); // So that the keys reach the history of chat.
        assertFalse(this.hint.dismiss());
        this.type(2, "f", 0, 0); // f(f(
        this.check("1/3", "f()");
        assertTrue(this.hint.dismiss());
        this.type("f", 1, 2);
        this.check("3/3", "f(a, b, c)");
    }
}
