package dev.npcstudio.util;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.DefaultParticleType;
import net.minecraft.particle.ParticleType;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;

/** Turns ids typed in the editor ("minecraft:apple") into game objects, tolerating mistakes. */
public final class Ids {
    private Ids() {}

    public static Identifier parse(String id) {
        if (id == null || id.isBlank()) return null;
        return Identifier.tryParse(id.trim().toLowerCase());
    }

    /** {@link Items#AIR} when the id is empty or unknown. */
    public static Item item(String id) {
        Identifier parsed = parse(id);
        return parsed == null ? Items.AIR : Registries.ITEM.get(parsed);
    }

    public static ItemStack stack(String id, int count) {
        Item item = item(id);
        return item == Items.AIR || count <= 0 ? ItemStack.EMPTY : new ItemStack(item, Math.min(count, item.getMaxCount()));
    }

    /** Any sound id works, including ones from resource packs; null when empty. */
    public static SoundEvent sound(String id) {
        Identifier parsed = parse(id);
        if (parsed == null) return null;
        SoundEvent registered = Registries.SOUND_EVENT.get(parsed);
        return registered != null ? registered : SoundEvent.of(parsed);
    }

    /** Only simple particles (no parameters); null otherwise. */
    public static DefaultParticleType particle(String id) {
        Identifier parsed = parse(id);
        ParticleType<?> type = parsed == null ? null : Registries.PARTICLE_TYPE.get(parsed);
        return type instanceof DefaultParticleType simple ? simple : null;
    }
}
