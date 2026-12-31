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
import net.minecraft.client.input.MouseButtonEvent;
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
                if (client.player != null) client.gui.setScreen(new BuilderScreen());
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
        private static final String[] TABS = {"Créer", "Modèles", "Bibliothèque", "Édition", "Import / Export", "Réglages"};

        private int shapeIndex = 0, modeIndex = 0, colorIndex = 0, color2Index = 1, sizeIndex = 4;
        private int profileIndex = 0, speedStep = 10, glowStep = 15, activeTab = 0;
        private float red2 = 0.55f, green2 = 0.12f, blue2 = 1.0f;
        private boolean gradient = true;
        private String statusMessage = "";

        private BuilderScreen() {
            super(Component.literal("Energy Builder"));
            loadCustomPreset();
        }

        private int panelWidth() { return Math.max(300, Math.min(1180, this.width - 20)); }
        private int panelLeft() { return (this.width - panelWidth()) / 2; }
        private int previewWidth() { return (int)(panelWidth() * 0.405); }
        private int controlsLeft() { return panelLeft() + previewWidth() + 10; }
        private int controlsWidth() { return panelWidth() - previewWidth() - 10; }
        private int contentTop() { return 108; }
        private int contentBottom() { return this.height - 76; }

        @Override
        protected void init() {
            int left = panelLeft(), width = panelWidth(), top = contentTop(), bottom = contentBottom();
            int gap = 5, tabW = (width - gap * (TABS.length - 1)) / TABS.length;
            for (int i = 0; i < TABS.length; i++) {
                final int selectedTab = i;
                int tx = left + i * (tabW + gap);
                addHitbox(tx, 62, tabW, 34, () -> { activeTab = selectedTab; refresh(); });
            }

            int right = controlsLeft(), controlW = controlsWidth() - 8;
            int panelY = top + 8, panelH = bottom - top - 16;
            if (activeTab == 0) {
                addHitbox(right + 10, panelY + 31, controlW - 20, 48, () -> {
                    profileIndex = (profileIndex + 1) % PROFILE_NAMES.length;
                    if (profileIndex == 9) loadCustomPreset(); else applyProfile(profileIndex);
                });
                int settingsY = panelY + 88, cellW = controlW / 2 - 20;
                addHitbox(right + controlW - 62, settingsY, 55, 28, () -> gradient = !gradient);
                addHitbox(right + 16, settingsY + 30, cellW, 25, () -> handleCreateClick(right + 20, settingsY + 42, panelY));
                addHitbox(right + controlW / 2 + 4, settingsY + 30, cellW, 25, () -> handleCreateClick(right + controlW - 20, settingsY + 42, panelY));
                addHitbox(right + 16, settingsY + 58, cellW, 25, () -> handleCreateClick(right + 20, settingsY + 70, panelY));
                addHitbox(right + controlW / 2 + 4, settingsY + 58, cellW, 25, () -> handleCreateClick(right + controlW - 20, settingsY + 70, panelY));
                addHitbox(right + 16, settingsY + 86, cellW, 25, () -> handleCreateClick(right + 20, settingsY + 98, panelY));
                addHitbox(right + controlW / 2 + 4, settingsY + 86, cellW, 25, () -> handleCreateClick(right + controlW - 20, settingsY + 98, panelY));
                int advancedY = panelY + panelH - 70;
                addHitbox(right + 16, advancedY + 27, cellW, 25, () -> speedStep = speedStep >= 25 ? 5 : speedStep + 5);
                addHitbox(right + controlW / 2 + 4, advancedY + 27, cellW, 25, () -> glowStep = glowStep >= 35 ? 5 : glowStep + 5);
            } else if (activeTab == 1) {
                int gap2 = 8, cardW = (controlW - 30 - gap2) / 2, cardH = Math.min(48, (panelH - 68) / 5);
                for (int i = 0; i < PROFILE_NAMES.length; i++) {
                    final int profile = i;
                    int cx = right + 10 + (i % 2) * (cardW + gap2), cy = panelY + 54 + (i / 2) * (cardH + 7);
                    addHitbox(cx, cy, cardW, cardH, () -> {
                        profileIndex = profile;
                        if (profile == 9) loadCustomPreset(); else applyProfile(profile);
                        activeTab = 0;
                        refresh();
                    });
                }
            } else if (activeTab == 2) {
                addHitbox(right + 12, panelY + 165, controlW - 24, 48, this::saveCustomPreset);
                addHitbox(right + 12, panelY + 221, controlW - 24, 48, () -> {
                    profileIndex = 9; loadCustomPreset(); activeTab = 0; refresh();
                });
            } else if (activeTab == 3) {
                addHitbox(right + 12, panelY + 164, controlW - 24, 38, () -> sendSimpleCommand("undo"));
                addHitbox(right + 12, panelY + 207, controlW - 24, 38, () -> sendSimpleCommand("redo"));
                addHitbox(right + 12, panelY + 250, controlW - 24, 38, () -> sendSimpleCommand("remove-selected"));
            }

            int footerY = this.height - 63, x = left + 10, usable = width - 20, actionGap = 6;
            int[] widths = {76, 80, 93, Math.max(126, usable / 5), 104, 78};
            Runnable[] actions = {
                () -> sendSimpleCommand("undo"),
                () -> sendSimpleCommand("redo"),
                this::previewInMenu,
                () -> sendEffectCommand(false),
                this::saveCustomPreset,
                () -> { if (this.minecraft != null) this.minecraft.gui.setScreen(null); }
            };
            for (int i = 0; i < widths.length; i++) {
                final Runnable action = actions[i];
                addHitbox(x, footerY + 8, widths[i], 38, action);
                x += widths[i] + actionGap;
            }
        }

        private void addHitbox(int x, int y, int width, int height, Runnable action) {
            this.addRenderableWidget(Button.builder(Component.empty(), button -> action.run())
                .bounds(x, y, width, height).build());
        }

        private void refresh() {
            this.clearWidgets();
            this.init();
        }

        private void handleCreateClick(double mx, double my, int top) {
            int x = controlsLeft(), w = controlsWidth();
            if (my < top + 64) {
                profileIndex = (profileIndex + 1) % PROFILE_NAMES.length;
                if (profileIndex == 9) loadCustomPreset(); else applyProfile(profileIndex);
                return;
            }
            int settingsTop = top + 88;
            int col = mx < x + w / 2.0 ? 0 : 1;
            if (my >= settingsTop && my < settingsTop + 28) {
                if (col == 1) gradient = !gradient;
                return;
            }
            if (my >= settingsTop + 28 && my < settingsTop + 116) {
                int row = (int)((my - (settingsTop + 30)) / 28);
                if (row == 0) {
                    if (col == 0) shapeIndex = (shapeIndex + 1) % SHAPES.size();
                    else sizeIndex = (sizeIndex + 1) % SIZES.length;
                } else if (row == 1) {
                    if (col == 0) colorIndex = (colorIndex + 1) % COLORS.length;
                    else {
                        color2Index = (color2Index + 1) % COLORS.length;
                        red2 = COLORS[color2Index][0]; green2 = COLORS[color2Index][1]; blue2 = COLORS[color2Index][2];
                    }
                } else {
                    if (col == 0) modeIndex = (modeIndex + 1) % MODES.size();
                    else glowStep = glowStep >= 35 ? 5 : glowStep + 5;
                }
                return;
            }
            int advancedTop = top + 200;
            if (my >= advancedTop && my < advancedTop + 86) {
                if (mx < x + w / 2.0) speedStep = speedStep >= 25 ? 5 : speedStep + 5;
                else glowStep = glowStep >= 35 ? 5 : glowStep + 5;
            }
        }

        private void handleModelsClick(double mx, double my, int top) {
            int x = controlsLeft(), w = controlsWidth(), gap = 8;
            int cardW = (w - gap) / 2, cardH = 48;
            int startY = top + 12;
            for (int i = 0; i < PROFILE_NAMES.length; i++) {
                int cx = x + (i % 2) * (cardW + gap);
                int cy = startY + (i / 2) * (cardH + 8);
                if (mx >= cx && mx <= cx + cardW && my >= cy && my <= cy + cardH) {
                    profileIndex = i;
                    if (i == 9) loadCustomPreset(); else applyProfile(i);
                    activeTab = 0;
                    return;
                }
            }
        }

        private void handleLibraryClick(double mx, double my, int top) {
            int x = controlsLeft(), y = top + 24, w = controlsWidth();
            if (my < y + 54) saveCustomPreset();
            else if (my < y + 120) { profileIndex = 9; loadCustomPreset(); activeTab = 0; }
            else statusMessage = "Ton preset personnel est enregistré dans config/energybuilder/client-preset.txt.";
        }

        private void handleEditClick(double mx, double my, int top) {
            if (my >= top + 166 && my < top + 205) sendSimpleCommand("undo");
            else if (my >= top + 209 && my < top + 248) sendSimpleCommand("redo");
            else if (my >= top + 252 && my < top + 291) sendSimpleCommand("remove-selected");
            else statusMessage = "Sélectionne d’abord une création avec la baguette Energy Builder.";
        }

        private void previewInMenu() {
            activeTab = 0;
            statusMessage = "Aperçu affiché dans le panneau de gauche. Aucun effet n’a été placé.";
            refresh();
        }

        private void sendSimpleCommand(String command) {
            if (this.minecraft != null && this.minecraft.player != null && this.minecraft.getConnection() != null) {
                this.minecraft.getConnection().sendCommand("energybuilder " + command);
                statusMessage = command.equals("undo") ? "Annulation envoyée au serveur." : "Rétablissement envoyé au serveur.";
            } else statusMessage = "Entre dans un monde pour utiliser cette action.";
        }

        private void sendEffectCommand(boolean preview) {
            if (this.minecraft == null || this.minecraft.player == null || this.minecraft.getConnection() == null) {
                statusMessage = "Entre dans un monde pour utiliser le constructeur.";
                return;
            }
            float[] a = COLORS[colorIndex];
            String command = String.format(java.util.Locale.ROOT,
                "energybuilder %s %s %.2f %.2f %.2f %.2f %.2f %.2f %.2f %s %.1f %.1f",
                preview ? "custom-preview" : "custom-create", SHAPES.get(shapeIndex), SIZES[sizeIndex],
                a[0], a[1], a[2], gradient ? red2 : a[0], gradient ? green2 : a[1], gradient ? blue2 : a[2],
                MODES.get(modeIndex), speedStep / 10.0, glowStep / 10.0);
            this.minecraft.getConnection().sendCommand(command);
            statusMessage = preview ? "Aperçu particules envoyé au serveur." : "Placement envoyé · regarde la confirmation dans le chat.";
        }

        private Path presetFile() {
            return FabricLoader.getInstance().getConfigDir().resolve("energybuilder").resolve("client-preset.txt");
        }

        private void saveCustomPreset() {
            try {
                Path file = presetFile();
                Files.createDirectories(file.getParent());
                Files.writeString(file, String.join("\t", SHAPES.get(shapeIndex), Integer.toString(sizeIndex),
                    Integer.toString(colorIndex), Integer.toString(color2Index), MODES.get(modeIndex),
                    Integer.toString(speedStep), Integer.toString(glowStep), Boolean.toString(gradient),
                    Float.toString(red2), Float.toString(green2), Float.toString(blue2)), StandardCharsets.UTF_8);
                profileIndex = 9;
                statusMessage = "Preset personnalisé sauvegardé sur ce client.";
            } catch (IOException ex) {
                statusMessage = "Échec de la sauvegarde du preset.";
            }
        }

        private void loadCustomPreset() {
            try {
                Path file = presetFile();
                if (!Files.exists(file)) return;
                String[] p = Files.readString(file, StandardCharsets.UTF_8).trim().split("\\t");
                if (p.length != 11) return;
                shapeIndex = Math.max(0, SHAPES.indexOf(p[0])); sizeIndex = Integer.parseInt(p[1]);
                colorIndex = Integer.parseInt(p[2]); color2Index = Integer.parseInt(p[3]);
                modeIndex = Math.max(0, MODES.indexOf(p[4])); speedStep = Integer.parseInt(p[5]); glowStep = Integer.parseInt(p[6]);
                gradient = Boolean.parseBoolean(p[7]);
                red2 = Float.parseFloat(p[8]); green2 = Float.parseFloat(p[9]); blue2 = Float.parseFloat(p[10]);
            } catch (Exception ignored) {
                // Keep the built-in defaults when the local preset file is missing or invalid.
            }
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
            red2 = COLORS[color2Index][0]; green2 = COLORS[color2Index][1]; blue2 = COLORS[color2Index][2];
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor g) {
            super.extractRenderState(g);
            int left = panelLeft(), width = panelWidth(), top = contentTop(), bottom = contentBottom();
            int previewW = previewWidth(), right = controlsLeft(), controlsW = controlsWidth();

            // Branded header
            g.text(this.font, "✦", left, 20, 0xFF52DFFF, true);
            g.text(this.font, "ENERGY", left + 22, 16, 0xFFF2F4FF, true);
            g.text(this.font, "BUILDER", left + 85, 16, 0xFFB44BFF, true);
            g.text(this.font, "Crée · personnalise · sublime tes effets", left + 22, 37, 0xFFC7CEE8, false);
            panel(g, left + width - 205, 16, 174, 36, 0xB9101326, 0xFF625C94);
            g.text(this.font, "✦  " + PROFILE_NAMES[profileIndex], left + width - 194, 27, 0xFFE2D9FF, true);
            g.text(this.font, "G / H  ·  ÉCHAP", left + width - 195, 43, 0xFF9BA8CC, false);

            // Navigation tabs
            int tabY = 62, tabH = 34, tabGap = 5, tabW = (width - tabGap * (TABS.length - 1)) / TABS.length;
            for (int i = 0; i < TABS.length; i++) {
                int x = left + i * (tabW + tabGap);
                boolean selected = i == activeTab;
                panel(g, x, tabY, tabW, tabH, selected ? 0xFF6523DA : 0xE70D1020,
                    selected ? 0xFFBC55FF : 0xFF44476D);
                g.text(this.font, TABS[i], x + (tabW - this.font.width(TABS[i])) / 2, tabY + 12,
                    selected ? 0xFFFFFFFF : 0xFFD8DDF2, true);
            }

            // Main two-column frame
            panel(g, left, top, width, bottom - top, 0xE70B0D1A, 0xFF535A88);
            int previewX = left + 8, previewY = top + 8, previewH = bottom - top - 16;
            int pW = previewW - 16;
            panel(g, previewX, previewY, pW, previewH, 0xFF10172A, 0xFF29B9FF);
            drawPreview(g, previewX, previewY, pW, previewH);
            panel(g, right, top + 8, controlsW - 8, bottom - top - 16, 0xE90B0D1A, 0xFF555A86);
            if (activeTab == 0) drawCreatePanel(g, right, top + 8, controlsW - 8, bottom - top - 16);
            else if (activeTab == 1) drawModelsPanel(g, right, top + 8, controlsW - 8, bottom - top - 16);
            else drawInfoPanel(g, right, top + 8, controlsW - 8, bottom - top - 16);

            drawFooter(g, left, this.height - 63, width);
        }

        private void drawPreview(GuiGraphicsExtractor g, int x, int y, int w, int h) {
            // A clean in-menu preview: dark sky, horizon, grid floor and a live geometric effect.
            g.fill(x + 2, y + 2, x + w - 2, y + h - 2, 0xFF101A32);
            int horizon = y + (int)(h * 0.68);
            g.fill(x + 2, horizon, x + w - 2, y + h - 2, 0xFF11182A);
            for (int i = 0; i < 7; i++) {
                int gy = horizon + 8 + i * Math.max(4, (h - (horizon-y) - 12) / 7);
                g.fill(x + 4, gy, x + w - 4, gy + 1, 0x263EA5D8);
            }
            for (int i = -4; i <= 4; i++) {
                int gx = x + w / 2 + i * Math.max(12, w / 10);
                line(g, gx, horizon, x + w / 2 + i * 7, y + h - 5, 0x283EA5D8, 1);
            }
            g.fill(x + 12, y + 10, x + 157, y + 34, 0xC80A0D1A);
            g.text(this.font, "✧  APERÇU EN DIRECT", x + 20, y + 18, 0xFF8EE6FF, true);

            int cx = x + w / 2, cy = y + (int)(h * 0.48);
            int radius = Math.max(22, Math.min(w / 4, h / 4));
            radius = (int)(radius * (0.72 + SIZES[sizeIndex] * 0.075));
            int c1 = color(COLORS[colorIndex], 0xFF), c2 = color(gradient ? COLORS[color2Index] : COLORS[colorIndex], 0xFF);
            int glow1 = color(COLORS[colorIndex], 0x30), glow2 = color(gradient ? COLORS[color2Index] : COLORS[colorIndex], 0x38);
            double t = (System.currentTimeMillis() % 8000L) / 8000.0 * Math.PI * 2.0;
            g.text(this.font, PROFILE_NAMES[profileIndex] + "  ·  " + SIZES[sizeIndex] + "x", x + 14, y + h - 31, 0xFFE7E9FF, true);

            if (shapeIndex <= 2) {
                line(g, cx, cy - radius, cx, cy + radius, glow1, 9);
                line(g, cx, cy - radius, cx, cy + radius, c1, 3);
                drawEllipse(g, cx, cy - radius, (int)(radius * 0.64), 10, c2, 54, t);
                drawEllipse(g, cx, cy + radius, (int)(radius * 0.64), 10, c1, 54, -t);
            } else if (shapeIndex == 5) {
                drawEllipse(g, cx, cy, radius, radius / 2, c1, 72, t);
                drawEllipse(g, cx, cy, radius / 2, radius, c2, 72, -t);
            } else if (shapeIndex == 7) {
                drawEllipse(g, cx, cy, radius, radius, c1, 64, t);
                drawEllipse(g, cx, cy, radius / 2, radius, c2, 64, -t);
                drawEllipse(g, cx, cy, radius, radius / 2, c2, 64, t);
            } else if (shapeIndex == 8) {
                drawCube(g, cx, cy, radius, c1, c2);
            } else if (shapeIndex == 9) {
                drawStar(g, cx, cy, radius, c1, c2);
            } else {
                drawHelix(g, cx, cy, radius, c1, c2, t, shapeIndex == 4 ? 2 : 1);
            }

            // Bright core and small sparks make the preview read clearly at Minecraft GUI scale.
            g.fill(cx - 5, cy - 5, cx + 5, cy + 5, 0xFFEAFBFF);
            g.fill(cx - 10, cy - 2, cx + 10, cy + 2, glow1);
            for (int i = 0; i < 14; i++) {
                double a = t * 1.7 + i * Math.PI * 2 / 14;
                int px = cx + (int)(Math.cos(a) * radius * (0.85 + (i % 3) * 0.08));
                int py = cy + (int)(Math.sin(a * 1.37) * radius * 0.78);
                int s = i % 4 == 0 ? 4 : 2;
                g.fill(px - s, py - s, px + s, py + s, i % 2 == 0 ? c1 : c2);
            }
            panel(g, x + 2, y + h - 27, w - 4, 25, 0xB8101422, 0x5548BDEB);
            g.text(this.font, "Aperçu visuel local · les particules apparaissent en jeu", x + 12, y + h - 18, 0xFFC5D5EE, false);
        }

        private void drawCreatePanel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
            g.text(this.font, "✦  FORME SÉLECTIONNÉE", x + 12, y + 12, 0xFFFFD469, true);
            panel(g, x + 10, y + 31, w - 20, 48, 0xFF111426, 0xFF514D7C);
            g.text(this.font, PROFILE_NAMES[profileIndex], x + 20, y + 41, 0xFFFFFFFF, true);
            g.text(this.font, "Forme : " + SHAPES.get(shapeIndex) + "   ·   taille " + SIZES[sizeIndex] + "x",
                x + 20, y + 59, 0xFFB7C0DE, false);
            g.text(this.font, "›", x + w - 24, y + 47, 0xFF55D8FF, true);

            int boxY = y + 88, boxH = Math.min(127, h - 167);
            panel(g, x + 10, boxY, w - 20, boxH, 0xFF101321, 0xFF514D7C);
            g.text(this.font, "PERSONNALISATION", x + 20, boxY + 10, 0xFFF1E8FF, true);
            g.text(this.font, "Dégradé", x + w - 105, boxY + 11, 0xFFB8C1DE, false);
            toggle(g, x + w - 52, boxY + 7, gradient);
            int mid = x + w / 2;
            settingCell(g, x + 16, boxY + 30, w / 2 - 20, "Forme", SHAPES.get(shapeIndex), color(COLORS[colorIndex], 0xFF));
            settingCell(g, mid + 4, boxY + 30, w / 2 - 20, "Taille", SIZES[sizeIndex] + "x", 0xFF9E47FF);
            settingCell(g, x + 16, boxY + 58, w / 2 - 20, "Couleur principale", COLOR_NAMES[colorIndex], color(COLORS[colorIndex], 0xFF));
            settingCell(g, mid + 4, boxY + 58, w / 2 - 20, "Couleur secondaire", COLOR_NAMES[color2Index], color(COLORS[color2Index], 0xFF));
            settingCell(g, x + 16, boxY + 86, w / 2 - 20, "Animation", MODES.get(modeIndex), 0xFFB345FF);
            settingCell(g, mid + 4, boxY + 86, w / 2 - 20, "Intensité", String.format(java.util.Locale.ROOT, "%.1fx", glowStep / 10.0), 0xFF48D9FF);

            int advancedY = y + h - 70;
            panel(g, x + 10, advancedY, w - 20, 58, 0xFF101321, 0xFF514D7C);
            g.text(this.font, "⚡  OPTIONS AVANCÉES", x + 20, advancedY + 8, 0xFFFFD469, true);
            settingCell(g, x + 16, advancedY + 27, w / 2 - 20, "Vitesse", String.format(java.util.Locale.ROOT, "%.1fx", speedStep / 10.0), 0xFFB345FF);
            settingCell(g, mid + 4, advancedY + 27, w / 2 - 20, "Lueur", String.format(java.util.Locale.ROOT, "%.1fx", glowStep / 10.0), 0xFF48D9FF);
        }

        private void drawModelsPanel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
            g.text(this.font, "▣  MODÈLES DE DÉPART", x + 14, y + 14, 0xFFFFD469, true);
            g.text(this.font, "Clique un modèle pour le charger, puis ajuste chaque valeur.", x + 14, y + 32, 0xFFB8C0DC, false);
            int gap = 8, cardW = (w - 30 - gap) / 2, cardH = Math.min(48, (h - 68) / 5);
            for (int i = 0; i < PROFILE_NAMES.length; i++) {
                int cx = x + 10 + (i % 2) * (cardW + gap), cy = y + 54 + (i / 2) * (cardH + 7);
                boolean selected = i == profileIndex;
                panel(g, cx, cy, cardW, cardH, selected ? 0xFF311458 : 0xFF121525, selected ? 0xFFB34FFF : 0xFF42486D);
                g.text(this.font, String.format(java.util.Locale.ROOT, "%02d", i + 1), cx + 10, cy + 9, 0xFF50D7FF, true);
                g.text(this.font, PROFILE_NAMES[i], cx + 39, cy + 9, 0xFFF2F3FF, true);
                g.text(this.font, i == 9 ? "Sauvegarde locale" : "Charger ce style", cx + 39, cy + 25, 0xFFAAB5D2, false);
            }
        }

        private void drawInfoPanel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
            String title, a, b, c;
            if (activeTab == 2) {
                title = "▤  BIBLIOTHÈQUE PERSONNELLE";
                a = "Ton emplacement de preset :";
                b = "config/energybuilder/client-preset.txt";
                c = "Clique dans cette zone pour charger · Sauvegarder est en bas.";
            } else if (activeTab == 3) {
                title = "⚙  ÉDITION";
                a = "Annuler et Rétablir utilisent l’historique du serveur.";
                b = "Pour éditer une création, sélectionne-la avec la baguette Energy Builder.";
                c = "La sélection et les outils avancés restent disponibles en commandes.";
            } else if (activeTab == 4) {
                title = "↕  IMPORT / EXPORT";
                a = "/energybuilder export <nom>";
                b = "/energybuilder import <nom>";
                c = "Les fichiers sont dans config/energybuilder/exports côté serveur.";
            } else {
                title = "⚙  RÉGLAGES";
                a = "Ouverture : G  ·  touche alternative : H";
                b = "Clique une valeur pour la faire défiler.";
                c = "Échap ferme le constructeur.";
            }
            g.text(this.font, title, x + 14, y + 16, 0xFFFFD469, true);
            panel(g, x + 12, y + 42, w - 24, 108, 0xFF111426, 0xFF514D7C);
            g.text(this.font, a, x + 24, y + 60, 0xFFE9ECFA, true);
            g.text(this.font, b, x + 24, y + 88, 0xFF8EE6FF, true);
            g.text(this.font, c, x + 24, y + 118, 0xFFB8C0DC, false);
            if (activeTab == 2) {
                actionCard(g, x + 12, y + 165, w - 24, 48, "Sauvegarder le preset actuel");
                actionCard(g, x + 12, y + 221, w - 24, 48, "Charger mon preset");
            } else if (activeTab == 3) {
                actionCard(g, x + 12, y + 164, w - 24, 38, "↶  Annuler la dernière action");
                actionCard(g, x + 12, y + 207, w - 24, 38, "↷  Rétablir l’action");
                actionCard(g, x + 12, y + 250, w - 24, 38, "⌫  Supprimer la sélection + displays");
            }
        }

        private void drawFooter(GuiGraphicsExtractor g, int x, int y, int w) {
            panel(g, x, y, w, 54, 0xF00A0C18, 0xFF605B91);
            int gap = 6, px = x + 10, usable = w - 20;
            int[] widths = {76, 80, 93, Math.max(126, usable / 5), 104, 78};
            String[] labels = {"↶ Annuler", "↷ Rétablir", "◉ Aperçu", "✦  CRÉER L’EFFET", "▣ Sauvegarder", "Fermer"};
            for (int i = 0; i < widths.length; i++) {
                int color = i == 3 ? 0xFF7C22EA : (i == 2 || i == 4 ? 0xFF11223A : 0xFF121426);
                int border = i == 3 ? 0xFFCF67FF : ((i == 2 || i == 4) ? 0xFF32C7FF : 0xFF595A88);
                panel(g, px, y + 8, widths[i], 38, color, border);
                g.text(this.font, labels[i], px + (widths[i] - this.font.width(labels[i])) / 2, y + 22,
                    i == 3 ? 0xFFFFFFFF : 0xFFE7E9FA, true);
                px += widths[i] + gap;
            }
            if (!statusMessage.isEmpty()) {
                int sy = y - 15;
                g.text(this.font, statusMessage, x + 10, sy, 0xFF83E7B3, false);
            }
        }

        private void settingCell(GuiGraphicsExtractor g, int x, int y, int w, String label, String value, int swatch) {
            panel(g, x, y, w, 25, 0xFF15182A, 0xFF343957);
            g.text(this.font, label, x + 7, y + 3, 0xFFB8C1DE, false);
            g.fill(x + 7, y + 15, x + 16, y + 23, swatch);
            String shown = value;
            int max = Math.max(30, w - 34);
            while (this.font.width(shown) > max && shown.length() > 5) shown = shown.substring(0, shown.length() - 1);
            g.text(this.font, shown, x + 22, y + 14, 0xFFF1F2FF, true);
            g.text(this.font, "›", x + w - 12, y + 7, 0xFF8CDBFF, true);
        }

        private void actionCard(GuiGraphicsExtractor g, int x, int y, int w, int h, String label) {
            panel(g, x, y, w, h, 0xFF15182A, 0xFF45BFEF);
            g.text(this.font, label, x + 14, y + (h - 9) / 2, 0xFFE7E9FA, true);
        }

        private void toggle(GuiGraphicsExtractor g, int x, int y, boolean on) {
            g.fill(x, y, x + 34, y + 16, on ? 0xFF8619E8 : 0xFF42465D);
            g.fill(on ? x + 18 : x + 2, y + 2, on ? x + 32 : x + 16, y + 14, 0xFFF7F5FF);
        }

        private void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border) {
            g.fill(x, y, x + w, y + h, fill);
            g.outline(x, y, w, h, border);
        }

        private void line(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color, int thickness) {
            int steps = Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1));
            if (steps == 0) { g.fill(x1, y1, x1 + thickness, y1 + thickness, color); return; }
            for (int i = 0; i <= steps; i++) {
                int px = x1 + (x2 - x1) * i / steps, py = y1 + (y2 - y1) * i / steps;
                g.fill(px - thickness / 2, py - thickness / 2, px + (thickness + 1) / 2, py + (thickness + 1) / 2, color);
            }
        }

        private void drawEllipse(GuiGraphicsExtractor g, int cx, int cy, int rx, int ry, int color, int points, double phase) {
            int px = cx + rx, py = cy;
            for (int i = 1; i <= points; i++) {
                double a = phase + Math.PI * 2.0 * i / points;
                int nx = cx + (int)(Math.cos(a) * rx), ny = cy + (int)(Math.sin(a) * ry);
                line(g, px, py, nx, ny, color, 2);
                px = nx; py = ny;
            }
        }

        private void drawHelix(GuiGraphicsExtractor g, int cx, int cy, int radius, int c1, int c2, double phase, int strands) {
            for (int strand = 0; strand < strands; strand++) {
                int px = cx, py = cy - radius;
                for (int i = 1; i <= 80; i++) {
                    double t = i / 80.0, a = t * Math.PI * 5 + phase + strand * Math.PI;
                    int nx = cx + (int)(Math.cos(a) * radius * 0.7);
                    int ny = cy - radius + (int)(t * radius * 2);
                    line(g, px, py, nx, ny, strand == 0 ? c1 : c2, 2);
                    px = nx; py = ny;
                }
            }
        }

        private void drawCube(GuiGraphicsExtractor g, int cx, int cy, int r, int c1, int c2) {
            int[][] p = {{cx-r/2,cy-r/2},{cx+r/2,cy-r/2},{cx+r/2,cy+r/2},{cx-r/2,cy+r/2},
                {cx-r/2+r/3,cy-r/2-r/3},{cx+r/2+r/3,cy-r/2-r/3},{cx+r/2+r/3,cy+r/2-r/3},{cx-r/2+r/3,cy+r/2-r/3}};
            int[][] edges = {{0,1},{1,2},{2,3},{3,0},{4,5},{5,6},{6,7},{7,4},{0,4},{1,5},{2,6},{3,7}};
            for (int i = 0; i < edges.length; i++) {
                int[] e = edges[i];
                line(g, p[e[0]][0],p[e[0]][1],p[e[1]][0],p[e[1]][1], i < 4 ? c1 : c2, 2);
            }
        }

        private void drawStar(GuiGraphicsExtractor g, int cx, int cy, int r, int c1, int c2) {
            int px = cx, py = cy - r;
            for (int i = 1; i <= 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5;
                double rr = i % 2 == 0 ? r * 0.43 : r;
                int nx = cx + (int)(Math.cos(a) * rr), ny = cy + (int)(Math.sin(a) * rr);
                line(g, px, py, nx, ny, i % 2 == 0 ? c2 : c1, 3);
                px = nx; py = ny;
            }
        }

        private int color(float[] c, int alpha) {
            return (alpha << 24) | (Math.round(c[0] * 255) << 16) | (Math.round(c[1] * 255) << 8) | Math.round(c[2] * 255);
        }

        @Override
        public boolean isPauseScreen() { return false; }
    }
}
