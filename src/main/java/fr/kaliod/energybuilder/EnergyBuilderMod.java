package fr.kaliod.energybuilder;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;

public final class EnergyBuilderMod implements ModInitializer {
    @Override
    public void onInitialize() {
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) ->
            dispatcher.register(Commands.literal("energybuilder")
                .requires(source -> source.getEntity() instanceof ServerPlayer player
                    && source.getServer().getPlayerList().isOp(player.getGameProfile()))
                .then(Commands.literal("help").executes(context -> {
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§6Energy Builder §7— commandes : §e/energybuilder pulse"
                    ), false);
                    return 1;
                }))
                .then(Commands.literal("pulse").executes(context -> {
                    ServerPlayer player = context.getSource().getPlayerOrException();
                    var level = player.level();
                    double cx = player.getX();
                    double cy = player.getY() + 1.0;
                    double cz = player.getZ();
                    int points = 48;
                    for (int i = 0; i < points; i++) {
                        double angle = (Math.PI * 2.0 * i) / points;
                        double x = cx + Math.cos(angle) * 1.5;
                        double z = cz + Math.sin(angle) * 1.5;
                        level.sendParticles(ParticleTypes.END_ROD, x, cy, z, 1, 0, 0, 0, 0);
                    }
                    context.getSource().sendSuccess(() -> Component.literal(
                        "§aEnergy Builder : impulsion de test créée."
                    ), false);
                    return 1;
                }))
            )
        );
        System.out.println("[EnergyBuilder] Commands registered.");
    }
}
