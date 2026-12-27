package dev.kizuna.meridian.wildbeasts.fabric;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.tomlj.Toml;
import org.tomlj.TomlTable;

/** {@code meridian-wild-beasts.toml}：各档出生几率和刷新快慢。缺文件时写出随包配置；没写的键取随包值。 */
record WildBeastConfig(double wanderingChance, double trueQiChance, double spawnChance, int spawnIntervalSeconds,
                       int maxBeasts) {
    static final String FILE = "meridian-wild-beasts.toml";
    private static final String WANDERING = "wandering_qi_chance";
    private static final String TRUE_QI = "true_qi_chance";
    private static final String SPAWN_CHANCE = "spawn_chance";
    private static final String SPAWN_INTERVAL = "spawn_interval_seconds";
    private static final String MAX_BEASTS = "max_beasts";
    private static final int MAX_COUNT = 1_000_000;
    private static final Set<String> KEYS = Set.of(WANDERING, TRUE_QI, SPAWN_CHANCE, SPAWN_INTERVAL, MAX_BEASTS);

    static WildBeastConfig load(Path path) {
        try (var input = WildBeastConfig.class.getResourceAsStream("/" + FILE)) {
            String defaults = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            if (Files.notExists(path)) {
                Files.createDirectories(path.toAbsolutePath().getParent());
                Files.writeString(path, defaults);
            }
            var packaged = parse(defaults, FILE);
            var table = parse(Files.readString(path), path.toString());
            var config = new WildBeastConfig(ratio(table, packaged, WANDERING, path),
                    ratio(table, packaged, TRUE_QI, path), ratio(table, packaged, SPAWN_CHANCE, path),
                    count(table, packaged, SPAWN_INTERVAL, 1, path), count(table, packaged, MAX_BEASTS, 0, path));
            if (config.wanderingChance + config.trueQiChance > 1) {
                throw new IllegalArgumentException(path + " 的两个出生几率加起来不能超过 1");
            }
            return config;
        } catch (IOException failure) {
            throw new UncheckedIOException("读写野兽配置失败：" + path, failure);
        }
    }

    private static double ratio(TomlTable table, TomlTable packaged, String key, Path path) {
        var source = table.contains(key) ? table : packaged;
        if (!(source.get(key) instanceof Number number) || !(number.doubleValue() >= 0 && number.doubleValue() <= 1)) {
            throw new IllegalArgumentException(path + " 的 " + key + " 应为 0 至 1 的数");
        }
        return number.doubleValue();
    }

    private static int count(TomlTable table, TomlTable packaged, String key, int least, Path path) {
        var source = table.contains(key) ? table : packaged;
        if (!(source.get(key) instanceof Long number) || number < least || number > MAX_COUNT) {
            throw new IllegalArgumentException(path + " 的 " + key + " 应为不小于 " + least + " 的整数");
        }
        return number.intValue();
    }

    private static TomlTable parse(String text, String origin) {
        var table = Toml.parse(text);
        if (table.hasErrors()) {
            throw new IllegalArgumentException(origin + "：" + table.errors());
        }
        for (String key : table.keySet()) {
            if (!KEYS.contains(key)) {
                throw new IllegalArgumentException(origin + " 包含未知的键：" + key);
            }
        }
        return table;
    }
}
