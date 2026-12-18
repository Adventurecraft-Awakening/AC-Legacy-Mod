package dev.adventurecraft.awakening.dom;

import org.junit.jupiter.api.Test;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnsharedPropertyTest {

    static DecimalFormat newFormat() {
        return new DecimalFormat("#,##0.###", DecimalFormatSymbols.getInstance(Locale.ROOT));
    }

    @Test
    void numberFormatIsUnshared() {
        assertTrue(Style.NUMBER_FORMAT.isUnshared());
    }

    @Test
    void aWalksStackKeepsItsCopy() {
        NumberFormat shared = newFormat();
        var stack = new StyleStack();
        stack.push(StyleRule.of(Style.NUMBER_FORMAT, shared));
        NumberFormat copy = stack.get(Style.NUMBER_FORMAT);
        assertNotSame(shared, copy);
        assertEquals(shared, copy);
        assertSame(copy, stack.get(Style.NUMBER_FORMAT));
    }

    @Test
    void eachStackHasItsOwnCopy() {
        StyleRule rule = StyleRule.of(Style.NUMBER_FORMAT, newFormat());
        var a = new StyleStack();
        var b = new StyleStack();
        a.push(rule);
        b.push(rule);
        assertNotSame(a.get(Style.NUMBER_FORMAT), b.get(Style.NUMBER_FORMAT));
    }

    @Test
    void theCopyFollowsTheValue() {
        NumberFormat outer = newFormat();
        NumberFormat inner = NumberFormat.getIntegerInstance(Locale.ROOT);
        var stack = new StyleStack();
        stack.push(StyleRule.of(Style.NUMBER_FORMAT, outer));
        stack.push(StyleRule.of(Style.NUMBER_FORMAT, inner));
        assertEquals(inner, stack.get(Style.NUMBER_FORMAT));
        stack.pop(1);
        assertEquals(outer, stack.get(Style.NUMBER_FORMAT));
        stack.pop(1);
        assertNull(stack.get(Style.NUMBER_FORMAT));
    }

    @Test
    void aResolvedStyleCopiesOnEveryRead() {
        NumberFormat shared = newFormat();
        Style style = StyleRule.of(Style.NUMBER_FORMAT, shared).resolve();
        NumberFormat first = style.get(Style.NUMBER_FORMAT);
        NumberFormat second = style.get(Style.NUMBER_FORMAT);
        assertNotSame(shared, first);
        assertNotSame(first, second);
    }

    @Test
    void threadsShareOneFormatThroughARule() throws Exception {
        StyleRule rule = StyleRule.of(Style.NUMBER_FORMAT, newFormat());
        int threads = 4;
        int count = 20_000;
        try (ExecutorService executor = Executors.newFixedThreadPool(threads)) {
            var results = new ArrayList<Future<Integer>>();
            for (int t = 0; t < threads; t++) {
                int seed = t;
                results.add(executor.submit(() -> {
                    // Each thread checks against a format of its own.
                    DecimalFormat expected = newFormat();
                    int wrong = 0;
                    for (int i = 0; i < count; i++) {
                        double value = (seed * count + i) * 1.0001;
                        String text = NumberNode.of(value).withStyle(rule).getString();
                        if (!text.equals(expected.format(value))) {
                            wrong++;
                        }
                    }
                    return wrong;
                }));
            }
            for (Future<Integer> result : results) {
                assertEquals(0, result.get());
            }
        }
    }
}
