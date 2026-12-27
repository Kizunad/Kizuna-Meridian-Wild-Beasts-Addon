package dev.kizuna.meridian.wildbeasts.fabric;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/** 这只兽属于哪一群、谁领头、出来时有几只。 */
record BeastPack(UUID id, UUID leader, int born) {
    static final Codec<BeastPack> CODEC = RecordCodecBuilder.create(fields -> fields.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(BeastPack::id),
            UUIDUtil.CODEC.fieldOf("leader").forGetter(BeastPack::leader),
            Codec.INT.fieldOf("born").forGetter(BeastPack::born)).apply(fields, BeastPack::new));

    /** 死的这只没了以后，剩下的还撑不撑得住：头狼死了，或者折了一半，就散。 */
    boolean breaks(UUID dead, int left) {
        return dead.equals(leader) || left * 2 <= born;
    }
}
