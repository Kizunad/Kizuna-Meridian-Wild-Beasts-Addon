package dev.kizuna.meridian.wildbeasts.server.hitbox;

import java.util.List;

/** 此刻各个箱子（{@link PartBox#id()}）相对站定姿势怎么动。站着、转头、扑出去各给一份；判定、显示都从这里取，所以箱子跟着动作走。 */
@FunctionalInterface
public interface PartPose {
    PartPose STANDING = part -> Turn.NONE;

    Turn of(String box);

    /** 判定时这个箱子算在哪几处，打中哪一处都算。平常只有一处；迈着步的腿有一圈（{@link PartTracks#stride}）。 */
    default List<Turn> sweep(String box) {
        return List.of(of(box));
    }
}
