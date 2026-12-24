package net.longhaul.pack;

import net.longhaul.LongHaul;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** The mod's own sounds. The files are made by tools/gen_sounds.py. */
public final class ModSounds {
    /** The load leans. Only its carrier hears it. */
    public static final SoundEvent CREAK = register("load.creak");
    /** The load is about to go. Only its carrier hears it. */
    public static final SoundEvent STRAIN = register("load.strain");
    /** Some of a load has gone over the side. */
    public static final SoundEvent TUMBLE = register("load.tumble");

    /** Raiders are coming for a load. */
    public static final SoundEvent HORN = register("raider.horn");

    private ModSounds() {
    }

    private static SoundEvent register(String name) {
        Identifier id = LongHaul.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void init() {
        // Loads the class, which registers the sounds.
    }
}
