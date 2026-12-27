package dev.kizuna.meridian.wildbeasts.server;

import dev.kizuna.meridian.human.server.HumanContent;
import dev.kizuna.meridian.protocol.AddonProtobuf;
import dev.kizuna.meridian.protocol.pb.AddonMessages.*;
import dev.kizuna.meridian.protocol.pb.BodyMessages.*;
import dev.kizuna.meridian.server.AddonRegistry;
import java.util.TreeSet;

/**
 * 野兽内容包：每种兽一份身体模板。四足身体不从人体派生，部位、组织、器官、经脉都是
 * 本仓自己的 ID 和种类；鸟、蛇各有一套构型。人体包只拿来对齐协议版本和宿主清单。
 */
public final class WildBeastContent {
    public static final String NAMESPACE = "meridian_wild_beasts";
    public static final int CONTENT_VERSION = 1;

    private WildBeastContent() { }

    public static AddonBundle bundle() {
        var human = HumanContent.bundle();
        var bundle = AddonBundle.newBuilder()
                .setSchemaVersion(human.getSchemaVersion())
                .setManifest(manifest(human.getManifest()));
        var tissueKinds = new TreeSet<String>();
        var organKinds = new TreeSet<String>();
        for (var species : BeastSpecies.values()) {
            var structure = species.build().structure();
            bundle.addTemplates(BodyTemplate.newBuilder()
                    .setReference(TemplateReference.newBuilder().setId(species.qualifiedId())
                            .setVersion(CONTENT_VERSION))
                    .setStructure(structure));
            structure.getTissuesList().forEach(tissue -> tissueKinds.add(tissue.getKind()));
            structure.getOrgansList().forEach(organ -> organKinds.add(organ.getKind()));
        }
        tissueKinds.forEach(kind -> bundle.addSymbols(symbol(kind, ContentSymbolKind.TISSUE_KIND)));
        organKinds.forEach(kind -> bundle.addSymbols(symbol(kind, ContentSymbolKind.ORGAN_KIND)));
        var built = bundle.build();
        AddonProtobuf.validateBundle(built);
        return built;
    }

    public static BodyTemplate template(BeastSpecies species) {
        return bundle().getTemplatesList().stream()
                .filter(template -> template.getReference().getId().equals(species.qualifiedId()))
                .findFirst().orElseThrow();
    }

    private static AddonManifest manifest(AddonManifest human) {
        // 不引用人体的组织或器官种类，所以不声明对 human 的内容依赖。
        return AddonManifest.newBuilder()
                .setNamespace(NAMESPACE)
                .setContentVersion(CONTENT_VERSION)
                .setApiVersions(human.getApiVersions())
                .addAllSupportedHosts(human.getSupportedHostsList())
                .addRequiredCapabilities(AddonRegistry.BODY_TEMPLATES)
                .addRequiredCapabilities("meridian:organ_intake_v1")
                .addRequiredCapabilities("meridian:passive_qi_flow_v1")
                .addRequiredCapabilities("meridian:organ_endurance_v1")
                .addRequiredCapabilities("meridian:tissue_recovery_v2")
                .build();
    }

    private static ContentSymbol symbol(String id, ContentSymbolKind kind) {
        return ContentSymbol.newBuilder().setId(id).setKind(kind).build();
    }
}
