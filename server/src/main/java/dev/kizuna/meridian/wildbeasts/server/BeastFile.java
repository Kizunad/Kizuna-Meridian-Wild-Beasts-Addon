package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.wildbeasts.server.BeastSpecies.Company;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies.Herd;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies.Move;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies.Shape;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies.Temper;
import dev.kizuna.meridian.wildbeasts.server.BeastSpecies.Years;
import dev.kizuna.meridian.wildbeasts.server.QuadrupedBuild.Muscle;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartBox;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartHitboxes;
import dev.kizuna.meridian.wildbeasts.server.hitbox.PartTracks;
import dev.kizuna.meridian.wildbeasts.server.hitbox.Vec;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** 读导入脚本（beasts/install.py）写出的物种数据。每行一个键，后面是空格隔开的值；box、move、gait 可以有多行；有 flight 那行的是鸟，有 venom 那行的是蛇。 */
final class BeastFile {
    private static final String FOLDER = "/meridian_wild_beasts/beasts/";

    private final String id;
    private final Map<String, List<String[]>> rows = new HashMap<>();

    private BeastFile(String id) {
        this.id = id;
        for (String line : lines(id + ".txt")) {
            String[] words = line.split(" ");
            rows.computeIfAbsent(words[0], key -> new ArrayList<>()).add(Arrays.copyOfRange(words, 1, words.length));
        }
    }

    static List<BeastSpecies> loadAll() {
        return lines("index.txt").stream().map(id -> new BeastFile(id).species()).toList();
    }

    private BeastSpecies species() {
        var boxes = new PartHitboxes(all("box").stream().map(row -> new PartBox(row[0],
                new Vec(number(row[1]), number(row[2]), number(row[3])),
                new Vec(number(row[4]), number(row[5]), number(row[6])))).toList());
        var build = rows.containsKey("flight") ? avian(boxes)
                : rows.containsKey("venom") ? serpent(boxes) : quadruped(boxes);
        double[] years = numbers("years", 6);
        double[] shape = numbers("shape", 9);
        double[] temper = numbers("temper", 4);
        double[] herd = numbers("herd", 3);
        var gaits = new HashMap<String, Double>();
        all("gait").forEach(row -> gaits.put(row[0], number(row[1])));
        // 不还手的没有 move 行。
        var moves = rows.getOrDefault("move", List.of()).stream()
                .map(row -> new Move(row[0], number(row[1]), number(row[2]), row[3].equals("behind"))).toList();
        return new BeastSpecies(id, build, new Years(years[0], years[1]), new Years(years[2], years[3]),
                new Years(years[4], years[5]),
                new Shape(shape[0], shape[1], shape[2], shape[3], shape[4], shape[5],
                        new Vec(shape[6], shape[7], shape[8])),
                new Temper(temper[0] != 0, temper[1], temper[2], temper[3]), gaits, moves,
                List.of(all("models").getFirst()),
                new Herd((int) herd[0], (int) herd[1], (int) herd[2]),
                word("kin", id), rows.getOrDefault("company", List.of()).stream()
                        .map(row -> new Company(row[0], Integer.parseInt(row[1]), Integer.parseInt(row[2]))).toList(),
                !rows.containsKey("no_egg"), mount(), word("clips", id),
                rows.containsKey("own") ? Set.of(all("own").getFirst()) : Set.of(),
                PartTracks.load(FOLDER + id + "_tracks.txt", boxes));
    }

    /** 有 mount 那行的骑得：坐处三个数、三档快慢、气力；配得上的鞍具另写一行 tack，会带着鞍走失的再写几行 stray。 */
    private Optional<Mount> mount() {
        if (!rows.containsKey("mount")) {
            return Optional.empty();
        }
        double[] row = numbers("mount", 7);
        return Optional.of(new Mount(new Vec(row[0], row[1], row[2]), row[3], row[4], row[5], row[6],
                List.of(all("tack").getFirst()), rows.getOrDefault("stray", List.of()).stream()
                        .map(stray -> new Mount.Stray(stray[0], Integer.parseInt(stray[1]))).toList()));
    }

    private String word(String key, String otherwise) {
        return rows.containsKey(key) ? all(key).getFirst()[0] : otherwise;
    }

    private BeastBuild quadruped(PartHitboxes boxes) {
        double[] hp = numbers("hp", 7);
        return new QuadrupedBuild(hp[0], hp[1], hp[2], hp[3], hp[4], hp[5], hp[6], muscle("jaw"), muscle("neck"),
                muscle("chest"), muscle("loin"), muscle("tail"), muscle("foreleg"), muscle("hindleg"), boxes);
    }

    private BeastBuild avian(PartHitboxes boxes) {
        double[] hp = numbers("hp", 5);
        double[] flight = numbers("flight", 4);
        return new AvianBuild(hp[0], hp[1], hp[2], hp[3], hp[4], muscle("neck"), muscle("breast"), muscle("wing"),
                muscle("leg"), new AvianBuild.Flight(flight[0], flight[1], flight[2], (int) flight[3]), boxes);
    }

    private BeastBuild serpent(PartHitboxes boxes) {
        double[] hp = numbers("hp", 5);
        double[] venom = numbers("venom", 2);
        return new SerpentBuild(hp[0], hp[1], hp[2], hp[3], hp[4], muscle("jaw"), muscle("front"), muscle("middle"),
                muscle("rear"), new SerpentBuild.Venom(venom[0], venom[1]), boxes);
    }

    private Muscle muscle(String name) {
        double[] row = numbers(name, 3);
        return new Muscle(row[0], row[1], row[2]);
    }

    private double[] numbers(String key, int count) {
        var found = all(key);
        if (found.size() != 1 || found.getFirst().length != count) {
            throw new IllegalArgumentException("野兽数据 " + id + " 的 " + key + " 应有一行 " + count + " 个数");
        }
        return Arrays.stream(found.getFirst()).mapToDouble(BeastFile::number).toArray();
    }

    private List<String[]> all(String key) {
        var found = rows.get(key);
        if (found == null) {
            throw new IllegalArgumentException("野兽数据 " + id + " 缺 " + key);
        }
        return found;
    }

    private static double number(String text) {
        return Double.parseDouble(text);
    }

    private static List<String> lines(String name) {
        try (var stream = BeastFile.class.getResourceAsStream(FOLDER + name)) {
            if (stream == null) {
                throw new IllegalStateException("缺少野兽数据：" + FOLDER + name);
            }
            return new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).lines()
                    .filter(line -> !line.isBlank()).toList();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
