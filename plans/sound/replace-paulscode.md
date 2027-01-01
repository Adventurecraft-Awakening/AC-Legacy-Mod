# Replace paulscode with our own sound engine

Requested by the User, 2027-01-02: paulscode looks simple enough to replace, as Mojang did.

**Status:** not started. What paulscode does was read in the decompiled sources of b1.7.3, not tried in the game, unless a line
says otherwise. Line counts of new code are guesses.

**In short:** `SoundEngine` and `SoundRepository` stay. Only the `SoundSystem` behind them goes, for a few classes of ours that
use OpenAL through LWJGL 3, and JOrbis.

## Why

- **It is old and unmaintained.** The game's copy is from July 2011 at the latest, and the newest version found is 20120107.
  Minecraft used that one until 1.13 and has had its own engine since 1.14, in `com.mojang.blaze3d.audio`.
- **We use little of it.** It has 6,836 lines (decompiled, with its codecs). The game and AC call 14 of its methods, from
  `SoundEngine` and [MixinSoundHelper](../../src/main/java/dev/adventurecraft/awakening/mixin/client/sound/MixinSoundHelper.java).
- **We already work around it:** [MixinSoundSystem](../../src/main/java/dev/adventurecraft/awakening/mixin/client/sound/MixinSoundSystem.java)
  removes about 600 ms of sleeps at startup.
