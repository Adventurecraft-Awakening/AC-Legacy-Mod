import dev.adventurecraft.awakening.script.Script;
import dev.adventurecraft.awakening.script.ScriptVec3;
import org.mozilla.javascript.Context;
import org.mozilla.javascript.ContextFactory;
import org.mozilla.javascript.Function;
import org.mozilla.javascript.ScriptableObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.IntConsumer;

/**
 * What the class shutter of scripts costs when Rhino wraps a Java object, for several versions of Rhino.
 * Since 1.9.3, Rhino asks the shutter for every wrapper, and not only for the first one of a class.
 * <p>
 * Each version runs with the mod's shutter and without one, in a new JVM each time. The cost of the shutter is the
 * difference between those two, which leaves out what else changed between the versions.
 * <p>
 * Usage: java -cp {@code <rhino jar>:<mod classes and libraries>} scripts/ClassShutterBench.java
 * {@code <rounds> <mod classes and libraries> <rhino jar>...}
 */
public class ClassShutterBench {

    private static final String SOURCE = "scripts/ClassShutterBench.java";
    private static final long WARMUP_NS = 400_000_000L;
    private static final int SAMPLES = 7;
    private static final long SAMPLE_NS = 50_000_000L;

    static Object sink;

    public static void main(String[] args)
        throws Exception {
        if (args[0].equals("child")) {
            runChild(args[1].equals("shutter"));
            return;
        }

        int rounds = Integer.parseInt(args[0]);
        List<String> jars = Arrays.asList(args).subList(2, args.length);
        var runs = new ArrayList<String[]>();
        for (String jar : jars) {
            runs.add(new String[] {jar, "shutter"});
            runs.add(new String[] {jar, "open"});
        }

        // Workload, then version and mode, to one time per round.
        var times = new TreeMap<String, Map<String, List<Double>>>();
        for (int round = 0; round < rounds; round++) {
            for (String[] run : round % 2 == 0 ? runs : runs.reversed()) {
                for (String line : fork(run[0] + File.pathSeparator + args[1], run[1])) {
                    String[] parts = line.split("\t");
                    times.computeIfAbsent(parts[2], k -> new TreeMap<>())
                        .computeIfAbsent(parts[0] + " " + parts[1], k -> new ArrayList<>())
                        .add(Double.valueOf(parts[3]));
                }
            }
        }

        times.forEach((workload, byRun) -> {
            System.out.println(workload + ", ns per operation: median (min to max) of " + rounds + " JVMs");
            byRun.forEach((run, values) -> {
                values.sort(null);
                System.out.printf("  %-24s %7.1f (%.1f to %.1f)%n",
                    run, median(values), values.getFirst(), values.getLast());
            });
        });
    }

    private static List<String> fork(String classPath, String mode)
        throws Exception {
        String java = ProcessHandle.current().info().command().orElseThrow();
        Process process = new ProcessBuilder(
            java, "-XX:+UseCompactObjectHeaders", "-Xms1g", "-Xmx1g", "-cp", classPath, SOURCE, "child", mode)
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .start();
        List<String> lines = process.inputReader().lines().toList();
        if (process.waitFor() != 0) {
            throw new IllegalStateException("Failed with " + classPath);
        }
        return lines;
    }

    private static void runChild(boolean hasShutter) {
        ContextFactory factory = hasShutter ? new Script.CustomContextFactory() : new ContextFactory();
        try (Context cx = factory.enterContext()) {
            // As the mod's factory does.
            cx.setLanguageVersion(Context.VERSION_ECMASCRIPT);
            cx.setInterpretedMode(true);

            var scope = cx.initSafeStandardObjects(null, false);
            var vector = new ScriptVec3(1.0, 2.0, 3.0);
            ScriptableObject.putProperty(scope, "a", Context.javaToJS(vector, scope));
            ScriptableObject.putProperty(scope, "b", Context.javaToJS(new ScriptVec3(0.0), scope));

            var workloads = new TreeMap<String, IntConsumer>();
            workloads.put("wrap a ScriptVec3", n -> {
                for (int i = 0; i < n; i++) {
                    sink = Context.javaToJS(vector, scope);
                }
            });
            // Not in the script package, so the shutter looks it up in its set.
            workloads.put("wrap a String", n -> {
                for (int i = 0; i < n; i++) {
                    sink = cx.getWrapFactory().wrapAsJavaObject(cx, scope, "text", String.class);
                }
            });
            workloads.put("script: a.add(b), wraps its result", loop(cx, scope, "a.add(b)"));
            workloads.put("script: a.x, wraps nothing", loop(cx, scope, "a.x"));

            // All before the first sample, so that they have the same profile for the JIT.
            workloads.values().forEach(workload -> measure(workload, WARMUP_NS));
            workloads.forEach((name, workload) -> {
                var samples = new ArrayList<Double>();
                for (int i = 0; i < SAMPLES; i++) {
                    samples.add(measure(workload, SAMPLE_NS));
                }
                samples.sort(null);
                System.out.printf("%s\t%s\t%s\t%s%n",
                    cx.getImplementationVersion(), hasShutter ? "shutter" : "open", name, median(samples));
            });
        }
    }

    private static IntConsumer loop(Context cx, ScriptableObject scope, String code) {
        String source = "(function(n) { for (var i = 0; i < n; i++) { " + code + "; } })";
        var function = (Function) cx.evaluateString(scope, source, "bench", 1, null);
        return n -> function.call(cx, scope, scope, new Object[] {n});
    }

    /** Nanoseconds per operation, from batches that run for at least the given time. */
    private static double measure(IntConsumer workload, long minNs) {
        int batch = 10_000;
        long count = 0;
        long start = System.nanoTime();
        long elapsed;
        do {
            workload.accept(batch);
            count += batch;
            elapsed = System.nanoTime() - start;
        } while (elapsed < minNs);
        return elapsed / (double) count;
    }

    private static double median(List<Double> sorted) {
        int middle = sorted.size() / 2;
        return sorted.size() % 2 == 1
            ? sorted.get(middle)
            : (sorted.get(middle - 1) + sorted.get(middle)) / 2.0;
    }
}
