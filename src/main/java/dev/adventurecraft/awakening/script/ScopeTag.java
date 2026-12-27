package dev.adventurecraft.awakening.script;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.extension.nbt.ExCompoundTag;
import net.minecraft.nbt.CompoundTag;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.Undefined;
import org.mozilla.javascript.Wrapper;

import java.util.ArrayDeque;
import java.util.Deque;

public class ScopeTag {

    /** The key of an array's length, next to its elements. Loading sets it like any other property. */
    private static final String ARRAY_LENGTH_KEY = "Integer_length";

    public static CompoundTag getTagFromScope(Scriptable scriptable) {
        return getTagFromScope(scriptable, new ArrayDeque<>());
    }

    /** @param parents the arrays being saved, to notice an array that contains itself */
    private static CompoundTag getTagFromScope(Scriptable scriptable, Deque<NativeArray> parents) {
        var tag = new CompoundTag();
        for (Object key : scriptable.getIds()) {
            String name = key.toString();
            Object value = key instanceof Integer index
                ? scriptable.get(index, scriptable)
                : scriptable.get(name, scriptable);
            if (value == scriptable && parents.isEmpty()) {
                continue; // Rhino's "global", which is the global scope itself.
            }
            saveProperty(tag, name, value, parents);
        }
        return tag;
    }

    private static boolean isTransient(Object value) {
        Object object = value instanceof Wrapper wrapper ? wrapper.unwrap() : value;
        return object instanceof ScopeTransient || object instanceof ScopeTransient[]; // Such as spawnedEntities.
    }

    @SuppressWarnings("StatementWithEmptyBody")
    private static void saveProperty(CompoundTag tag, String name, Object value, Deque<NativeArray> parents) {
        if (value == null) {
            return;
        }

        if (value instanceof CharSequence string) {
            tag.putString("String_" + name, string.toString());
        }
        else if (value instanceof Boolean bool) {
            tag.putBoolean("Boolean_" + name, bool);
        }
        else if (value instanceof Number number) {
            double doubleValue = number.doubleValue();
            float floatValue = number.floatValue();
            if (doubleValue != (double) floatValue) {
                tag.putDouble("Double_" + name, doubleValue);
                return;
            }

            long longValue = number.longValue();
            if (floatValue != (float) longValue) {
                tag.putFloat("Float_" + name, floatValue);
                return;
            }

            int intValue = number.intValue();
            if (longValue != (long) intValue) {
                tag.putLong("Long_" + name, longValue);
                return;
            }

            short shortValue = number.shortValue();
            if (intValue != (int) shortValue) {
                tag.putInt("Integer_" + name, intValue);
                return;
            }
            tag.putShort("Short_" + name, shortValue);
        }
        else if (Undefined.isUndefined(value)) {
            // Ignore
        }
        else if (value instanceof NativeArray array && parents.stream().noneMatch(p -> p == array)) {
            parents.push(array);
            CompoundTag arrayTag = getTagFromScope(array, parents);
            parents.pop();
            arrayTag.putInt(ARRAY_LENGTH_KEY, (int) Math.min(array.getLength(), Integer.MAX_VALUE));
            tag.putTag("Array_" + name, arrayTag);
        }
        else if (value instanceof Function && parents.isEmpty()) {
            // Ignore; scripts declare their functions again.
        }
        else if (value instanceof Wrapper wrapper && wrapper.unwrap() instanceof ScopePersistent object) {
            savePersistent(tag, name, object);
        }
        else if (isTransient(value)) {
            // Ignore
        }
        else {
            logUnsupportedProp("write", name, value);
        }
    }

    private static void savePersistent(CompoundTag tag, String name, ScopePersistent object) {
        var data = new CompoundTag();
        String type = switch (object) {
            case ScriptVec3 vec -> {
                data.putDouble("x", vec.x);
                data.putDouble("y", vec.y);
                data.putDouble("z", vec.z);
                yield "Vec3";
            }
            case ScriptVec4 vec -> {
                data.putDouble("x", vec.x);
                data.putDouble("y", vec.y);
                data.putDouble("z", vec.z);
                data.putDouble("w", vec.w);
                yield "Vec4";
            }
            case ScriptVecRot rot -> {
                data.putDouble("yaw", rot.yaw);
                data.putDouble("pitch", rot.pitch);
                yield "VecRot";
            }
        };
        tag.putTag(type + "_" + name, data);
    }

    public static void loadScopeFromTag(Scriptable scriptable, CompoundTag tag) {
        ((ExCompoundTag) tag).forEach((key, val) -> {
            int indexOfSplit = key.indexOf('_');
            if (indexOfSplit == -1) {
                logUnsupportedProp("decode", key, val);
                return;
            }
            String type = key.substring(0, indexOfSplit);
            Object value = switch (type) {
                case "String" -> tag.getString(key);
                case "Boolean" -> tag.getBoolean(key);
                case "Double" -> tag.getDouble(key);
                case "Float" -> tag.getFloat(key);
                case "Long" -> tag.getLong(key);
                case "Integer" -> tag.getInt(key);
                case "Short" -> tag.getShort(key);
                case "Array" -> loadArray(scriptable, tag.getCompoundTag(key));
                case "Vec3", "Vec4", "VecRot" ->
                    Context.javaToJS(loadPersistent(type, tag.getCompoundTag(key)), scriptable);
                default -> {
                    logUnsupportedProp("read", key, val);
                    yield null;
                }
            };
            if (value != null) {
                String name = key.substring((indexOfSplit + 1));
                long index = ScriptRuntime.indexFromString(name);
                if (index >= 0 && index <= Integer.MAX_VALUE) {
                    // Scripts don't find an element that is stored under its index as text.
                    scriptable.put((int) index, scriptable, value);
                }
                else {
                    scriptable.put(name, scriptable, value);
                }
            }
        });
    }

    private static Scriptable loadArray(Scriptable scope, CompoundTag tag) {
        // The length comes first, as the elements are in no particular order.
        Scriptable array = Context.getCurrentContext().newArray(scope, tag.getInt(ARRAY_LENGTH_KEY));
        loadScopeFromTag(array, tag);
        return array;
    }

    private static ScopePersistent loadPersistent(String type, CompoundTag data) {
        return switch (type) {
            case "Vec3" -> new ScriptVec3(data.getDouble("x"), data.getDouble("y"), data.getDouble("z"));
            case "Vec4" ->
                new ScriptVec4(data.getDouble("x"), data.getDouble("y"), data.getDouble("z"), data.getDouble("w"));
            case "VecRot" -> {
                // The constructor takes floats, but scripts can set doubles.
                var rot = new ScriptVecRot(0, 0);
                rot.yaw = data.getDouble("yaw");
                rot.pitch = data.getDouble("pitch");
                yield rot;
            }
            default -> throw new IllegalArgumentException(type);
        };
    }

    private static void logUnsupportedProp(String op, String name, Object value) {
        Class<?> type = value != null ? value.getClass() : null;
        ACMod.LOGGER.warn("Unsupported {} type of property: {} = {} ({})", op, name, value, type);
    }
}
