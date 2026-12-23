#!/usr/bin/env python3
"""Summarize what the main thread does during startup, from a JFR recording.

Export the samples first, with the jfr tool from the JDK:

    jfr print --json --stack-depth 200 --events jdk.ExecutionSample,jdk.NativeMethodSample \
        rec.jfr > samples.json

Then:

    scripts/jfr_startup_timeline.py samples.json [--until Display.create] [--bucket-ms 500]

Prints, per time bucket since the first sample, the main thread's sample count and its most
common "phase" (the first PHASES entry whose marker is in the stack, else the leaf frame), then
totals per phase up to the first sample whose stack contains the --until frame.
"""

import argparse
import collections
import datetime
import json

# Checked in order: the first phase whose marker appears anywhere in the stack wins, so more
# specific markers come first. No net.fabricmc marker: the launcher's main is on every
# main-thread stack, so it would swallow everything not matched above.
PHASES = [
    ("mixin transform", "org.spongepowered.asm.mixin.transformer"),
    ("mixin setup", "org.spongepowered"),
    ("class loading", "java.lang.ClassLoader.loadClass"),
    ("hashing", "sun.security.provider"),
    ("zip/jar reading", "java.util.zip"),
    ("SDL/Display", "org.lwjgl.opengl.Display"),
    ("Minecraft.init", "net.minecraft.client.Minecraft.init"),
]


def frame_name(frame):
    method = frame["method"]
    return method["type"]["name"].replace("/", ".") + "." + method["name"]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("samples")
    parser.add_argument("--until", default="org.lwjgl.opengl.Display.create")
    parser.add_argument("--bucket-ms", type=int, default=500)
    args = parser.parse_args()

    with open(args.samples) as f:
        events = json.load(f)["recording"]["events"]

    samples = []
    for event in events:
        values = event["values"]
        thread = values["sampledThread"]
        if thread["javaName"] not in ("main", "Main"):
            continue
        time = datetime.datetime.fromisoformat(values["startTime"])
        frames = [frame_name(fr) for fr in values["stackTrace"]["frames"]]
        samples.append((time, frames))
    samples.sort(key=lambda s: s[0])
    if not samples:
        raise SystemExit("no main-thread samples")

    start = samples[0][0]
    until_ms = None
    buckets = collections.defaultdict(collections.Counter)
    totals = collections.Counter()
    for time, frames in samples:
        ms = (time - start).total_seconds() * 1000
        stack = " ".join(frames)
        if until_ms is None and args.until in stack:
            until_ms = ms
        # JFR lists frames leaf first.
        phase = next((name for name, marker in PHASES if marker in stack), "other: " + frames[0] if frames else "?")
        buckets[int(ms // args.bucket_ms)][phase] += 1
        if until_ms is None:
            totals[phase] += 1

    print(f"first main-thread sample at {start.time()}")
    for bucket in sorted(buckets):
        counts = buckets[bucket]
        top = ", ".join(f"{name} {n}" for name, n in counts.most_common(3))
        print(f"{bucket * args.bucket_ms:6d} ms  {sum(counts.values()):4d} samples  {top}")
    print()
    print(f"until {args.until}: {'%.0f ms' % until_ms if until_ms is not None else 'not reached'}")
    for name, n in totals.most_common():
        print(f"  {n:5d}  {name}")


if __name__ == "__main__":
    main()
