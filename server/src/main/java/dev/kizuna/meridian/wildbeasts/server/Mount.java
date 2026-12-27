package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.util.List;

/**
 * 骑得的兽：坐在哪、三档多快、一口气能奔多久、配得上哪几套鞍具。数值全是占位。
 *
 * @param seat 站定时鞍面的位置，单位格，+X 左、+Y 上、+Z 前，已乘体型倍数
 * @param walk 走，格每秒；三档都落在剪辑放得到的快慢里，脚不打滑
 * @param breath 从歇足到跑乏，能奔多少秒
 * @param tack 配得上的鞍具；画面按「鞍具_模型」找几何
 * @param strays 野外走失的鞍马里，这种马带哪几套、各占几份；多数马没有
 */
public record Mount(Vec seat, double walk, double trot, double run, double breath, List<String> tack,
                    List<Stray> strays) {
    /** 走失的鞍马：带着哪一套，占几份。 */
    public record Stray(String tack, int weight) { }

    public Mount {
        tack = List.copyOf(tack);
        strays = List.copyOf(strays);
        if (walk <= 0 || trot <= walk || run <= trot || breath <= 0 || tack.isEmpty()) {
            throw new IllegalArgumentException("坐骑的三档要一档比一档快，气力要大于零，至少配一套鞍具");
        }
        for (var stray : strays) {
            if (!tack.contains(stray.tack()) || stray.weight() <= 0) {
                throw new IllegalArgumentException("走失的鞍马带着配不上的鞍具：" + stray);
            }
        }
    }
}
