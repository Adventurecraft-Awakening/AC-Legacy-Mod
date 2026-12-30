package dev.adventurecraft.awakening.script;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Checks that the getters of the script API only read, since chat runs them to show values while a line is typed. They
 * may only call constructors and other getters. What those do isn't checked.
 */
class ScriptGetterTest {

    private static final String GETTER = "(get|is)\\p{Lu}.*";
    /** Constructors, getters, and methods that only read despite their name. */
    private static final String HARMLESS = GETTER + "|<init>|onLadder|displayFireAnimation|keySet";

    /** Finds what may change something in the methods of the API with the name, whose descriptor starts as given. */
    private static List<String> findWrites(String name, String descriptor) throws Exception {
        var writes = new ArrayList<String>();
        Path root = Path.of(Script.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        try (var files = Files.newDirectoryStream(root.resolve("dev/adventurecraft/awakening/script"), "*.class")) {
            for (Path file : files) {
                var type = new ClassNode();
                new ClassReader(Files.readAllBytes(file)).accept(type, 0);
                for (MethodNode method : type.methods) {
                    if (!method.name.matches(name) || !method.desc.startsWith(descriptor) ||
                        type.name.endsWith("/Script")) { // Not given to scripts.
                        continue;
                    }
                    for (AbstractInsnNode insn : method.instructions) {
                        int opcode = insn.getOpcode();
                        boolean isWrite = opcode == Opcodes.PUTFIELD || opcode == Opcodes.PUTSTATIC ||
                            (opcode >= Opcodes.IASTORE && opcode <= Opcodes.SASTORE);
                        if (isWrite || (insn instanceof MethodInsnNode call && !call.name.matches(HARMLESS))) {
                            writes.add(type.name + "." + method.name);
                        }
                    }
                }
            }
        }
        return writes;
    }

    @Test
    void gettersOnlyRead() throws Exception {
        assertEquals(List.of(), findWrites(GETTER, "()"));
        assertFalse(findWrites("set\\p{Lu}.*", "(").isEmpty(), "found no writes in setters either");
    }
}
