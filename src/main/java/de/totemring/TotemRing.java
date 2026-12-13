package de.totemring;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class TotemRing implements ClientModInitializer {
    public static float ringSeconds = 1.2f; // Dauer der Animation
    public static float thickness = 1f;
    public static int killSound = 1; // 0 = aus
    public static final String[] SOUND_NAMES = {"AUS", "Donner", "Amboss", "Level-Up", "Wither", "Drache"};
    public static float size = 2.0f; // Durchmesser in Bloecken
    private static final Path CONFIG = FabricLoader.getInstance().getConfigDir().resolve("totemring.txt");
    private static final List<Ring> RINGS = new ArrayList<>();
    public static int color = 0xFF33CC;
    public static int[] deathColors = {0x66CCFF, 0x66CCFF, 0x99FFEE, 0xFFD000, 0xFF5533,
            0xBB55FF, 0xFF33CC, 0xCCCCCC, 0x33FF66}; // eine Farbe pro Animation
    public static int deathStyle = 1; // 0 = aus
    public static float boltSeconds = 1.2f;

    private record Ring(Vec3 pos, long start) {}

    public static void strike(Vec3 pos, String name) {
        DeathEffects.add(pos, name);
        playKillSound(pos);
    }

    public static void playKillSound(Vec3 pos) {
        Minecraft client = Minecraft.getInstance();
        if (client.level == null) return;
        switch (killSound) {
            case 1 -> {
                play(client, pos, SoundEvents.LIGHTNING_BOLT_THUNDER, 10000f, 0.9f);
                play(client, pos, SoundEvents.LIGHTNING_BOLT_IMPACT, 2f, 0.6f);
            }
            case 2 -> play(client, pos, SoundEvents.ANVIL_LAND, 3f, 1f);
            case 3 -> play(client, pos, SoundEvents.PLAYER_LEVELUP, 3f, 1f);
            case 4 -> play(client, pos, SoundEvents.WITHER_SPAWN, 3f, 1f);
            case 5 -> play(client, pos, SoundEvents.ENDER_DRAGON_GROWL, 3f, 1f);
            default -> {}
        }
    }

    private static void play(Minecraft client, Vec3 pos, SoundEvent sound, float volume, float pitch) {
        client.level.playLocalSound(pos.x, pos.y, pos.z, sound, SoundSource.MASTER, volume, pitch, false);
    }

    public static void save() {
        try { Files.writeString(CONFIG, color + " " + size + " " + java.util.Arrays.stream(deathColors)
                .mapToObj(Integer::toString).collect(java.util.stream.Collectors.joining(",")) + " " + deathStyle + " " + killSound + " " + boltSeconds + " " + ringSeconds + " " + thickness); }
        catch (IOException e) { e.printStackTrace(); }
    }

    @Override
    public void onInitializeClient() {
        try {
            if (Files.exists(CONFIG)) {
                String[] parts = Files.readString(CONFIG).trim().split(" ");
                color = Integer.parseInt(parts[0]);
                if (parts.length > 1) size = Float.parseFloat(parts[1]);
                if (parts.length > 4) {
                    String[] list = parts[2].split(",");
                    for (int i = 0; i < list.length && i < deathColors.length; i++) {
                        deathColors[i] = Integer.parseInt(list[i]);
                    }
                    if (list.length == 1) deathColors[1] = deathColors[0]; // alte Blitzfarbe
                    deathStyle = parts[3].equals("true") ? 1 : parts[3].equals("false") ? 0 : Integer.parseInt(parts[3]);
                    killSound = parts[4].equals("true") ? 1 : parts[4].equals("false") ? 0 : Integer.parseInt(parts[4]);
                }
                if (parts.length > 5) boltSeconds = Float.parseFloat(parts[5]);
                if (parts.length > 7) {
                    ringSeconds = Float.parseFloat(parts[6]);
                    thickness = Float.parseFloat(parts[7]);
                }
            }
        } catch (IOException | NumberFormatException e) { e.printStackTrace(); }

        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("totemring", "main"));
        KeyMapping key = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.totemring.menu", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (key.consumeClick()) client.setScreenAndShow(new ColorScreen());
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> { RINGS.clear(); DeathEffects.clear(); });
        LevelRenderEvents.COLLECT_SUBMITS.register(TotemRing::render);
    }

    private static void render(LevelRenderContext ctx) {
        long now = System.currentTimeMillis();
        RINGS.removeIf(r -> now - r.start() >= (long) (ringSeconds * 1000));
        DeathEffects.render(ctx);
        if (RINGS.isEmpty()) return;

        Vec3 cam = ctx.levelState().cameraRenderState.pos;
        PoseStack poseStack = ctx.poseStack();

        for (Ring ring : RINGS) {
            float t = (now - ring.start()) / (ringSeconds * 1000);
            float radius = size / 2 * (1 - (1 - t) * (1 - t) * (1 - t)); // weiches Auslaufen
            float alpha = t < 0.5f ? 1f : (1 - t) * 2; // ab der Haelfte verblassen
            float x = (float) (ring.pos().x - cam.x);
            float y = (float) (ring.pos().y - cam.y) + 0.03f;
            float z = (float) (ring.pos().z - cam.z);

            // lightning = additiv leuchtend
            ctx.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
                Matrix4f m = pose.pose();
                band(buffer, m, x, y, z, radius - 0.15f * thickness, radius - 0.03f * thickness, 0, alpha * 0.6f);
                band(buffer, m, x, y, z, radius - 0.03f * thickness, radius + 0.03f * thickness, alpha, alpha);
                band(buffer, m, x, y, z, radius + 0.03f * thickness, radius + 0.15f * thickness, alpha * 0.6f, 0);
            });
        }
    }

    private static void band(VertexConsumer b, Matrix4f m, float x, float y, float z,
                             float inner, float outer, float innerA, float outerA) {
        inner = Math.max(inner, 0);
        outer = Math.max(outer, 0);
        int segments = 64;
        for (int i = 0; i < segments; i++) {
            double a1 = Math.PI * 2 * i / segments;
            double a2 = Math.PI * 2 * (i + 1) / segments;
            float c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float c2 = (float) Math.cos(a2), s2 = (float) Math.sin(a2);
            float[][] v = {
                    {x + c1 * inner, z + s1 * inner, innerA},
                    {x + c1 * outer, z + s1 * outer, outerA},
                    {x + c2 * outer, z + s2 * outer, outerA},
                    {x + c2 * inner, z + s2 * inner, innerA}};
            // beide Seiten zeichnen, damit man den Ring von oben und unten sieht
            for (int k = 0; k < 4; k++) vertex(b, m, v[k], y);
            for (int k = 3; k >= 0; k--) vertex(b, m, v[k], y);
        }
    }

    private static void vertex(VertexConsumer b, Matrix4f m, float[] v, float y) {
        b.addVertex(m, v[0], y, v[1])
         .setColor((color >> 16) & 255, (color >> 8) & 255, color & 255, (int) (v[2] * 255));
    }
}
