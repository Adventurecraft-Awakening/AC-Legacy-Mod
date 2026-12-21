import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.TreeMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Summarizes CPU samples (jdk.ExecutionSample) from a JFR recording, streaming it instead of
 * converting it to JSON first (a few minutes at 1 ms sampling is several GiB of JSON).
 * <p>
 * Prints sample counts per thread group, then for threads whose name starts with the given prefix:
 * the methods with the most inclusive and self time, and self time by line. With a focus method it
 * also splits that method's inclusive time by its own line, by the method it called and by its caller.
 * <p>
 * Usage: java scripts/JfrProfile.java [--top=N] [--from=S] [--to=S] [--buckets=S] [--native] <recording.jfr>
 * <thread name prefix> [focus method name]
 * <p>
 * {@code --top=N} sets how many inclusive methods to list (default 20). The focus method is a method name
 * ({@code sort}) or a simple class name and method ({@code Arrays.sort}); the innermost match is used.
 * {@code --from} and {@code --to} keep only samples in that many seconds since the first sample of the
 * kind being read (the thread group counts follow the same window).
 * {@code --buckets=S} also prints the thread's samples per S seconds, and the focus method's share.
 * {@code --native} reads jdk.NativeMethodSample instead: threads in native code, such as a GL driver
 * call, which execution samples miss (every 20 ms with settings=profile).
 * <p>
 * Line numbers of mixin-merged methods are those of the merged class, not of the mixin source.
 * Record with -XX:+UnlockDiagnosticVMOptions -XX:+DebugNonSafepoints for accurate lines.
 */
public class JfrProfile {

