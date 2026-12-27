package dev.kizuna.meridian.wildbeasts.fabric;

import net.minecraft.world.item.Item;

/** 拿在手里的鞍具；对着坐骑用就给它上鞍，见 {@link Steed#mobInteract}。 */
public final class TackItem extends Item {
    private final Tack tack;

    TackItem(Tack tack, Properties properties) {
        super(properties);
        this.tack = tack;
    }

    public Tack tack() {
        return tack;
    }
}
