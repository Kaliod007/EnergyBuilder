package fr.kaliod.energybuilder;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.component.DataComponents;

public final class EnergyBuilderMod implements ModInitializer {
    private static final String WAND_NAME = "Energy Builder - Wand";

    @Override
    public void onInitialize() {
        registerCommands();
        registerWandUse();
        System.out.println("[EnergyBuilder] Wand and commands registered.");
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) ->
            dispatcher.register(Commands.literal("energybuilder")
                .requires(source -> source.getEntity() instanceof ServerPlayer player
                    && source.getServer().getPlayerList().isOp(player.nameAndId()))
                .then(Commands.literal("help").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§6Energy Builder §7— §e/energybuilder menu §7| §e/energybuilder wand §7| §e/energybuilder pulse"
                    ), false);
                    return 1;
                }))
                .then(Commands.literal("menu").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§6§lENERGY BUILDER\n"
                        + "§e/energybuilder wand §7- Recevoir la baguette\n"
                        + "§e/energybuilder pulse §7- Tester un cercle d'énergie\n"
                        + "§7Clic droit avec la baguette : déclencher l'énergie."
                    ), false);
                    return 1;
                }))
                .then(Commands.literal("wand").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    ItemStack wand = new ItemStack(Items.BLAZE_ROD);
                    wand.set(DataComponents.CUSTOM_NAME, Component.literal(WAND_NAME));
                    player.getInventory().add(wand);
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§aBaguette Energy Builder reçue ! Clic droit pour l'utiliser."
                    ), false);
                    return 1;
                }))
                .then(Commands.literal("pulse").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    createPulse(player);
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§aEnergy Builder : impulsion créée."
                    ), false);
                    return 1;
                }))
            )
        );
    }

    private void registerWandUse() {
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }

            ItemStack stack = player.getItemInHand(hand);
            if (!stack.is(Items.BLAZE_ROD)
                || !stack.has(DataComponents.CUSTOM_NAME)
                || !WAND_NAME.equals(stack.getHoverName().getString())) {
                return InteractionResult.PASS;
            }

            createPulse(serverPlayer);
            serverPlayer.sendSystemMessage(Component.literal("§aEnergy Builder : impulsion déclenchée !"));
            return InteractionResult.SUCCESS;
        });
    }

    private static void createPulse(ServerPlayer player) {
        var level = player.level();
        double cx = player.getX();
        double cy = player.getY() + 1.0;
        double cz = player.getZ();
        int points = 64;
        for (int i = 0; i < points; i++) {
            double angle = (Math.PI * 2.0 * i) / points;
            double x = cx + Math.cos(angle) * 1.5;
            double z = cz + Math.sin(angle) * 1.5;
            level.sendParticles(ParticleTypes.END_ROD, x, cy, z, 1, 0, 0, 0, 0);
        }
    }
}
