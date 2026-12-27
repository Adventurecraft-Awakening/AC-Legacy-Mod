package dev.adventurecraft.awakening.script;

import dev.adventurecraft.awakening.ACMod;
import dev.adventurecraft.awakening.world.GameRules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;
import org.mozilla.javascript.ConstProperties;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.NativeArray;
import org.mozilla.javascript.ScriptRuntime;
import org.mozilla.javascript.Scriptable;
import org.mozilla.javascript.Undefined;
import org.mozilla.javascript.Wrapper;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

public class ScopeTag {

    /** The key of an array's length, next to its elements. */
    private static final String ARRAY_LENGTH_KEY = "Integer_length";

    /** What was warned about already, as scopes are saved again every few minutes. */
    private final Set<String> warned = new HashSet<>();

    private final BooleanSupplier extendedRule;

    /** @param extendedRule looks up {@link GameRules#EXTENDED_SCRIPT_PERSISTENCE}, which can change at any time */
    public ScopeTag(BooleanSupplier extendedRule) {
        this.extendedRule = extendedRule;
    }

    /**
     * Without the game rule, only strings, numbers and booleans are saved, as scripts of existing maps may
     * check whether a variable is missing after loading.
     */
    public CompoundTag getTagFromScope(Scriptable scriptable) {
        boolean extended = this.extendedRule.getAsBoolean();
        var tag = new CompoundTag();
        for (Object key : scriptable.getIds()) {
            String name = key.toString();
            Object value = getProperty(scriptable, key);
            // Rhino's "global" is the scope itself.
            if (value == null || value == scriptable || isTransient(value)) {
                continue;
            }
            // Scripts declare these again, and fail if a const exists already.
            if (value instanceof Function || scriptable instanceof ConstProperties consts && consts.isConst(name)) {
                continue;
            }
            if (extended) {
                this.saveExtended(tag, name, value, name, new ArrayDeque<>());
            }
            // Variables named by a number were never saved.
            else if (key instanceof Integer || !savePrimitive(tag, name, value)) {
                this.warnUnsaved(name, value, false);
            }
        }
        return tag;
    }

    private static Object getProperty(Scriptable object, Object key) {
        return key instanceof Integer index ? object.get(index, object) : object.get(key.toString(), object);
    }

    private static boolean isTransient(Object value) {
        Object object = unwrap(value);
        return object instanceof ScopeTransient || object instanceof ScopeTransient[]; // Such as spawnedEntities.
    }

    private static Object unwrap(Object value) {
        return value instanceof Wrapper wrapper ? wrapper.unwrap() : value;
    }

    /**
     * @param path    where the value is, for the warning
     * @param parents the arrays being saved, to notice an array that contains itself
     * @return false if the value can't be saved, after a warning
     */
    private boolean saveExtended(
        CompoundTag tag, String name, Object value, String path, Deque<NativeArray> parents
    ) {
        // Strings from the script API are wrapped.
        Object object = unwrap(value);
        if (object instanceof ScopePersistent persistent) {
            savePersistent(tag, name, persistent);
            return true;
        }
        if (value instanceof NativeArray array && parents.stream().noneMatch(p -> p == array)) {
            parents.push(array);
            CompoundTag arrayTag = this.saveArray(array, path, parents);
            parents.pop();
            if (arrayTag != null) {
                tag.putTag("Array_" + name, arrayTag);
            }
            return arrayTag != null;
        }
        if (savePrimitive(tag, name, object)) {
            return true;
        }
        this.warnUnsaved(path, value, true);
        return false;
    }

    /** Returns null if an element can't be saved: scripts can make a missing array again, but don't expect holes. */
    private @Nullable CompoundTag saveArray(NativeArray array, String path, Deque<NativeArray> parents) {
        var tag = new CompoundTag();
        for (Object key : array.getIds()) {
            String name = key.toString();
            Object value = getProperty(array, key);
            if (value == null) {
                tag.putBoolean("Null_" + name, true);
            }
            else if (!this.saveExtended(tag, name, value, path + "[" + name + "]", parents)) {
                return null;
            }
        }
        tag.putInt(ARRAY_LENGTH_KEY, (int) Math.min(array.getLength(), Integer.MAX_VALUE));
        return tag;
    }

    /** @return false if the value is something else */
    private static boolean savePrimitive(CompoundTag tag, String name, Object value) {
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
                return true;
            }

            long longValue = number.longValue();
            if (floatValue != (float) longValue) {
                tag.putFloat("Float_" + name, floatValue);
                return true;
            }

            int intValue = number.intValue();
            if (longValue != (long) intValue) {
                tag.putLong("Long_" + name, longValue);
                return true;
            }

            short shortValue = number.shortValue();
            if (intValue != (int) shortValue) {
                tag.putInt("Integer_" + name, intValue);
                return true;
            }
            tag.putShort("Short_" + name, shortValue);
        }
        else {
            return Undefined.isUndefined(value); // Nothing to save.
        }
        return true;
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

    @SuppressWarnings("unchecked")
    public static void loadScopeFromTag(Scriptable scriptable, CompoundTag tag) {
        ((Map<String, Tag>) tag.entries).forEach((key, val) -> {
            if (scriptable instanceof NativeArray && key.equals(ARRAY_LENGTH_KEY)) {
                return; // Set by loadArray.
            }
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
                case "Null" -> null;
                case "Array" -> loadArray(scriptable, tag.getCompoundTag(key));
                case "Vec3", "Vec4", "VecRot" ->
                    Context.javaToJS(loadPersistent(type, tag.getCompoundTag(key)), scriptable);
                default -> {
                    logUnsupportedProp("read", key, val);
                    yield Scriptable.NOT_FOUND;
                }
            };
            if (value != Scriptable.NOT_FOUND) {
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
        int length = Math.max(0, tag.getInt(ARRAY_LENGTH_KEY));
        Scriptable array = Context.getCurrentContext().newArray(scope, length);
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

    private void warnUnsaved(String path, Object value, boolean extended) {
        Object object = unwrap(value);
        // The class that scripts know: Object or Date rather than Rhino's NativeObject.
        String type = object instanceof Scriptable scriptable
            ? scriptable.getClassName()
            : object.getClass().getSimpleName();
        if (this.warned.add(path + " " + type)) {
            boolean needsRule = !extended && (object instanceof ScopePersistent || object instanceof NativeArray
                || object instanceof CharSequence || object instanceof Boolean || object instanceof Number);
            ACMod.JS_LOGGER.warn(
                "Script variable {} is lost on save: {}{}", path, type,
                needsRule ? " needs the game rule extended_script_persistence" : " can't be saved"
            );
        }
    }

    private static void logUnsupportedProp(String op, String name, Object value) {
        Class<?> type = value != null ? value.getClass() : null;
        ACMod.LOGGER.warn("Unsupported {} type of property: {} = {} ({})", op, name, value, type);
    }
}
