package fr.kaliod.energybuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class EnergyBuilderClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
        ResourceLocation.fromNamespaceAndPath("energybuilder", "builder"));
    private static final KeyMapping OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping(
        "key.energybuilder.open", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY));

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            while (OPEN.consumeClick()) {
                if (client.player != null) client.setScreen(new BuilderScreen());
            }
        });
    }

    private static final class BuilderScreen extends Screen {
        private static final List<String> SHAPES = List.of("column", "holo_column", "energy_column", "helix", "double_helix", "circle", "spiral", "sphere", "cube", "star");
        private static final List<String> MODES = List.of("wave", "rotate", "orbit", "pulse", "breathe", "flicker", "static");
        private static final float[] SIZES = {1, 1.5f, 2, 2.5f, 3, 4, 5, 6, 8};
        private static final float[][] COLORS = {
            {0.05f, 0.8f, 1.0f}, {0.55f, 0.12f, 1.0f}, {1.0f, 0.28f, 0.04f},
            {0.1f, 1.0f, 0.35f}, {1.0f, 0.78f, 0.12f}, {1.0f, 0.2f, 0.65f}
        };
        private static final String[] COLOR_NAMES = {"Cyan", "Violet", "Orange", "Vert", "Or", "Rose"};
        private static final String[] PROFILE_NAMES = {"Colonne néon", "Hologramme", "Portail", "Réacteur", "Cristal", "Étoile", "Colonne solide", "Colonne holo", "Noyau énergie", "Mon preset"};

        private int shapeIndex = 0;
        private int modeIndex = 0;
        private int colorIndex = 0;
        private int color2Index = 1;
        private int sizeIndex = 4;
        private int profileIndex = 0;
        private int speedStep = 10;
        private int glowStep = 15;
        private float red2 = 0.55f, green2 = 0.12f, blue2 = 1.0f;

        private BuilderScreen() {
            super(Component.literal("Energy Builder"));
            loadCustomPreset();
        }

        @Override
        protected void init() {
            int w = 196;
            int gap = 8;
            int left = (this.width - (w * 2 + gap)) / 2;
            int right = left + w + gap;
            int top = Math.max(28, (this.height - 230) / 2);
            addButton("Style : " + PROFILE_NAMES[profileIndex], left, top, w * 2 + gap, () -> {
                profileIndex = (profileIndex + 1) % PROFILE_NAMES.length;
                if (profileIndex == 9) loadCustomPreset(); else applyProfile(profileIndex);
                refresh();
            });
            addButton("Forme : " + SHAPES.get(shapeIndex), left, top + 28, w, () -> {
                shapeIndex = (shapeIndex + 1) % SHAPES.size(); refresh();
            });
            addButton("Taille : " + SIZES[sizeIndex], right, top + 28, w, () -> {
                sizeIndex = (sizeIndex + 1) % SIZES.length; refresh();
            });
            addButton("Couleur A : " + COLOR_NAMES[colorIndex], left, top + 54, w, () -> {
                colorIndex = (colorIndex + 1) % COLORS.length; refresh();
            });
            addButton("Couleur B : " + COLOR_NAMES[color2Index], right, top + 54, w, () -> {
                color2Index = (color2Index + 1) % COLORS.length;
                red2=COLORS[color2Index][0]; green2=COLORS[color2Index][1]; blue2=COLORS[color2Index][2]; refresh();
            });
            addButton("Animation : " + MODES.get(modeIndex), left, top + 80, w, () -> {
                modeIndex = (modeIndex + 1) % MODES.size(); refresh();
            });
            addButton("Vitesse : " + String.format(java.util.Locale.ROOT, "%.1f", speedStep / 10.0), right, top + 80, w, () -> {
                speedStep = speedStep >= 20 ? 5 : speedStep + 5; refresh();
            });
            addButton("Lueur : " + String.format(java.util.Locale.ROOT, "%.1f", glowStep / 10.0), left, top + 106, w, () -> {
                glowStep = glowStep >= 35 ? 5 : glowStep + 5; refresh();
            });
            addButton("Sauver mon preset", right, top + 106, w, this::saveCustomPreset);
            addButton("Charger mon preset", left, top + 132, w, () -> { profileIndex=9; loadCustomPreset(); refresh(); });
            addButton("Aperçu", left, top + 164, w, () -> sendEffectCommand(true));
            addButton("Placer l’effet", right, top + 164, w, () -> sendEffectCommand(false));
            addButton("Fermer", left, top + 192, w * 2 + gap, () -> this.minecraft.setScreen(null));
        }

        private void addButton(String label, int x, int y, int width, Runnable action) {
            this.addRenderableWidget(Button.builder(Component.literal(label), button -> action.run())
                .bounds(x, y, width, 20).build());
        }

        private void refresh() {
            this.clearWidgets();
            this.init();
        }

        private void applyProfile(int profile) {
            switch (profile) {
                case 0 -> { shapeIndex=2; sizeIndex=4; colorIndex=0; color2Index=1; modeIndex=0; speedStep=10; glowStep=18; }
                case 1 -> { shapeIndex=1; sizeIndex=5; colorIndex=1; color2Index=0; modeIndex=4; speedStep=8; glowStep=14; }
                case 2 -> { shapeIndex=5; sizeIndex=5; colorIndex=2; color2Index=0; modeIndex=2; speedStep=10; glowStep=20; }
                case 3 -> { shapeIndex=2; sizeIndex=4; colorIndex=0; color2Index=1; modeIndex=3; speedStep=12; glowStep=22; }
                case 4 -> { shapeIndex=8; sizeIndex=3; colorIndex=1; color2Index=5; modeIndex=1; speedStep=5; glowStep=16; }
                case 5 -> { shapeIndex=9; sizeIndex=4; colorIndex=4; color2Index=0; modeIndex=5; speedStep=10; glowStep=20; }
                case 6 -> { shapeIndex=0; sizeIndex=4; colorIndex=0; color2Index=0; modeIndex=6; speedStep=5; glowStep=28; }
                case 7 -> { shapeIndex=1; sizeIndex=5; colorIndex=1; color2Index=0; modeIndex=4; speedStep=8; glowStep=14; }
                case 8 -> { shapeIndex=2; sizeIndex=4; colorIndex=0; color2Index=1; modeIndex=3; speedStep=12; glowStep=24; }
                default -> loadCustomPreset();
            }
            red2=COLORS[color2Index][0]; green2=COLORS[color2Index][1]; blue2=COLORS[color2Index][2];
        }

        private void sendEffectCommand(boolean preview) {
            if (this.minecraft == null || this.minecraft.player == null || this.minecraft.getConnection() == null) return;
            float[] a = COLORS[colorIndex];
            String command = String.format(java.util.Locale.ROOT,
                "energybuilder %s %s %.2f %.2f %.2f %.2f %.2f %.2f %s %.1f %.1f",
                preview ? "custom-preview" : "custom-create", SHAPES.get(shapeIndex), SIZES[sizeIndex],
                a[0], a[1], a[2], red2, green2, blue2, MODES.get(modeIndex), speedStep / 10.0, glowStep / 10.0);
            this.minecraft.getConnection().sendCommand(command);
            this.minecraft.setScreen(null);
        }

        private Path presetFile() {
            return FabricLoader.getInstance().getConfigDir().resolve("energybuilder").resolve("client-preset.txt");
        }

        private void saveCustomPreset() {
            try {
                Path file = presetFile();
                Files.createDirectories(file.getParent());
                float[] a = COLORS[colorIndex];
                Files.writeString(file, String.join("\t", SHAPES.get(shapeIndex), Integer.toString(sizeIndex),
                    Integer.toString(colorIndex), Integer.toString(color2Index), MODES.get(modeIndex),
                    Integer.toString(speedStep), Integer.toString(glowStep),
                    Float.toString(red2), Float.toString(green2), Float.toString(blue2)), StandardCharsets.UTF_8);
                profileIndex = 9;
                refresh();
                if (this.minecraft != null && this.minecraft.player != null)
                    this.minecraft.player.displayClientMessage(Component.literal("Preset personnalisé sauvegardé."), true);
            } catch (IOException ex) {
                if (this.minecraft != null && this.minecraft.player != null)
                    this.minecraft.player.displayClientMessage(Component.literal("Impossible de sauvegarder le preset."), true);
            }
        }

        private void loadCustomPreset() {
            try {
                Path file = presetFile();
                if (!Files.exists(file)) return;
                String[] p = Files.readString(file, StandardCharsets.UTF_8).trim().split("\\t");
                if (p.length != 10) return;
                shapeIndex=Math.max(0, SHAPES.indexOf(p[0])); sizeIndex=Integer.parseInt(p[1]);
                colorIndex=Integer.parseInt(p[2]); color2Index=Integer.parseInt(p[3]);
                modeIndex=Math.max(0, MODES.indexOf(p[4])); speedStep=Integer.parseInt(p[5]); glowStep=Integer.parseInt(p[6]);
                red2=Float.parseFloat(p[7]); green2=Float.parseFloat(p[8]); blue2=Float.parseFloat(p[9]);
            } catch (Exception ignored) {
                // Keep the built-in defaults when the local preset file is missing or invalid.
            }
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics) {
            super.extractRenderState(graphics);
            graphics.text(this.font, "Choisis un style, ajuste-le, puis prévisualise ou place-le.", (this.width - 320) / 2,
                Math.max(10, (this.height - 230) / 2 - 18), 0xFFE0E7FF, true);
            graphics.text(this.font, "Touche d’ouverture : G (modifiable dans Options > Contrôles).",
                (this.width - 300) / 2, this.height - 24, 0xFF9BAAC6, true);
        }
    }
}
