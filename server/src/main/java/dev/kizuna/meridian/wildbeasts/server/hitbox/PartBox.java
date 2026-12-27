package dev.kizuna.meridian.wildbeasts.server.hitbox;

/**
 * 一个箱子，站定姿势下的中心和半边长，单位格。一个部位可以有几个箱，各跟一根骨走。
 *
 * @param id 部位名；同一部位有几个箱时写成 {@code 部位/骨}，在一只兽身上不重复
 */
public record PartBox(String id, Vec center, Vec half) {
    private static final char SEPARATOR = '/';

    public PartBox {
        if (partOf(id).isBlank() || half.x() <= 0 || half.y() <= 0 || half.z() <= 0) {
            throw new IllegalArgumentException("部位箱要有部位名和正的大小：" + id);
        }
    }

    /** 打中这个箱伤哪个部位。 */
    public String part() {
        return partOf(id);
    }

    /** 是不是腿上的箱子。 */
    public static boolean leg(String id) {
        return partOf(id).endsWith("_leg");
    }

    public static String partOf(String id) {
        int end = id.indexOf(SEPARATOR);
        return end < 0 ? id : id.substring(0, end);
    }
}
