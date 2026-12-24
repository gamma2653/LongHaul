package net.longhaul.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.longhaul.balance.Creaking;
import net.longhaul.client.hud.BalanceHud;
import net.longhaul.pack.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/** Lets you hear your own load lean, from the side it leans to. */
final class LoadSounds {
    /** How far to the side the sound is, in blocks. */
    private static final double ASIDE = 1.5;

    private static Creaking load = new Creaking();

    private LoadSounds() {
    }

    static void init() {
        ClientTickEvents.END_CLIENT_TICK.register(LoadSounds::tick);
    }

    private static void tick(Minecraft client) {
        LocalPlayer player = client.player;
        if (player == null) {
            load = new Creaking();
            return;
        }
        if (client.isPaused()) {
            return;
        }
        float balance = BalanceHud.balance(player);
        switch (load.tick(balance)) {
            case CREAK -> play(client, player, ModSounds.CREAK, balance, Creaking.volume(balance), Creaking.pitch(balance));
            case STRAIN -> play(client, player, ModSounds.STRAIN, balance, 0.9F, 1);
            case NONE -> {
            }
        }
    }

    private static void play(Minecraft client, LocalPlayer player, SoundEvent sound, float balance, float volume, float pitch) {
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double side = Math.signum(balance) * ASIDE;
        float vary = 0.96F + player.getRandom().nextFloat() * 0.08F;
        client.getSoundManager().play(new SimpleSoundInstance(sound, SoundSource.PLAYERS, volume, pitch * vary, player.getRandom(),
                player.getX() - Mth.cos(yaw) * side, player.getEyeY(), player.getZ() - Mth.sin(yaw) * side));
    }
}
