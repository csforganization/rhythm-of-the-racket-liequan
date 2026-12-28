package io.github.hiroaaaa.ballsports.core.match;

import java.util.function.Function;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;

/** Keep name snapshots in the existing string fields, but resolve model names in the viewer's language. */
public final class ParticipantNames {
    private static final String PREFIX = "[bs]";
    private static final Pattern MODEL_KEY = Pattern.compile("model\\.[a-zA-Z0-9_./-]+\\.name");
    private static Function<Entity, String> maidModel = entity -> null;

    private ParticipantNames() {
    }

    public static void registerMaidModels(Function<Entity, String> model) {
        maidModel = model;
    }

    public static String snapshot(Entity entity) {
        if (entity == null) return "";
        String model = maidModel.apply(entity);
        if (model == null) return literal(entity.getDisplayName().getString());
        Component custom = entity.getCustomName();
        if (custom != null && !custom.getString().trim().isEmpty()) return literal(custom.getString());
        Component name = entity.getName();
        String key = name.getContents() instanceof TranslatableContents
                ? ((TranslatableContents) name.getContents()).getKey() : "";
        return modelName(model, key, name.getString());
    }

    static String modelName(String model, String key, String fallback) {
        if ("model.geckolib.winefox.name".equals(key) || "entity.touhou_little_maid.maid".equals(key)) {
            if ("geckolib:winefox".equals(model)) return PREFIX + "wine_fox";
            if ("geckolib:winefox_blue".equals(model)) return PREFIX + "snow_fox";
        }
        if (MODEL_KEY.matcher(key).matches()) return PREFIX + key;
        if ("entity.touhou_little_maid.maid".equals(key)) return PREFIX + "maid";
        return literal(fallback);
    }

    static String literal(String text) {
        return text.startsWith(PREFIX) ? PREFIX + text : text;
    }

    public static MutableComponent component(String value) {
        if (value == null || value.isEmpty()) return Component.empty();
        if (!value.startsWith(PREFIX)) return Component.literal(value);
        String key = value.substring(PREFIX.length());
        if (key.startsWith(PREFIX)) return Component.literal(key);
        if ("wine_fox".equals(key) || "snow_fox".equals(key) || "maid".equals(key)) {
            return Component.translatable("name.ballsports." + key);
        }
        if (MODEL_KEY.matcher(key).matches()) {
            String path = key.substring(6, key.length() - 5);
            return Component.translatableWithFallback(key, path.substring(path.lastIndexOf('.') + 1).replace('_', ' '));
        }
        return Component.literal(value);
    }

    public static String display(String value) {
        return value != null && value.startsWith(PREFIX) ? component(value).getString() : value;
    }

    /** The shortest existing name field on the wire uses a 64-character limit. */
    public static String bounded(String value) {
        if (value == null) return "";
        if (value.length() <= 64) return value;
        if (value.startsWith(PREFIX + "model.")) return PREFIX + "maid";
        return value.substring(0, Character.isHighSurrogate(value.charAt(63)) ? 63 : 64);
    }
}