    public static void main(String[] args)
        throws IOException {
        int top = 20;
        double from = 0;
        double to = Double.POSITIVE_INFINITY;
        double bucketSeconds = 0;
        String eventName = "jdk.ExecutionSample";
        while (args.length > 0 && args[0].startsWith("--")) {
            String arg = args[0];
            String value = arg.substring(arg.indexOf('=') + 1);
            if (arg.startsWith("--top=")) {
                top = Integer.parseInt(value);
            }
            else if (arg.startsWith("--from=")) {
                from = Double.parseDouble(value);
            }
            else if (arg.startsWith("--to=")) {
                to = Double.parseDouble(value);
            }
            else if (arg.equals("--native")) {
                eventName = "jdk.NativeMethodSample";
            }
            else if (arg.startsWith("--buckets=")) {
                bucketSeconds = Double.parseDouble(value);
            }
            else {
                System.err.println("unknown option: " + arg);
                System.exit(2);
            }
            args = java.util.Arrays.copyOfRange(args, 1, args.length);
        }
        if (args.length < 2) {
            System.err.println("usage: java scripts/JfrProfile.java [--top=N] [--from=S] [--to=S] [--buckets=S] [--native] <recording.jfr> <thread prefix> [focus method]");
            System.exit(2);
        }
        Path file = Path.of(args[0]);
        Instant start = firstSample(file, eventName);
        String threadPrefix = args[1];
        String focus = args.length > 2 ? args[2] : null;

        var threadGroups = new HashMap<String, Integer>();
        var inclusive = new HashMap<String, Integer>();
        var self = new HashMap<String, Integer>();
        var selfLine = new HashMap<String, Integer>();
        var focusLine = new HashMap<Integer, Integer>();
        var focusCallee = new HashMap<String, Integer>();
        var focusCaller = new HashMap<String, Integer>();
        var bucketSamples = new TreeMap<Integer, Integer>();
        var bucketFocus = new TreeMap<Integer, Integer>();
        int samples = 0;
        int focusSamples = 0;
        int truncated = 0;

        try (var recording = new RecordingFile(file)) {
            while (recording.hasMoreEvents()) {
                RecordedEvent event = recording.readEvent();
                if (!event.getEventType().getName().equals(eventName)) {
                    continue;
                }
                RecordedThread thread = event.getThread("sampledThread");
                String threadName = thread == null || thread.getJavaName() == null ? "?" : thread.getJavaName();
                double seconds = Duration.between(start, event.getStartTime()).toNanos() / 1e9;
                if (seconds < from || seconds >= to) {
                    continue;
                }
                threadGroups.merge(threadName.replaceAll("[-0-9]+$", ""), 1, Integer::sum);
                if (!threadName.startsWith(threadPrefix)) {
                    continue;
                }
                RecordedStackTrace stack = event.getStackTrace();
                if (stack == null || stack.getFrames().isEmpty()) {
                    continue;
                }
                samples++;
                int bucket = bucketSeconds > 0 ? (int) (seconds / bucketSeconds) : 0;
                bucketSamples.merge(bucket, 1, Integer::sum);
                if (stack.isTruncated()) {
                    truncated++;
                }

                List<RecordedFrame> frames = stack.getFrames();
                RecordedFrame topFrame = frames.getFirst();
                self.merge(name(topFrame), 1, Integer::sum);
                selfLine.merge(name(topFrame) + ":" + topFrame.getLineNumber(), 1, Integer::sum);

                Set<String> seen = new HashSet<>();
                for (RecordedFrame frame : frames) {
                    if (seen.add(name(frame))) {
                        inclusive.merge(name(frame), 1, Integer::sum);
                    }
                }

                if (focus != null) {
                    for (int i = 0; i < frames.size(); i++) {
                        RecordedFrame frame = frames.get(i);
                        if (!frame.getMethod().getName().equals(focus) && !name(frame).equals(focus)) {
                            continue;
                        }
                        focusSamples++;
                        bucketFocus.merge(bucket, 1, Integer::sum);
                        focusLine.merge(frame.getLineNumber(), 1, Integer::sum);
                        focusCallee.merge(i == 0 ? "(self)" : name(frames.get(i - 1)), 1, Integer::sum);
                        if (i + 1 < frames.size()) {
                            RecordedFrame caller = frames.get(i + 1);
                            focusCaller.merge(name(caller) + ":" + caller.getLineNumber(), 1, Integer::sum);
                        }
                        break;
                    }
                }
            }
        }

        System.out.println("samples by thread group:");
        print(threadGroups, -1, 8);
        System.out.printf("%n%d samples on threads starting with \"%s\" (%d with truncated stacks)%n",
            samples, threadPrefix, truncated);
        System.out.println("inclusive:");
        print(inclusive, samples, top);
        System.out.println("self:");
        print(self, samples, 12);
        System.out.println("self by line:");
        print(selfLine, samples, 12);

        if (focus != null) {
            System.out.printf("%n%s: %d samples (%.1f%% of the above); by its line, incl. callees:%n",
                focus, focusSamples, percent(focusSamples, samples));
            print(focusLine, focusSamples, 12);
            System.out.println("by callee:");
            print(focusCallee, focusSamples, 12);
            System.out.println("by caller:");
            print(focusCaller, focusSamples, 12);
        }

        if (bucketSeconds > 0) {
            System.out.printf("%nsamples per %s s%s:%n", bucketSeconds, focus != null ? ", and " + focus + "'s share" : "");
            for (var entry : bucketSamples.entrySet()) {
                int count = entry.getValue();
                int inFocus = bucketFocus.getOrDefault(entry.getKey(), 0);
                System.out.printf("  %6.0f s  %6d%s%n", entry.getKey() * bucketSeconds, count,
                    focus != null ? String.format("  %5.1f%%", percent(inFocus, count)) : "");
            }
        }
    }

    /** Start time of the earliest sample of the given event type, the origin of {@code --from}, {@code --to} and buckets. */
    static Instant firstSample(Path file, String eventName)
        throws IOException {
        Instant first = null;
        try (var recording = new RecordingFile(file)) {
            while (recording.hasMoreEvents()) {
                RecordedEvent event = recording.readEvent();
                if (event.getEventType().getName().equals(eventName)
                    && (first == null || event.getStartTime().isBefore(first))) {
                    first = event.getStartTime();
                }
            }
        }
        if (first == null) {
            throw new IllegalStateException("no " + eventName + " events in " + file);
        }
        return first;
    }

    static String name(RecordedFrame frame) {
        String type = frame.getMethod().getType().getName();
        return type.substring(type.lastIndexOf('.') + 1) + "." + frame.getMethod().getName();
    }

    static <K> void print(Map<K, Integer> counts, int total, int limit) {
        counts.entrySet().stream()
            .sorted(Map.Entry.<K, Integer>comparingByValue().reversed())
            .limit(limit)
            .forEach(e -> {
                if (total > 0) {
                    System.out.printf("  %5.1f%%  %s%n", percent(e.getValue(), total), e.getKey());
                }
                else {
                    System.out.printf("  %7d  %s%n", e.getValue(), e.getKey());
                }
            });
    }

    static double percent(int part, int total) {
        return total == 0 ? 0 : part * 100.0 / total;
    }
}
