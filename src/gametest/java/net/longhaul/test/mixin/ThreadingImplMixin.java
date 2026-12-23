package net.longhaul.test.mixin;

import java.util.concurrent.Phaser;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Works around a race in Fabric's client game tests (fabric-client-gametest-api-v1 6.0.27). The client starts the test
 * thread and goes on without waiting for it to join the phaser. If the client gets to the test phase first, it waits for
 * a task from the test thread, which waits for the client to finish the phase, and the game freezes at startup.
 */
@Mixin(targets = "net.fabricmc.fabric.impl.client.gametest.threading.ThreadingImpl", remap = false)
abstract class ThreadingImplMixin {
    @Shadow
    public static Phaser PHASER;

    @Inject(method = "runTestThread", at = @At("TAIL"))
    private static void longhaul$waitUntilItHasJoined(Runnable test, CallbackInfo ci) {
        // The client is the other one.
        while (PHASER.getRegisteredParties() < 2) {
            Thread.onSpinWait();
        }
    }
}
