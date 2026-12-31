package fr.kaliod.energybuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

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
import net.minecraft.resources.Identifier;

public final class EnergyBuilderClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
        Identifier.fromNamespaceAndPath("energybuilder", "builder"));
    private static final KeyMapping OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping(
        "key.energybuilder.open", InputConstants.Type.KEYBOARD, InputConstants.KEY_G, CATEGORY));
    private static final KeyMapping OPEN_FALLBACK = KeyMappingHelper.registerKeyMapping(new KeyMapping(
        "key.energybuilder.open_fallback", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, CATEGORY));

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (OPEN.consumeClick() || OPEN_FALLBACK.consumeClick()) {
                if (client.player != null && !(client.screen instanceof BuilderScreen)) {
                    client.gui.setScreen(new BuilderScreen());
                }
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

        private int activeTab = 0;
        private String statusMessage = "";

        private BuilderScreen() {
            super(Component.literal("Energy Builder"));
            loadCustomPreset();
        }

        @Override
        protected void init() {
            int panelWidth = Math.min(900, this.width - 32);
            int panelLeft = (this.width - panelWidth) / 2;
            int previewWidth = Math.max(210, Math.min(300, panelWidth / 3));
            int controlsLeft = panelLeft + previewWidth + 14;
            int controlsWidth = panelWidth - previewWidth - 14;
            int gap = 8;
            int columnWidth = (controlsWidth - gap) / 2;
            int top = 120;

            String[] tabs = {"Créer", "Modèles", "Aide"};
            int tabGap = 8;
            int tabWidth = (panelWidth - tabGap * 2) / 3;
            for (int i = 0; i < tabs.length; i++) {
                final int selectedTab = i;
                int x = panelLeft + i * (tabWidth + tabGap);
                addButton((activeTab == i ? "◆ " : "") + tabs[i], x, 76, tabWidth, () -> {
                    activeTab = selectedTab;
                    refresh();
                });
            }

            if (activeTab == 0) {
                addButton("Style : " + PROFILE_NAMES[profileIndex] + "  ›", controlsLeft, top, controlsWidth, () -> {
                    profileIndex = (profileIndex + 1) % PROFILE_NAMES.length;
                    if (profileIndex == 9) loadCustomPreset(); else applyProfile(profileIndex);
                    refresh();
                });
                addButton("Forme : " + SHAPES.get(shapeIndex) + "  ›", controlsLeft, top + 28, columnWidth, () -> {
                    shapeIndex = (shapeIndex + 1) % SHAPES.size(); refresh();
                });
                addButton("Taille : " + SIZES[sizeIndex] + "  ›", controlsLeft + columnWidth + gap, top + 28, columnWidth, () -> {
                    sizeIndex = (sizeIndex + 1) % SIZES.length; refresh();
                });
                addButton("Couleur principale : " + COLOR_NAMES[colorIndex] + "  ›", controlsLeft, top + 56, columnWidth, () -> {
                    colorIndex = (colorIndex + 1) % COLORS.length; refresh();
                });
                addButton("Couleur secondaire : " + COLOR_NAMES[color2Index] + "  ›", controlsLeft + columnWidth + gap, top + 56, columnWidth, () -> {
                    color2Index = (color2Index + 1) % COLORS.length;
                    red2=COLORS[color2Index][0]; green2=COLORS[color2Index][1]; blue2=COLORS[color2Index][2]; refresh();
                });
                addButton("Animation : " + MODES.get(modeIndex) + "  ›", controlsLeft, top + 84, columnWidth, () -> {
                    modeIndex = (modeIndex + 1) % MODES.size(); refresh();
                });
                addButton("Vitesse : " + String.format(java.util.Locale.ROOT, "%.1fx", speedStep / 10.0) + "  ›",
                    controlsLeft + columnWidth + gap, top + 84, columnWidth, () -> {
                        speedStep = speedStep >= 20 ? 5 : speedStep + 5; refresh();
                    });
                addButton("Intensité : " + String.format(java.util.Locale.ROOT, "%.1fx", glowStep / 10.0) + "  ›",
                    controlsLeft, top + 112, columnWidth, () -> {
                        glowStep = glowStep >= 35 ? 5 : glowStep + 5; refresh();
                    });
                addButton("Sauvegarder mon preset", controlsLeft + columnWidth + gap, top + 112, columnWidth, this::saveCustomPreset);
                addButton("Charger mon preset", controlsLeft, top + 140, controlsWidth, () -> {
                    profileIndex=9; loadCustomPreset(); refresh();
                });
            } else if (activeTab == 1) {
                for (int i = 0; i < 9; i++) {
                    final int profile = i;
                    int x = controlsLeft + (i % 2) * (columnWidth + gap);
                    int y = top + (i / 2) * 28;
                    addButton(PROFILE_NAMES[i], x, y, columnWidth, () -> {
                        profileIndex = profile;
                        applyProfile(profile);
                        activeTab = 0;
                        refresh();
                    });
                }
                addButton("Charger mon preset", controlsLeft + columnWidth + gap, top + 4 * 28, columnWidth, () -> {
                    profileIndex = 9; loadCustomPreset(); activeTab = 0; refresh();
                });
            } else {
                addButton("Retour à la création", controlsLeft, top + 116, controlsWidth, () -> {
                    activeTab = 0; refresh();
                });
            }

            int bottomY = this.height - 42;
            int actionGap = 8;
            int actionWidth = (panelWidth - actionGap * 2) / 3;
            addButton("Aperçu", panelLeft, bottomY, actionWidth, () -> sendEffectCommand(true));
            addButton("✦  Placer l’effet", panelLeft + actionWidth + actionGap, bottomY, actionWidth, () -> sendEffectCommand(false));
            addButton("Fermer", panelLeft + (actionWidth + actionGap) * 2, bottomY, actionWidth, () -> this.minecraft.gui.setScreen(null));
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
            if (this.minecraft == null || this.minecraft.player == null || this.minecraft.getConnection() == null) {
                statusMessage = "Entre dans un monde pour utiliser le constructeur.";
                refresh();
                return;
            }
            boolean commandAvailable = this.minecraft.getConnection().getCommands().getRoot().getChild("energybuilder") != null;
            if (!commandAvailable) {
                statusMessage = "Commande absente : mod serveur et permission admin requis.";
                refresh();
                return;
            }
            float[] a = COLORS[colorIndex];
            String command = String.format(java.util.Locale.ROOT,
                "energybuilder %s %s %.2f %.2f %.2f %.2f %.2f %.2f %s %.1f %.1f",
                preview ? "custom-preview" : "custom-create", SHAPES.get(shapeIndex), SIZES[sizeIndex],
                a[0], a[1], a[2], red2, green2, blue2, MODES.get(modeIndex), speedStep / 10.0, glowStep / 10.0);
            this.minecraft.getConnection().sendCommand(command);
            statusMessage = preview
                ? "Aperçu envoyé. Il reste affiché quelques instants ; ajuste puis reclique."
                : "Placement envoyé à " + SHAPES.get(shapeIndex) + " — garde le menu ouvert pour continuer.";
            refresh();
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
                    this.minecraft.gui.hud.setOverlayMessage(Component.literal("Preset personnalisé sauvegardé."), true);
            } catch (IOException ex) {
                if (this.minecraft != null && this.minecraft.player != null)
                    this.minecraft.gui.hud.setOverlayMessage(Component.literal("Impossible de sauvegarder le preset."), true);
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
            int panelWidth = Math.min(900, this.width - 32);
            int left = (this.width - panelWidth) / 2;
            int previewWidth = Math.max(210, Math.min(300, panelWidth / 3));
            int controlsLeft = left + previewWidth + 14;
            int top = 120;

            graphics.text(this.font, "ENERGY BUILDER", left, 24, 0xFFB88CFF, true);
            graphics.text(this.font, "Crée · personnalise · place tes effets", left, 44, 0xFFE0E7FF, true);

            graphics.text(this.font, "APERÇU", left + 10, top + 4, 0xFF69D8FF, true);
            graphics.text(this.font, "Forme : " + SHAPES.get(shapeIndex), left + 10, top + 28, 0xFFFFFFFF, true);
            graphics.text(this.font, "Taille : " + SIZES[sizeIndex] + " blocs", left + 10, top + 46, 0xFFCCD5E5, true);
            graphics.text(this.font, "Couleurs : " + COLOR_NAMES[colorIndex] + " → " + COLOR_NAMES[color2Index],
                left + 10, top + 64, 0xFFCCD5E5, true);
            graphics.text(this.font, "Animation : " + MODES.get(modeIndex), left + 10, top + 82, 0xFFCCD5E5, true);
            graphics.text(this.font, "1. Clique Aperçu pour voir les particules.", left + 10, top + 118, 0xFF9BAAC6, true);
            graphics.text(this.font, "2. Clique Placer l’effet pour l’enregistrer.", left + 10, top + 136, 0xFF9BAAC6, true);
            graphics.text(this.font, "Regarde un bloc pour choisir l’emplacement.", left + 10, top + 154, 0xFF9BAAC6, true);
            graphics.text(this.font, "G ou H : ouvrir · Échap : fermer", left + 10, this.height - 68, 0xFF9BAAC6, true);

            if (activeTab == 2) {
                graphics.text(this.font, "COMMENT UTILISER LE CONSTRUCTEUR", controlsLeft, top + 4, 0xFFB88CFF, true);
                graphics.text(this.font, "1. Choisis un style ou ouvre l’onglet Modèles.", controlsLeft, top + 34, 0xFFFFFFFF, true);
                graphics.text(this.font, "2. Clique les réglages pour faire défiler les options.", controlsLeft, top + 56, 0xFFFFFFFF, true);
                graphics.text(this.font, "3. Regarde un bloc, puis lance l’aperçu.", controlsLeft, top + 78, 0xFFFFFFFF, true);
                graphics.text(this.font, "4. Place l’effet pour le sauvegarder dans le monde.", controlsLeft, top + 100, 0xFFFFFFFF, true);
                graphics.text(this.font, "Le serveur doit avoir le mod et les droits admin.", controlsLeft, top + 122, 0xFFFFCC77, true);
            }
            if (!statusMessage.isEmpty()) {
                graphics.text(this.font, statusMessage, controlsLeft, this.height - 68,
                    statusMessage.startsWith("Commande absente") ? 0xFFFF7777 : 0xFF79E0A3, true);
            }
        }
    }
}
