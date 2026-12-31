package fr.kaliod.energybuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class EnergyBuilderMod implements ModInitializer {
    private static final String WAND_NAME = "Energy Builder - Wand";
    private static final List<EnergyEffect> EFFECTS = new ArrayList<>();
    private static Path saveFile;
    private static long animationTick;

    @Override
    public void onInitialize() {
        registerCommands();
        registerWandUse();
        ServerLifecycleEvents.SERVER_STARTED.register(EnergyBuilderMod::loadEffects);
        ServerLifecycleEvents.SERVER_STOPPING.register(EnergyBuilderMod::saveEffects);
        ServerTickEvents.END_SERVER_TICK.register(EnergyBuilderMod::tickEffects);
        System.out.println("[EnergyBuilder] Persistent energy editor registered.");
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) ->
            dispatcher.register(Commands.literal("energybuilder")
                .requires(source -> source.getEntity() instanceof ServerPlayer player
                    && source.getServer().getPlayerList().isOp(player.nameAndId()))
                .then(Commands.literal("help").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§6Energy Builder §7— §e/energybuilder menu §7| §e/energybuilder wand §7| §e/energybuilder create <circle|spiral> <radius> <red> <green> <blue> §7| §e/energybuilder clear"
                    ), false);
                    return 1;
                }))
                .then(Commands.literal("menu").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§6§lENERGY BUILDER\n"
                        + "§e/energybuilder wand §7- Recevoir la baguette\n"
                        + "§e/energybuilder create circle 3 0.1 0.7 1 §7- Créer un cercle bleu\n"
                        + "§e/energybuilder create spiral 3 1 0.4 0.05 §7- Créer une spirale orange\n"
                        + "§e/energybuilder clear §7- Supprimer toutes les créations\n"
                        + "§7Les effets sont animés et sauvegardés au redémarrage."
                    ), false);
                    return 1;
                }))
                .then(Commands.literal("wand").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    var wand = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BLAZE_ROD);
                    wand.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(WAND_NAME));
                    player.getInventory().add(wand);
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§aBaguette Energy Builder reçue ! Clic droit pour l'impulsion."
                    ), false);
                    return 1;
                }))
                .then(Commands.literal("create")
                    .then(Commands.argument("shape", StringArgumentType.word())
                    .then(Commands.argument("radius", FloatArgumentType.floatArg(0.5f, 16.0f))
                    .then(Commands.argument("red", FloatArgumentType.floatArg(0.0f, 1.0f))
                    .then(Commands.argument("green", FloatArgumentType.floatArg(0.0f, 1.0f))
                    .then(Commands.argument("blue", FloatArgumentType.floatArg(0.0f, 1.0f))
                    .executes(context -> {
                        ServerPlayer player = context.getSource().getPlayerOrException();
                        String shape = StringArgumentType.getString(context, "shape").toLowerCase();
                        if (!shape.equals("circle") && !shape.equals("spiral")) {
                            context.getSource().sendFailure(Component.literal("Forme inconnue. Utilise circle ou spiral."));
                            return 0;
                        }
                        float radius = FloatArgumentType.getFloat(context, "radius");
                        float red = FloatArgumentType.getFloat(context, "red");
                        float green = FloatArgumentType.getFloat(context, "green");
                        float blue = FloatArgumentType.getFloat(context, "blue");
                        EFFECTS.add(new EnergyEffect(
                            player.level().dimension().toString(),
                            player.getX(), player.getY() + 0.15, player.getZ(),
                            radius, shape, red, green, blue
                        ));
                        saveEffects(context.getSource().getServer());
                        context.getSource().sendSuccess(() -> Component.literal(
                            "§aCréation " + shape + " ajoutée ! RGB : "
                            + Math.round(red * 255) + ", " + Math.round(green * 255) + ", " + Math.round(blue * 255)
                        ), false);
                        return 1;
                    })))))))
                .then(Commands.literal("list").executes(context -> {
                    if (EFFECTS.isEmpty()) {
                        context.getSource().sendSuccess(() -> Component.literal("§7Aucune création enregistrée pour le moment."), false);
                        return 1;
                    }
                    context.getSource().sendSuccess(() -> Component.literal("§6§lCRÉATIONS ENREGISTRÉES"), false);
                    for (int i = 0; i < EFFECTS.size(); i++) {
                        EnergyEffect e = EFFECTS.get(i);
                        final int id = i;
                        context.getSource().sendSuccess(() -> Component.literal(
                            "§e#" + id + " §f" + e.shape + " §7— rayon " + e.radius
                            + " — RGB " + Math.round(e.red * 255) + "/" + Math.round(e.green * 255) + "/" + Math.round(e.blue * 255)
                            + " §8[" + e.dimension + "]"
                        ), false);
                    }
                    return EFFECTS.size();
                }))
                .then(Commands.literal("remove")
                    .then(Commands.argument("id", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0))
                        .executes(context -> {
                            int id = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(context, "id");
                            if (id >= EFFECTS.size()) {
                                context.getSource().sendFailure(Component.literal("ID invalide. Utilise /energybuilder list."));
                                return 0;
                            }
                            EnergyEffect removed = EFFECTS.remove(id);
                            saveEffects(context.getSource().getServer());
                            context.getSource().sendSuccess(() -> Component.literal("§aCréation #" + id + " supprimée (" + removed.shape + ")."), false);
                            return 1;
                        })))
                .then(Commands.literal("clear").executes(context -> {
                    EFFECTS.clear();
                    saveEffects(context.getSource().getServer());
                    context.getSource().sendSuccess(() -> Component.literal("§cToutes les créations Energy Builder ont été supprimées."), false);
                    return 1;
                }))
            )
        );
    }

    private void registerWandUse() {
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!(player instanceof ServerPlayer serverPlayer)) return net.minecraft.world.InteractionResult.PASS;
            var stack = player.getItemInHand(hand);
            if (!stack.is(net.minecraft.world.item.Items.BLAZE_ROD)
                || !stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
                || !WAND_NAME.equals(stack.getHoverName().getString())) {
                return net.minecraft.world.InteractionResult.PASS;
            }
            createPulse(serverPlayer);
            serverPlayer.sendSystemMessage(Component.literal("§aEnergy Builder : impulsion déclenchée !"));
            return net.minecraft.world.InteractionResult.SUCCESS;
        });
    }

    private static void createPulse(ServerPlayer player) {
        ServerLevel level = player.level();
        var dust = new DustParticleOptions(0x26BFFF, 1.2f);
        for (int i = 0; i < 48; i++) {
            double angle = (Math.PI * 2.0 * i) / 48;
            level.sendParticles(dust, player.getX() + Math.cos(angle) * 1.5,
                player.getY() + 1.0, player.getZ() + Math.sin(angle) * 1.5, 1, 0, 0, 0, 0);
        }
    }

    private static int toRgb(float red, float green, float blue) {
        int r = Math.round(red * 255.0f);
        int g = Math.round(green * 255.0f);
        int b = Math.round(blue * 255.0f);
        return (r << 16) | (g << 8) | b;
    }

    private static void tickEffects(MinecraftServer server) {
        animationTick++;
        if (animationTick % 4 != 0) return;
        for (ServerLevel level : server.getAllLevels()) {
            String dimension = level.dimension().toString();
            for (EnergyEffect effect : EFFECTS) {
                if (!effect.dimension.equals(dimension)) continue;
                DustParticleOptions dust = new DustParticleOptions(toRgb(effect.red, effect.green, effect.blue), 1.0f);
                int points = effect.shape.equals("spiral") ? 48 : 40;
                for (int i = 0; i < points; i++) {
                    double angle = (Math.PI * 2.0 * i / points) + animationTick * 0.025;
                    double x = effect.x + Math.cos(angle) * effect.radius;
                    double z = effect.z + Math.sin(angle) * effect.radius;
                    double y = effect.y;
                    if (effect.shape.equals("spiral")) {
                        y += ((double) i / points - 0.5) * 3.0;
                    } else {
                        y += Math.sin(angle * 2.0 + animationTick * 0.04) * 0.12;
                    }
                    level.sendParticles(dust, x, y, z, 1, 0, 0, 0, 0);
                }
            }
        }
    }

    private static void loadEffects(MinecraftServer server) {
        saveFile = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("energybuilder-effects.txt");
        EFFECTS.clear();
        if (!Files.exists(saveFile)) return;
        try {
            for (String line : Files.readAllLines(saveFile, StandardCharsets.UTF_8)) {
                String[] p = line.split("\\t");
                if (p.length != 9) continue;
                EFFECTS.add(new EnergyEffect(p[0], Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                    Double.parseDouble(p[3]), Float.parseFloat(p[4]), p[5],
                    Float.parseFloat(p[6]), Float.parseFloat(p[7]), Float.parseFloat(p[8])));
            }
            System.out.println("[EnergyBuilder] Loaded " + EFFECTS.size() + " saved effects.");
        } catch (Exception e) {
            System.err.println("[EnergyBuilder] Could not load saved effects: " + e.getMessage());
        }
    }

    private static void saveEffects(MinecraftServer server) {
        if (saveFile == null) {
            saveFile = net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("energybuilder-effects.txt");
        }
        try {
            Files.createDirectories(saveFile.getParent());
            List<String> lines = new ArrayList<>();
            for (EnergyEffect e : EFFECTS) {
                lines.add(e.dimension + "\\t" + e.x + "\\t" + e.y + "\\t" + e.z + "\\t"
                    + e.radius + "\\t" + e.shape + "\\t" + e.red + "\\t" + e.green + "\\t" + e.blue);
            }
            Files.write(saveFile, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[EnergyBuilder] Could not save effects: " + e.getMessage());
        }
    }

    private record EnergyEffect(String dimension, double x, double y, double z,
                                float radius, String shape, float red, float green, float blue) {}
}
