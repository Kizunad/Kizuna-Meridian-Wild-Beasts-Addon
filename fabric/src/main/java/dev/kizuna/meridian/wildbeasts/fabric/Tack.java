package dev.kizuna.meridian.wildbeasts.fabric;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** 四样鞍具。玩家只认这四样，穿上以后用哪份几何由马的模型定。 */
public enum Tack {
    PLAIN("plain", "plain_saddle"),
    ESCORT("escort", "escort_saddle"),
    OFFICIAL("official", "official_saddle"),
    BARDING("barding", "horse_barding");

    /** 物种数据、存档和几何文件名里的叫法。 */
    private final String kind;
    private final String item;

    Tack(String kind, String item) {
        this.kind = kind;
        this.item = item;
    }

    public String kind() {
        return kind;
    }

    String item() {
        return item;
    }

    boolean on(List<String> worn) {
        return worn.contains(kind);
    }

    static Optional<Tack> of(String kind) {
        return Arrays.stream(values()).filter(tack -> tack.kind.equals(kind)).findFirst();
    }
}
