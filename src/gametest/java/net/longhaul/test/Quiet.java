package net.longhaul.test;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.sounds.SoundSource;

/** Test clients open on somebody's desktop, so they make no sound. */
final class Quiet {
    private Quiet() {
    }

    static void mute(ClientGameTestContext context) {
        context.runOnClient(c -> c.options.getSoundSourceOptionInstance(SoundSource.MASTER).set(0.0));
    }
}
