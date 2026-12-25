package dev.adventurecraft.awakening.mixin.client.sound;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import paulscode.sound.SoundSystem;

/**
 * Removes paulscode's fixed sleeps from SoundSystem startup, about 600 ms on the main thread:
 * init() slept 200 ms after starting the command thread, and newLibrary() polled for the library
 * every 400 ms, so it always slept at least once.
 */
@Mixin(value = SoundSystem.class, remap = false)
public abstract class MixinSoundSystem {

    /** Notified when the command thread sets the initialized flag to true. */
    @Unique
    private static final Object INIT_SIGNAL = new Object();

    @Redirect(
        method = "init",
        at = @At(value = "INVOKE", target = "Lpaulscode/sound/SoundSystem;snooze(J)V")
    )
    private void init_skipStartupSleep(long millis) {
        // The command thread needs no head start: it sleeps until interrupted, and newLibrary()
        // interrupts it after queueing. An interrupt that comes before the sleep is kept pending,
        // so the sleep then returns at once.
    }

    /**
     * Waits up to the original poll interval, but wakes as soon as the library is initialized;
     * newLibrary() keeps its count of attempts, so the timeout stays 100 x 400 ms.
     */
    @Redirect(
        method = "newLibrary",
        at = @At(value = "INVOKE", target = "Lpaulscode/sound/SoundSystem;snooze(J)V")
    )
    private void newLibrary_waitForInit(long millis) {
        synchronized (INIT_SIGNAL) {
            // Checked under the lock: the setter notifies under it too, so no wakeup is lost.
            if (SoundSystem.initialized()) {
                return;
            }
            try {
                INIT_SIGNAL.wait(millis);
            } catch (InterruptedException e) {
                // snooze() ignored interrupts; keep the flag for the caller instead.
                Thread.currentThread().interrupt();
            }
        }
    }

    @Inject(method = "initialized(ZZ)Z", at = @At("RETURN"))
    private static void initialized_signal(boolean set, boolean value, CallbackInfoReturnable<Boolean> cir) {
        // RETURN comes after the method leaves its THREAD_SYNC monitor, so no lock is nested.
        if (set && value) {
            synchronized (INIT_SIGNAL) {
                INIT_SIGNAL.notifyAll();
            }
        }
    }
}
