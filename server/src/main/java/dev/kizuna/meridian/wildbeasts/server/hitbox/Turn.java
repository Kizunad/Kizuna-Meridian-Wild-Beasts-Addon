package dev.kizuna.meridian.wildbeasts.server.hitbox;

/**
 * 刚体变换：先绕 pivot 转，再平移 move。角度是弧度，依次绕 z（侧倾）、x（低头为正）、y（向左为正）转。
 */
public record Turn(Vec pivot, double pitch, double yaw, double roll, Vec move) {
    public static final Turn NONE = new Turn(Vec.ZERO, 0, 0, 0, Vec.ZERO);

    public Vec apply(Vec point) {
        return rotate(point.minus(pivot)).plus(pivot).plus(move);
    }

    /** apply 的逆：把转过的点放回没转时的坐标。 */
    public Vec undo(Vec point) {
        Vec p = point.minus(move).minus(pivot);
        double c = Math.cos(yaw);
        double s = Math.sin(yaw);
        p = new Vec(c * p.x() - s * p.z(), p.y(), s * p.x() + c * p.z());
        c = Math.cos(pitch);
        s = Math.sin(pitch);
        p = new Vec(p.x(), c * p.y() + s * p.z(), -s * p.y() + c * p.z());
        c = Math.cos(roll);
        s = Math.sin(roll);
        p = new Vec(c * p.x() + s * p.y(), -s * p.x() + c * p.y(), p.z());
        return p.plus(pivot);
    }

    private Vec rotate(Vec p) {
        double c = Math.cos(roll);
        double s = Math.sin(roll);
        p = new Vec(c * p.x() - s * p.y(), s * p.x() + c * p.y(), p.z());
        c = Math.cos(pitch);
        s = Math.sin(pitch);
        p = new Vec(p.x(), c * p.y() - s * p.z(), s * p.y() + c * p.z());
        c = Math.cos(yaw);
        s = Math.sin(yaw);
        return new Vec(c * p.x() + s * p.z(), p.y(), -s * p.x() + c * p.z());
    }
}
