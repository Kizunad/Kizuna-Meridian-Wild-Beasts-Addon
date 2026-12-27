package dev.kizuna.meridian.wildbeasts.fabric.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

/** 野兽的几何只有一份（交给 PA 的那份）；PA 不画的时候，原版模型也从它搭出来。 */
final class BeastGeometry {
    private static final float GROUND = 24;
    private static final int QUARTER_TURN = 90;

    private BeastGeometry() { }

    static byte[] read(String path) {
        try (var stream = BeastGeometry.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("模组里缺几何文件 " + path);
            }
            return stream.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("读不了几何文件 " + path, exception);
        }
    }

    static LayerDefinition layer(String path) {
        JsonObject geometry = JsonParser.parseString(new String(read(path), StandardCharsets.UTF_8)).getAsJsonObject()
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject description = geometry.getAsJsonObject("description");
        MeshDefinition mesh = new MeshDefinition();
        Map<String, PartDefinition> parts = new HashMap<>();
        Map<String, float[]> pivots = new HashMap<>();
        // 几何里父骨总写在子骨前面。
        for (var element : geometry.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            float[] pivot = point(bone.getAsJsonArray("pivot"));
            String parent = bone.has("parent") ? bone.get("parent").getAsString() : null;
            float[] from = parent == null ? new float[3] : pivots.get(parent);
            PartDefinition part = (parent == null ? mesh.getRoot() : parts.get(parent)).addOrReplaceChild(name,
                    CubeListBuilder.create(), PartPose.offset(pivot[0] - from[0], pivot[1] - from[1],
                            pivot[2] - from[2]));
            if (bone.has("cubes")) {
                int index = 0;
                for (var cube : bone.getAsJsonArray("cubes")) {
                    cube(part, name + "_" + index++, cube.getAsJsonObject(), pivot);
                }
            }
            parts.put(name, part);
            pivots.put(name, pivot);
        }
        return LayerDefinition.create(mesh, description.get("texture_width").getAsInt(),
                description.get("texture_height").getAsInt());
    }

    /**
     * 直接搭出能画的部件。和 {@link #layer} 骨的层级一样，另认逐面贴图和三个轴都转的方块；层级里最外一层是空的，
     * 几何的 root 是它的子部件。
     */
    static ModelPart bake(String path) {
        JsonObject geometry = JsonParser.parseString(new String(read(path), StandardCharsets.UTF_8)).getAsJsonObject()
                .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonObject description = geometry.getAsJsonObject("description");
        float textureWidth = description.get("texture_width").getAsFloat();
        float textureHeight = description.get("texture_height").getAsFloat();
        Map<String, ModelPart> top = new LinkedHashMap<>();
        Map<String, Map<String, ModelPart>> children = new HashMap<>();
        Map<String, float[]> pivots = new HashMap<>();
        for (var element : geometry.getAsJsonArray("bones")) {
            JsonObject bone = element.getAsJsonObject();
            String name = bone.get("name").getAsString();
            float[] pivot = point(bone.getAsJsonArray("pivot"));
            String parent = bone.has("parent") ? bone.get("parent").getAsString() : null;
            Map<String, ModelPart> siblings = parent == null ? top : children.get(parent);
            if (siblings == null || children.containsKey(name)) {
                throw new IllegalStateException("几何 " + path + " 的骨 " + name + " 重名，或写在父骨 " + parent + " 前面");
            }
            List<ModelPart.Cube> straight = new ArrayList<>();
            Map<String, ModelPart> own = new LinkedHashMap<>();
            if (bone.has("cubes")) {
                for (var raw : bone.getAsJsonArray("cubes")) {
                    JsonObject cube = raw.getAsJsonObject();
                    if (!cube.has("rotation")) {
                        straight.add(faced(cube, pivot, textureWidth, textureHeight));
                        continue;
                    }
                    // 原版的方块不能单独转，转着的自成一个子部件。几何到原版只翻 X 和 Y，三个转角正好原样用；次序同为先 X 后 Y 再 Z。
                    float[] at = cube.has("pivot") ? point(cube.getAsJsonArray("pivot")) : pivot;
                    JsonArray turn = cube.getAsJsonArray("rotation");
                    own.put(name + "_" + own.size(), posed(List.of(faced(cube, at, textureWidth, textureHeight)), Map.of(),
                            PartPose.offsetAndRotation(at[0] - pivot[0], at[1] - pivot[1], at[2] - pivot[2],
                                    radians(turn, 0), radians(turn, 1), radians(turn, 2))));
                }
            }
            float[] from = parent == null ? new float[3] : pivots.get(parent);
            siblings.put(name, posed(straight, own,
                    PartPose.offset(pivot[0] - from[0], pivot[1] - from[1], pivot[2] - from[2])));
            children.put(name, own);
            pivots.put(name, pivot);
        }
        return posed(List.of(), top, PartPose.ZERO);
    }

    private static ModelPart posed(List<ModelPart.Cube> cubes, Map<String, ModelPart> children, PartPose pose) {
        ModelPart part = new ModelPart(cubes, children);
        part.setInitialPose(pose);
        part.loadPose(pose);
        return part;
    }

    private static float radians(JsonArray degrees, int axis) {
        return (float) Math.toRadians(degrees.get(axis).getAsFloat());
    }

    /** 逐面贴图的方块：先按原版建一个，再把每个面换成自己算的。 */
    private static ModelPart.Cube faced(JsonObject cube, float[] pivot, float textureWidth, float textureHeight) {
        JsonArray origin = cube.getAsJsonArray("origin");
        JsonArray size = cube.getAsJsonArray("size");
        float[] span = {size.get(0).getAsFloat(), size.get(1).getAsFloat(), size.get(2).getAsFloat()};
        float[] min = {-(origin.get(0).getAsFloat() + span[0]) - pivot[0],
                GROUND - (origin.get(1).getAsFloat() + span[1]) - pivot[1], origin.get(2).getAsFloat() - pivot[2]};
        JsonObject faces = cube.getAsJsonObject("uv");
        EnumSet<Direction> shown = EnumSet.noneOf(Direction.class);
        for (Direction side : Direction.values()) {
            if (faces.has(side.getName())) {
                shown.add(side);
            }
        }
        var built = new ModelPart.Cube(0, 0, min[0], min[1], min[2], span[0], span[1], span[2], 0, 0, 0, false,
                textureWidth, textureHeight, shown);
        int index = 0;
        for (Direction side : shown) {
            built.polygons[index++] = face(side, faces.getAsJsonObject(side.getName()), min, span, textureWidth,
                    textureHeight);
        }
        return built;
    }

    private static ModelPart.Polygon face(Direction side, JsonObject raw, float[] min, float[] span,
                                          float textureWidth, float textureHeight) {
        JsonArray start = raw.getAsJsonArray("uv");
        JsonArray extent = raw.getAsJsonArray("uv_size");
        float u = start.get(0).getAsFloat();
        float v = start.get(1).getAsFloat();
        float width = extent.get(0).getAsFloat();
        float height = extent.get(1).getAsFloat();
        // 顶面和底面在几何里两端是倒着记的，和 PA 的读法一致。
        if (side.getAxis() == Direction.Axis.Y) {
            u += width;
            v += height;
            width = -width;
            height = -height;
        }
        int turns = raw.has("uv_rotation") ? raw.get("uv_rotation").getAsInt() / QUARTER_TURN : 0;
        // 从左上起绕一圈，绕向和原版方块的面相同。
        float[][] ring = {{0, 0}, {1, 0}, {1, 1}, {0, 1}};
        var vertices = new ModelPart.Vertex[ring.length];
        for (int i = 0; i < ring.length; i++) {
            float across = ring[i][0];
            float down = ring[i][1];
            float[] unit = switch (side) {
                case NORTH -> new float[] {1 - across, down, 0};
                case SOUTH -> new float[] {across, down, 1};
                case WEST -> new float[] {0, down, across};
                case EAST -> new float[] {1, down, 1 - across};
                case UP -> new float[] {across, 0, down};
                case DOWN -> new float[] {across, 1, 1 - down};
            };
            for (int turn = 0; turn < turns; turn++) {
                float previous = across;
                across = down;
                down = 1 - previous;
            }
            vertices[i] = new ModelPart.Vertex(min[0] + span[0] * unit[0], min[1] + span[1] * unit[1],
                    min[2] + span[2] * unit[2], (u + width * across) / textureWidth, (v + height * down) / textureHeight);
        }
        return new ModelPart.Polygon(vertices, new Vector3f(side.getStepX(), -side.getStepY(), side.getStepZ()));
    }

    private static void cube(PartDefinition bone, String name, JsonObject cube, float[] bonePivot) {
        JsonArray origin = cube.getAsJsonArray("origin");
        JsonArray size = cube.getAsJsonArray("size");
        JsonArray texture = cube.getAsJsonArray("tex");
        float[] pivot = cube.has("pivot") ? point(cube.getAsJsonArray("pivot")) : bonePivot;
        float width = size.get(0).getAsFloat();
        float height = size.get(1).getAsFloat();
        // 倾着的方块自成一块：原版的方块不能单独转。几何的 X 和原版相反，Y 上下颠倒。
        float turn = cube.has("rotation") ? (float) Math.toRadians(cube.getAsJsonArray("rotation").get(0).getAsFloat())
                : 0;
        bone.addOrReplaceChild(name, CubeListBuilder.create()
                        .texOffs(texture.get(0).getAsInt(), texture.get(1).getAsInt())
                        .addBox(-(origin.get(0).getAsFloat() + width) - pivot[0],
                                GROUND - (origin.get(1).getAsFloat() + height) - pivot[1],
                                origin.get(2).getAsFloat() - pivot[2], width, height, size.get(2).getAsFloat()),
                PartPose.offsetAndRotation(pivot[0] - bonePivot[0], pivot[1] - bonePivot[1], pivot[2] - bonePivot[2],
                        turn, 0, 0));
    }

    /** 几何坐标 → 原版模型坐标。 */
    private static float[] point(JsonArray raw) {
        return new float[] {-raw.get(0).getAsFloat(), GROUND - raw.get(1).getAsFloat(), raw.get(2).getAsFloat()};
    }
}
