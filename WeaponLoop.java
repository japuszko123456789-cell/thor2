package com.thormod.client;

import com.thormod.config.ThorConfig;
import com.thormod.item.ThorWeaponItem;
import com.thormod.registry.ModRegistry;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/** Looping hum (while holding) or wind (while airborne) that follows a player and stops itself. */
public class WeaponLoop extends AbstractTickableSoundInstance {
    private final Player player;
    private final boolean wind;

    public WeaponLoop(Player player, boolean wind) {
        super(wind ? ModRegistry.WIND.get() : ModRegistry.HUM.get(), SoundSource.PLAYERS,
                SoundInstance.createUnseededRandom());
        this.player = player;
        this.wind = wind;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.01F;
        follow();
    }

    private void follow() {
        x = player.getX();
        y = player.getY();
        z = player.getZ();
    }

    @Override
    public void tick() {
        boolean active = !player.isRemoved() && player.isAlive() && (wind
                ? ClientState.phase(player.getId()).airborne()
                : player.getMainHandItem().getItem() instanceof ThorWeaponItem
                        && !ThorWeaponItem.isThrown(player.getMainHandItem()));
        if (!active) {
            stop();
            return;
        }
        follow();
        float base = wind ? 0.8F : player.level().isThundering() ? 0.4F : 0.18F;
        volume = Math.max(0.01F, base * ThorConfig.SOUND_VOLUME.get().floatValue());
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }
}
