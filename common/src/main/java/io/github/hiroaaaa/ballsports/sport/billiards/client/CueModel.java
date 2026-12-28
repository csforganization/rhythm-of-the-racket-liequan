package io.github.hiroaaaa.ballsports.sport.billiards.client;

import io.github.hiroaaaa.ballsports.core.client.render.EquipmentModel;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** The two bundled OBJ files use one 8-strip material atlas and positive v/vt/vn indices. */
public final class CueModel {
    private CueModel() {
    }

    public static ItemModel bake(ModelRenderProperties properties, Matrix4fc transform, boolean rest) {
        String path = "/assets/ballsports/models/item/" + (rest ? "billiards_rest_cue" : "billiards_cue") + ".obj";
        EquipmentModel.Builder out = new EquipmentModel.Builder(properties, transform, null, 0);
        TextureAtlasSprite sprite = out.sprite();
        List<Vector3f> vertices = new ArrayList<>();
        List<Long> uvs = new ArrayList<>();
        try (InputStream stream = CueModel.class.getResourceAsStream(path)) {
            if (stream == null) throw new IOException("Missing cue model " + path);
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] tokens = line.trim().split("\\s+");
                    switch (tokens[0]) {
                        case "v":
                            vertices.add(new Vector3f(Float.parseFloat(tokens[1]), Float.parseFloat(tokens[2]), Float.parseFloat(tokens[3])));
                            break;
                        case "vt":
                            uvs.add(UVPair.pack(sprite.getU(Float.parseFloat(tokens[1])), sprite.getV(Float.parseFloat(tokens[2]))));
                            break;
                        case "f":
                            Vector3f[] p = new Vector3f[4];
                            long[] uv = new long[4];
                            for (int i = 0; i < 4; i++) {
                                String[] indices = tokens[Math.min(i + 1, tokens.length - 1)].split("/");
                                p[i] = vertices.get(Integer.parseInt(indices[0]) - 1);
                                uv[i] = uvs.get(Integer.parseInt(indices[1]) - 1);
                            }
                            Vector3f normal = new Vector3f(p[1]).sub(p[0]).cross(new Vector3f(p[2]).sub(p[0]));
                            Direction direction = Direction.getApproximateNearest(normal.x, normal.y, normal.z);
                            out.add(new BakedQuad(p[0], p[1], p[2], p[3], uv[0], uv[1], uv[2], uv[3],
                                    direction, out.material(-1, -1)));
                            break;
                        default:
                            break;
                    }
                }
            }
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot bake " + path, ex);
        }
        return out.build();
    }
}