- **Its bugs are hard to fix from mixins,** see [below](#bugs-it-would-fix).

## Decoder: JOrbis

The User prefers JOrbis (2027-01-01). Minecraft went back to it in 1.20.5 and still has it in 26.4.1: version 0.0.17, the newest.
The copy in b1.7.3 has no version, but the same methods as 0.0.17 in the 11 main classes compared.

- It has no `VorbisFile`, so we read pages and packets ourselves, like `CodecJOrbis` and the `OggUtil` of #215 do.
- **Ruled out: `stb_vorbis`,** which is on the classpath with LWJGL. It would be less code for whole files, but is native, and
  the User prefers JOrbis.

## What has to stay the same

- **Distance:** the gain is `1 - distance / range`, and 0 beyond the range. The range is 16 blocks, times the volume if that
  is above 1, and 64 for records.
  - **Keep calculating it ourselves,** with the rolloff of OpenAL at 0. OpenAL Soft places and attenuates only mono sounds by
    default, and 165 of the 317 `.ogg` sounds in the local maps are stereo. With its own distance model, those would be as loud
    everywhere. `AL_SOURCE_SPATIALIZE_SOFT` would attenuate them, but also mix them down and pan them, which sounds different.
- **Channels:** 28 for sounds and 4 for streams. A new sound takes a free one, else the next one that doesn't play a priority
  sound (volume above 1), else it isn't played.
- **Volumes:** UI sounds are at a quarter, records at half. Volume is at most 1. Pitch applies to sounds, not to records.
- **Music:** it loops, a record stops it, and the same track again changes nothing. At music volume 0 it stops, and doesn't
  come back when the volume is raised.
- **`.mus` files:** records such as `far.mus` are Ogg with a simple cipher, seeded with the hash of the file name
  (`CodecMus`). That is about 10 lines, but it extends `CodecJOrbis`, so it has to move.
- **Decoding stays off the main thread.** paulscode decodes a sound on its own thread when it is first played.
- **The script API** (`ScriptSound`) doesn't change. `playMusic(name, fadeIn, fadeOut)` passes its fades swapped, while music blocks have
  them right. Keep that here: it waits for [versions of map behavior](../world/map-behavior-versions.md).

Maps only load `.ogg`, and there is no `.wav` in the local resources, so `CodecWav` can probably go. One map has a WAV named
`.ogg`, which doesn't play today either, as the codec is chosen by extension.

## Design (proposed, not yet discussed)

- **`SoundDevice`:** opens the device and context, has the listener, the channels, the loaded buffers and the sound thread.
  `SoundEngine` has one in a field of the instance, instead of the static `soundSystem`.
- **`SoundChannel`:** one OpenAL source, with its position, range, volume and priority.
- **`StreamChannel extends SoundChannel`:** queues buffers, loops, and fades. Music and records are two of these, in fields,
  so the names `"BgMusic"` and `"streaming"` go away.
- **`OggDecoder`:** reads PCM from an `InputStream`, used for whole files and for streams.

In all, a guess of 500 to 700 lines. `SoundEngine` keeps its methods; those that call `SoundSystem` (`loadLibrary`,
`updateOptions`, `destroy`, `update`, `playStreaming`, `play`, `playUI`) are overwritten to call ours.

**Threads:** one daemon thread does all decoding and OpenAL calls, and waits for work on a queue. While something streams it
also has to refill buffers. It can wait with a timeout for that, like the 20 ms of paulscode, or OpenAL Soft can signal finished
buffers (`AL_SOFT_events`, which LWJGL has as `SOFTEvents`). Start with the timeout: it is less code, and ends with the music.
The main thread asks if music is playing, so that is a `volatile` field.

**Mojang's engine is only a reference** for how to divide the work. Its code can't be copied.

## Bugs it would fix

- **Music stops or starts over after a stall,** maybe the cause of [#22](https://github.com/Adventurecraft-Awakening/AC-Legacy-Mod/issues/22).
  - A stream has 3 buffers of one Ogg page each. If all run out before the thread refills them, OpenAL stops the source.
    `Source.stream()` then queues new buffers, but never calls `alSourcePlay`. Those count as played at once, so it rushes silently
    through the rest of the file, and a loop starts over.
  - How long a stall that takes depends on the file. Pages are about 1 s in most music, but 0.09 to 0.35 s in 30 tracks of the
    Zelda map, so 0.26 s is enough for `GoronRace.ogg`.
  - **Fix:** fill buffers by duration, not by page, and play again if the source has stopped with buffers left.
  - **To check first:** pause the stream thread for 2 s in a debugger and listen. #22 has no steps to reproduce.
- **Gap in loops:** music restarts only after the last buffer has played. Queue the start of the file behind its end instead.
- **Memory is never freed:** each sound stays decoded until the game closes, once in Java and once in OpenAL. All sounds of the
  Zelda map are 125 MiB decoded, so up to 250 MiB. We need no copy in Java, and can free those of a map when it closes.
  - Streams also lose up to 3 buffers each time they loop or change track: `preLoadBuffers` takes them off the source, but
    never deletes them.
- **Changed files keep their old sound** until a restart, as buffers are kept by URL. Freeing them with the map fixes that.
- **A fade out of 0 with a fade in above 0** seems to stop the music, as `checkFadeOut` moves to the next track twice.
- **Errors are only printed** by its logger, without the file in many cases. Ours go to `ACMod.LOGGER`, with the file.

Possible later, not part of this: follow the default device when headphones are plugged in (`SOFTReopenDevice` and
`SOFTSystemEvents` are in LWJGL), and pause sounds with the game.

## Steps

1. **`OggDecoder`, with a test** that its PCM is the same as that of `CodecJOrbis`, while that is still used. It can share the reading of
   headers with `OggUtil`, so it comes after #215.
2. **The engine:** device, sounds and listener, then streams with fades and loops. Both in one PR, as two engines at once would need
   two contexts.
3. **Clean up:** remove `MixinSoundSystem` and the `BgMusic` position in `MixinSoundHelper`; music is relative to the listener instead. Keep
   starting the engine on its own thread, as opening the device takes about 130 ms.
4. **In the LWJGL3 injector:** remove its `AL` and `AL10` (1,359 lines). They replace those of LWJGL with the old signatures, which only
   paulscode should need; check for other users first. This takes a release of the injector.

paulscode stays in the game's jar, but nothing loads it.

**Checks:** one in [game-checks](../../game-checks) that plays sounds and music, reads back the gains and states of the sources,
stalls the sound thread, and reopens a map. How it sounds is for the User to hear: a stereo and a mono sound while walking away, a fade, a
loop, and a record.

## Ruled out

- **Update to 20120107:** its methods differ from ours (`SoundSystem` has 7 only in the game's copy, 18 only in the newer one), and
  the same design stays. Not checked: whether it fixes any of the bugs above.
- **Write a `Library` for paulscode,** its own way to plug in a backend: the command queue, source names and stream thread
  stay, which is where the bugs are.
- **Fix it with more mixins:** cheapest for #22 alone, where one `alSourcePlay` might do. Worth it if this plan has to wait.

## Questions for the User

1. `loadLibrary` saves the options with both volumes at 0 while it opens OpenAL, and saves them back after. Probably so that a crash
   there starts the next game without sound. Keep that?
2. May `.wav` support go?

## Sources

- Versions of Minecraft: the libraries in Mojang's version manifests, and the classes in the 26.4.1 client (2027-01-02).
- Stereo sources: [AL_SOFT_source_spatialize](https://openal-soft.org/openal-extensions/SOFT_source_spatialize.txt).
- Newest paulscode: [Gentoo's package](https://gpo.zugaina.org/dev-java/paulscode-soundsystem/ChangeLog), also on Mojang's Maven.
- Sounds in maps: counted from the headers and pages of the local `.ogg` files (2027-01-02).
