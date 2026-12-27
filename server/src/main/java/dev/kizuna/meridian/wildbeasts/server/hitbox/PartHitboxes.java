package dev.kizuna.meridian.wildbeasts.server.hitbox;

import java.util.List;
import java.util.Optional;

/**
 * 一只兽身上的全部部位箱。箱子是跟着骨骼转的长方体，不是轴对齐的；一条线先碰到哪个箱就是打中哪个部位，不抽随机数。
 *
 * <p>箱子先按 {@link PartPose} 动，再由调用方给的 body 变换（缩放、朝向、位置）放进世界。</p>
 */
public record PartHitboxes(List<PartBox> boxes) {
    private static final double PARALLEL = 1e-12;

    /** 身体在世界里的位置：脚底中心、朝向（弧度，向左为正，0 朝 +z）、体型倍数。 */
    public record Placed(Vec feet, double yaw, double scale) {
        Vec toBody(Vec world) {
            return new Turn(Vec.ZERO, 0, yaw, 0, feet).undo(world).times(1 / scale);
        }

        Vec toWorld(Vec body) {
            return new Turn(Vec.ZERO, 0, yaw, 0, feet).apply(body.times(scale));
        }
    }

    /** 打中的部位，和落点在线段上的比例（0 起点，1 终点）。 */
    public record Hit(String part, double along) { }

    public PartHitboxes {
        boxes = List.copyOf(boxes);
        if (boxes.isEmpty() || boxes.stream().map(PartBox::id).distinct().count() != boxes.size()) {
            throw new IllegalArgumentException("部位箱不能为空，也不能重名");
        }
    }

    /** 线段先碰到哪个箱；margin 是弹丸的粗细，箱子每边放大这么多。 */
    public Optional<Hit> clip(Placed body, PartPose pose, Vec from, Vec to, double margin) {
        Vec start = body.toBody(from);
        Vec end = body.toBody(to);
        Hit first = null;
        for (var box : boxes) {
            for (var turn : pose.sweep(box.id())) {
                double along = enter(box, turn.undo(start), turn.undo(end), margin / body.scale());
                if (along <= 1 && (first == null || along < first.along())) {
                    first = new Hit(box.part(), along);
                }
            }
        }
        return Optional.ofNullable(first);
    }

    /** 线没碰到任何箱时，离线最近的那个部位；横扫、对方刚好挪开时用。 */
    public String nearest(Placed body, PartPose pose, Vec from, Vec to) {
        Vec start = body.toBody(from);
        Vec end = body.toBody(to);
        String best = boxes.getFirst().part();
        double shortest = Double.POSITIVE_INFINITY;
        for (var box : boxes) {
            for (var turn : pose.sweep(box.id())) {
                double distance = distance(box, turn.undo(start), turn.undo(end));
                if (distance < shortest) {
                    shortest = distance;
                    best = box.part();
                }
            }
        }
        return best;
    }

    /** 一个箱子此刻在世界里的八个角，画框用；第 i 个角的 x、y、z 正负由 i 的第 0、1、2 位定。 */
    public static Vec[] corners(PartBox box, Placed body, PartPose pose) {
        return corners(box, body, pose.of(box.id()));
    }

    public static Vec[] corners(PartBox box, Placed body, Turn turn) {
        var result = new Vec[8];
        for (int i = 0; i < result.length; i++) {
            var offset = new Vec((i & 1) == 0 ? -box.half().x() : box.half().x(),
                    (i & 2) == 0 ? -box.half().y() : box.half().y(),
                    (i & 4) == 0 ? -box.half().z() : box.half().z());
            result[i] = body.toWorld(turn.apply(box.center().plus(offset)));
        }
        return result;
    }

    private static double enter(PartBox box, Vec from, Vec to, double margin) {
        // 三对平面夹出进、出两个比例；进比出晚就是没碰到。起点在箱里算 0。
        Vec start = from.minus(box.center());
        Vec step = to.minus(from);
        double[] origin = {start.x(), start.y(), start.z()};
        double[] delta = {step.x(), step.y(), step.z()};
        double[] half = {box.half().x() + margin, box.half().y() + margin, box.half().z() + margin};
        double in = 0;
        double out = 1;
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(delta[axis]) < PARALLEL) {
                if (Math.abs(origin[axis]) > half[axis]) {
                    return Double.POSITIVE_INFINITY;
                }
                continue;
            }
            double a = (-half[axis] - origin[axis]) / delta[axis];
            double b = (half[axis] - origin[axis]) / delta[axis];
            in = Math.max(in, Math.min(a, b));
            out = Math.min(out, Math.max(a, b));
        }
        return in <= out ? in : Double.POSITIVE_INFINITY;
    }

    private static double distance(PartBox box, Vec from, Vec to) {
        // 点到箱子的距离沿线段是凸的，三分即可。
        double low = 0;
        double high = 1;
        for (int i = 0; i < 40; i++) {
            double a = low + (high - low) / 3;
            double b = high - (high - low) / 3;
            if (outside(box, from.plus(to.minus(from).times(a))) <= outside(box, from.plus(to.minus(from).times(b)))) {
                high = b;
            } else {
                low = a;
            }
        }
        return outside(box, from.plus(to.minus(from).times((low + high) / 2)));
    }

    private static double outside(PartBox box, Vec point) {
        Vec p = point.minus(box.center());
        return new Vec(Math.max(0, Math.abs(p.x()) - box.half().x()), Math.max(0, Math.abs(p.y()) - box.half().y()),
                Math.max(0, Math.abs(p.z()) - box.half().z())).length();
    }
}
