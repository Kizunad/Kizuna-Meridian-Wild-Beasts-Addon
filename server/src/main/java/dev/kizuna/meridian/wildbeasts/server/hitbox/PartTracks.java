package dev.kizuna.meridian.wildbeasts.server.hitbox;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 各部位箱在剪辑里的轨迹，从剪辑导出（作者脚本 wolf/tracks.py、beasts/install.py），服务端照它算扑、咬、倒地、迈步时箱子在哪。
 *
 * <p>文本格式：{@code clip <剪辑> <秒> <帧数>}，下面每个箱子一行，每帧六个数：绕 x、y、z 的转角和箱子中心的位移。
 * 每 0.05 秒一帧，末帧落在剪辑结尾。</p>
 */
public final class PartTracks {
    private static final double STEP_SECONDS = 0.05;
    private static final int VALUES = 6;

    private record Clip(double seconds, int frames, Map<String, double[]> parts) { }

    private final Map<String, Clip> clips;
    private final Map<String, Vec> centers = new HashMap<>();
    /** 单人游戏里两端的线程都会问。 */
    private final Map<String, PartPose> strides = new ConcurrentHashMap<>();

    private PartTracks(Map<String, Clip> clips, PartHitboxes boxes) {
        this.clips = clips;
        for (var box : boxes.boxes()) {
            centers.put(box.id(), box.center());
        }
        for (var entry : clips.entrySet()) {
            if (!entry.getValue().parts().keySet().equals(centers.keySet())) {
                throw new IllegalArgumentException("轨迹和部位箱对不上：" + entry.getKey());
            }
        }
    }

    public static PartTracks load(String resource, PartHitboxes boxes) {
        try (var stream = PartTracks.class.getResourceAsStream(resource)) {
            if (stream == null) {
                throw new IllegalStateException("缺少部位箱轨迹：" + resource);
            }
            return new PartTracks(parse(new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .lines().toList()), boxes);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static Map<String, Clip> parse(List<String> lines) {
        var clips = new HashMap<String, Clip>();
        Clip clip = null;
        for (String line : lines) {
            String[] words = line.split(" ");
            if (words[0].equals("clip")) {
                clip = new Clip(Double.parseDouble(words[2]), Integer.parseInt(words[3]), new HashMap<>());
                clips.put(words[1], clip);
                continue;
            }
            if (clip == null || words.length != 1 + clip.frames() * VALUES) {
                throw new IllegalArgumentException("轨迹行的长度不对：" + words[0]);
            }
            var values = new double[words.length - 1];
            for (int i = 0; i < values.length; i++) {
                values[i] = Double.parseDouble(words[i + 1]);
            }
            clip.parts().put(words[0], values);
        }
        return clips;
    }

    public boolean has(String clip) {
        return clips.containsKey(clip);
    }

    /** 剪辑多长，单位秒。 */
    public double seconds(String clip) {
        return clip(clip).seconds();
    }

    /** 播到第几秒时的姿势；超出两头就停在头一帧、末一帧。 */
    public PartPose pose(String name, double seconds) {
        Clip clip = clip(name);
        double at = Math.clamp(seconds, 0, clip.seconds());
        int low = Math.min((int) (at / STEP_SECONDS), clip.frames() - 2);
        double start = low * STEP_SECONDS;
        // 最后一帧落在剪辑结尾，和前一帧的间隔可能不足一步。
        double end = low == clip.frames() - 2 ? clip.seconds() : start + STEP_SECONDS;
        double share = Math.clamp((at - start) / (end - start), 0, 1);
        return part -> {
            double[] row = clip.parts().get(part);
            var value = new double[VALUES];
            for (int i = 0; i < VALUES; i++) {
                double from = row[low * VALUES + i];
                value[i] = from + (row[(low + 1) * VALUES + i] - from) * share;
            }
            return new Turn(centers.get(part), value[0], value[1], value[2], new Vec(value[3], value[4], value[5]));
        };
    }

    /**
     * 照这段步态走着时的姿势。客户端迈到哪一拍服务端不知道，所以腿在一圈步子里到过的每一处都算腿，
     * 看得见腿的地方就打得中；身子、头颈取一圈的平均，低伏时跟着低下去。
     */
    public PartPose stride(String name) {
        return strides.computeIfAbsent(name, this::walked);
    }

    private PartPose walked(String name) {
        Clip clip = clip(name);
        var places = new HashMap<String, List<Turn>>();
        for (var entry : clip.parts().entrySet()) {
            Vec center = centers.get(entry.getKey());
            double[] row = entry.getValue();
            var turns = new ArrayList<Turn>();
            var mean = new double[VALUES];
            for (int frame = 0; frame < clip.frames(); frame++) {
                int at = frame * VALUES;
                turns.add(new Turn(center, row[at], row[at + 1], row[at + 2],
                        new Vec(row[at + 3], row[at + 4], row[at + 5])));
                for (int i = 0; i < VALUES; i++) {
                    mean[i] += row[at + i] / clip.frames();
                }
            }
            places.put(entry.getKey(), PartBox.leg(entry.getKey()) ? List.copyOf(turns)
                    : List.of(new Turn(center, mean[0], mean[1], mean[2], new Vec(mean[3], mean[4], mean[5]))));
        }
        return new PartPose() {
            @Override
            public Turn of(String box) {
                return places.get(box).getFirst();
            }

            @Override
            public List<Turn> sweep(String box) {
                return places.get(box);
            }
        };
    }

    private Clip clip(String name) {
        Clip clip = clips.get(name);
        if (clip == null) {
            throw new IllegalArgumentException("没有这段剪辑的轨迹：" + name);
        }
        return clip;
    }
}
