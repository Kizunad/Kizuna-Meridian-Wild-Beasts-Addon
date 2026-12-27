package dev.kizuna.meridian.wildbeasts.tooling;

import dev.kizuna.meridian.wildbeasts.server.WildBeastContent;
import dev.kizuna.meridian.protocol.AddonProtobuf;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** 把野兽的公开内容包导出到类路径约定的位置，功法目录靠它找到绑定的模板。 */
public final class ExportBeastBundle {
    private ExportBeastBundle() {
        // 只由构建任务调用。
    }

    public static void main(String[] args) throws IOException {
        var output = Path.of(args[0]).resolve("META-INF/kizuna_meridian/addons/meridian_wild_beasts.pb");
        Files.createDirectories(output.getParent());
        Files.write(output, AddonProtobuf.encodeBundle(WildBeastContent.bundle()));
    }
}
