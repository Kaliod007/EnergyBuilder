package fr.kaliod.energybuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class EnergyBuilderMod implements ModInitializer {
    private static final String WAND_NAME = "Energy Builder - Wand";
    private static final int[][] CUBE_EDGES = {{0,1},{1,3},{3,2},{2,0},{4,5},{5,7},{7,6},{6,4},{0,4},{1,5},{2,6},{3,7}};
    private static final double[][] CUBE_VERTICES = {{-1,-1,-1},{1,-1,-1},{-1,1,-1},{1,1,-1},{-1,-1,1},{1,-1,1},{-1,1,1},{1,1,1}};
    private static final List<EnergyEffect> EFFECTS = new ArrayList<>();
    private static final Deque<List<EnergyEffect>> UNDO = new ArrayDeque<>();
    private static final Deque<List<EnergyEffect>> REDO = new ArrayDeque<>();
    private static final Map<UUID, Integer> SELECTED = new HashMap<>();
    private static final Map<UUID, EditSession> EDITING = new HashMap<>();
    private static Path saveFile;
    private static long animationTick;
    private static List<EffectDot> dotCollector;

    @Override
    public void onInitialize() {
        EnergyBuilderParticles.register();
        PayloadTypeRegistry.clientboundPlay().register(EffectsDotsPayload.TYPE, EffectsDotsPayload.CODEC);
        registerCommands();
        registerWandUse();
        ServerLifecycleEvents.SERVER_STARTED.register(EnergyBuilderMod::loadEffects);
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers())
                if (EDITING.containsKey(player.getUUID())) exitEditMode(player);
            saveEffects(server);
        });
        ServerTickEvents.END_SERVER_TICK.register(EnergyBuilderMod::tickEffects);
        System.out.println("[EnergyBuilder] Builder tools registered.");
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) ->
            dispatcher.register(Commands.literal("energybuilder")
                .requires(Commands.hasPermission(new net.minecraft.server.permissions.PermissionCheck.Require(
                    new net.minecraft.server.permissions.Permission.HasCommandLevel(
                        net.minecraft.server.permissions.PermissionLevel.byId(3)
                    )
                )))
                .then(Commands.literal("help").executes(c -> {
                    c.getSource().sendSuccess(() -> Component.literal(helpText()), false);
                    return 1;
                }))
                .then(Commands.literal("menu").executes(c -> {
                    sendMenu(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("wand").executes(c -> {
                    ServerPlayer player;
        try {
            player = c.getSource().getPlayerOrException();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ex) {
            c.getSource().sendFailure(Component.literal("Cette commande doit être exécutée par un joueur."));
            return 0;
        }
                    var wand = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BLAZE_ROD);
                    wand.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal(WAND_NAME));
                    player.getInventory().add(wand);
                    c.getSource().sendSuccess(() -> Component.literal("§aBaguette Energy Builder reçue ! Clic droit pour une impulsion."), false);
                    return 1;
                }))
                .then(Commands.literal("create")
                    .then(Commands.argument("shape", StringArgument.word())
                    .then(Commands.argument("radius", FloatArgument.floatArg(0.5f, 16))
                    .then(rgbArguments(c -> {
                        String shape = StringArgument.getString(c, "shape").toLowerCase();
                        if (!validShape(shape)) {
                            c.getSource().sendFailure(Component.literal("Forme inconnue. Formes : circle, spiral, sphere, helix, double_helix, cube, star."));
                            return 0;
                        }
                        float radius = FloatArgument.getFloat(c, "radius");
                        float r = FloatArgument.getFloat(c, "red");
                        float g = FloatArgument.getFloat(c, "green");
                        float b = FloatArgument.getFloat(c, "blue");
                        ServerPlayer p = c.getSource().getPlayerOrException();
                        var center = targetBlockCenter(p);
                        if (center == null) {
                            c.getSource().sendFailure(Component.literal("Vise un bloc pour placer l’effet au centre."));
                            return 0;
                        }
                        remember();
                        EFFECTS.add(new EnergyEffect(p.level().dimension().toString(), center.x, center.y,
                            center.z, radius, shape, r, g, b));
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aCréation " + shape + " enregistrée. RGB " + rgb(r,g,b)), false);
                        return 1;
                    })))))
                .then(customCreateCommand("custom-create", false))
                .then(customCreateCommand("custom-create-centered", true))
                .then(Commands.literal("custom-preview")
                    .then(Commands.argument("shape", StringArgument.word())
                    .then(Commands.argument("radius", FloatArgument.floatArg(0.5f, 16))
                    .then(Commands.argument("red", FloatArgument.floatArg(0,1))
                    .then(Commands.argument("green", FloatArgument.floatArg(0,1))
                    .then(Commands.argument("blue", FloatArgument.floatArg(0,1))
                    .then(Commands.argument("red2", FloatArgument.floatArg(0,1))
                    .then(Commands.argument("green2", FloatArgument.floatArg(0,1))
                    .then(Commands.argument("blue2", FloatArgument.floatArg(0,1))
                    .then(Commands.argument("mode", StringArgument.word())
                    .then(Commands.argument("speed", FloatArgument.floatArg(-5,5))
                    .then(Commands.argument("glow", FloatArgument.floatArg(0.1f,4.0f)).executes(c -> {
                        String shape = StringArgument.getString(c, "shape").toLowerCase();
                        String mode = StringArgument.getString(c, "mode").toLowerCase();
                        if (!validShape(shape) || !List.of("rotate","orbit","pulse","breathe","wave","flicker","static").contains(mode)) {
                            c.getSource().sendFailure(Component.literal("Forme ou animation inconnue."));
                            return 0;
                        }
                        ServerPlayer p = c.getSource().getPlayerOrException();
                        var center = targetBlockCenter(p);
                        if (center == null) {
                            c.getSource().sendFailure(Component.literal("Vise un bloc pour placer l’effet au centre."));
                            return 0;
                        }
                        double px = center.x, py = center.y, pz = center.z;
                        EnergyEffect e = new EnergyEffect(p.level().dimension().toString(), px, py, pz,
                            FloatArgument.getFloat(c,"radius"), shape,
                            FloatArgument.getFloat(c,"red"), FloatArgument.getFloat(c,"green"), FloatArgument.getFloat(c,"blue"));
                        e.r2=FloatArgument.getFloat(c,"red2"); e.g2=FloatArgument.getFloat(c,"green2"); e.b2=FloatArgument.getFloat(c,"blue2");
                        e.mode=mode; e.speed=FloatArgument.getFloat(c,"speed"); e.glow=FloatArgument.getFloat(c,"glow");
                        renderEffect((ServerLevel)p.level(), e, animationTick, true);
                        c.getSource().sendSuccess(() -> Component.literal("§aEffet personnalisé placé : " + shape + " / " + mode), false);
                        return 1;
                    })))))))))))))
                .then(Commands.literal("preview")
                    .then(Commands.argument("shape", StringArgument.word())
                    .then(Commands.argument("radius", FloatArgument.floatArg(0.5f, 16))
                    .then(rgbArguments(c -> {
                        String shape = StringArgument.getString(c, "shape").toLowerCase();
                        if (!validShape(shape)) {
                            c.getSource().sendFailure(Component.literal("Forme inconnue. Formes : circle, spiral, sphere, helix."));
                            return 0;
                        }
                        ServerPlayer p = c.getSource().getPlayerOrException();
                        var center = targetBlockCenter(p);
                        if (center == null) {
                            c.getSource().sendFailure(Component.literal("Vise un bloc pour afficher l’aperçu au centre."));
                            return 0;
                        }
                        EnergyEffect sample = new EnergyEffect(p.level().dimension().toString(), center.x, center.y,
                            center.z, FloatArgument.getFloat(c,"radius"), shape,
                            FloatArgument.getFloat(c,"red"), FloatArgument.getFloat(c,"green"), FloatArgument.getFloat(c,"blue"));
                        renderEffect((ServerLevel)p.level(), sample, animationTick, true);
                        c.getSource().sendSuccess(() -> Component.literal("§bAperçu affiché. Pour l'enregistrer : /energybuilder create ..."), false);
                        return 1;
                    })))))
                .then(Commands.literal("preset")
                    .then(Commands.argument("name", StringArgument.word()).executes(c -> {
                        String name = StringArgument.getString(c, "name").toLowerCase();
                        ServerPlayer p = c.getSource().getPlayerOrException();
                        if (targetBlockCenter(p) == null) {
                            c.getSource().sendFailure(Component.literal("Vise un bloc pour placer le modèle au centre."));
                            return 0;
                        }
                        remember();
                        switch (name) {
                            case "portal" -> {
                                addPreset(p, "circle", 3.2f, 0.55f, 0.12f, 1.0f, 0.15f, 0.55f, 1.0f, "wave", 0.8f);
                                addPreset(p, "circle", 2.7f, 1.0f, 0.45f, 0.05f, 0.1f, 0.4f, 1.0f, "rotate", 1.0f);
                            }
                            case "core" -> addPreset(p, "sphere", 2.0f, 0.1f, 0.65f, 1.0f, 1.0f, 0.2f, 0.9f, "pulse", 1.2f);
                            case "tunnel" -> {
                                addPreset(p, "helix", 2.5f, 1.0f, 0.35f, 0.02f, 1.0f, 0.8f, 0.15f, "rotate", 1.1f);
                                addPreset(p, "helix", 2.1f, 1.0f, 0.75f, 0.1f, 1.0f, 0.25f, 0.02f, "rotate", -1.0f);
                            }
                            case "reactor" -> {
                                addPreset(p, "double_helix", 2.2f, 0.05f, 0.7f, 1.0f, 0.2f, 0.95f, 1.0f, "orbit", 0.9f);
                                addPreset(p, "sphere", 1.0f, 0.1f, 0.25f, 1.0f, 0.8f, 0.95f, 1.0f, "breathe", 1.4f);
                            }
                            case "crystal" -> {
                                addPreset(p, "cube", 2.0f, 0.25f, 0.7f, 1.0f, 0.8f, 0.25f, 1.0f, "rotate", 0.35f);
                                addPreset(p, "star", 2.8f, 1.0f, 0.65f, 0.2f, 1.0f, 0.95f, 0.5f, "pulse", 0.8f);
                            }
                            case "star" -> addPreset(p, "star", 3.0f, 0.95f, 0.25f, 0.05f, 1.0f, 0.8f, 0.2f, "static", 1.0f);
                            default -> {
                                c.getSource().sendFailure(Component.literal("Modèles : portal, core, tunnel, reactor, crystal, star."));
                                return 0;
                            }
                        }
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aModèle " + name + " ajouté avec ses particules."), false);
                        return 1;
                    })))
                .then(Commands.literal("move")
                    .then(Commands.argument("id", IntegerArgument.integer(0))
                    .then(Commands.argument("dx", FloatArgument.floatArg(-128,128))
                    .then(Commands.argument("dy", FloatArgument.floatArg(-128,128))
                    .then(Commands.argument("dz", FloatArgument.floatArg(-128,128)).executes(c -> {
                        EnergyEffect e = getEffect(c.getSource(), IntegerArgument.getInteger(c,"id"));
                        if (e == null) return 0;
                        remember();
                        e.x += FloatArgument.getFloat(c,"dx");
                        e.y += FloatArgument.getFloat(c,"dy");
                        e.z += FloatArgument.getFloat(c,"dz");
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aCréation déplacée."), false);
                        return 1;
                    }))))))
                .then(Commands.literal("rotate")
                    .then(Commands.argument("id", IntegerArgument.integer(0))
                    .then(Commands.argument("x", FloatArgument.floatArg(-360,360))
                    .then(Commands.argument("y", FloatArgument.floatArg(-360,360))
                    .then(Commands.argument("z", FloatArgument.floatArg(-360,360)).executes(c -> {
                        EnergyEffect e = getEffect(c.getSource(), IntegerArgument.getInteger(c,"id"));
                        if (e == null) return 0;
                        remember();
                        e.rotX += FloatArgument.getFloat(c,"x");
                        e.rotY += FloatArgument.getFloat(c,"y");
                        e.rotZ += FloatArgument.getFloat(c,"z");
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aRotation mise à jour."), false);
                        return 1;
                    }))))))
                .then(Commands.literal("scale")
                    .then(Commands.argument("id", IntegerArgument.integer(0))
                    .then(Commands.argument("factor", FloatArgument.floatArg(0.1f, 5))
                    .executes(c -> {
                        EnergyEffect e = getEffect(c.getSource(), IntegerArgument.getInteger(c,"id"));
                        if (e == null) return 0;
                        remember();
                        e.radius = Math.min(64, e.radius * FloatArgument.getFloat(c,"factor"));
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aTaille mise à jour. Rayon : " + e.radius), false);
                        return 1;
                    }))))
                .then(Commands.literal("gradient")
                    .then(Commands.argument("id", IntegerArgument.integer(0))
                    .then(rgbArguments(c -> {
                        EnergyEffect e = getEffect(c.getSource(), IntegerArgument.getInteger(c,"id"));
                        if (e == null) return 0;
                        remember();
                        e.r2 = FloatArgument.getFloat(c,"red");
                        e.g2 = FloatArgument.getFloat(c,"green");
                        e.b2 = FloatArgument.getFloat(c,"blue");
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aDeuxième couleur du dégradé : " + rgb(e.r2,e.g2,e.b2)), false);
                        return 1;
                    }))))
                .then(Commands.literal("glow")
                    .then(Commands.argument("id", IntegerArgument.integer(0))
                    .then(Commands.argument("intensity", FloatArgument.floatArg(0.1f, 4.0f)).executes(c -> {
                        EnergyEffect e = getEffect(c.getSource(), IntegerArgument.getInteger(c,"id"));
                        if (e == null) return 0;
                        remember();
                        e.glow = FloatArgument.getFloat(c,"intensity");
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§bIntensité lumineuse visuelle réglée à " + e.glow), false);
                        return 1;
                    }))))
                .then(Commands.literal("animate")
                    .then(Commands.argument("id", IntegerArgument.integer(0))
                    .then(Commands.argument("mode", StringArgument.word())
                    .then(Commands.argument("speed", FloatArgument.floatArg(-5,5)).executes(c -> {
                        EnergyEffect e = getEffect(c.getSource(), IntegerArgument.getInteger(c,"id"));
                        String mode = StringArgument.getString(c,"mode").toLowerCase();
                        if (e == null) return 0;
                        if (!List.of("rotate","orbit","pulse","breathe","wave","flicker","static").contains(mode)) {
                            c.getSource().sendFailure(Component.literal("Modes : rotate, pulse, wave, static."));
                            return 0;
                        }
                        remember();
                        e.mode = mode;
                        e.speed = FloatArgument.getFloat(c,"speed");
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aAnimation : " + mode + " / vitesse " + e.speed), false);
                        return 1;
                    })))))
                .then(Commands.literal("list").executes(c -> {
                    if (EFFECTS.isEmpty()) {
                        c.getSource().sendSuccess(() -> Component.literal("§7Aucune création enregistrée."), false);
                        return 1;
                    }
                    c.getSource().sendSuccess(() -> Component.literal("§6§lCRÉATIONS ENERGY BUILDER"), false);
                    for (int i=0;i<EFFECTS.size();i++) {
                        EnergyEffect e=EFFECTS.get(i); final int id=i;
                        c.getSource().sendSuccess(() -> Component.literal("§e#"+id+" §f"+e.shape+" §7rayon "+e.radius+
                            " §8| "+rgb(e.red,e.green,e.blue)+" → "+rgb(e.r2,e.g2,e.b2)+" | "+e.mode), false);
                    }
                    return EFFECTS.size();
                }))
                .then(Commands.literal("select").then(Commands.argument("id",IntegerArgument.integer(0)).executes(c -> {
                    int id = IntegerArgument.getInteger(c,"id");
                    if (id >= EFFECTS.size()) { c.getSource().sendFailure(Component.literal("ID invalide. Utilise /energybuilder list.")); return 0; }
                    SELECTED.put(c.getSource().getPlayerOrException().getUUID(), id);
                    c.getSource().sendSuccess(() -> Component.literal("§bCréation #" + id + " sélectionnée."), false);
                    return 1;
                })))
                .then(Commands.literal("deselect").executes(c -> {
                    SELECTED.remove(c.getSource().getPlayerOrException().getUUID());
                    c.getSource().sendSuccess(() -> Component.literal("§7Sélection annulée."), false); return 1;
                }))
                .then(Commands.literal("selected").executes(c -> {
                    EnergyEffect e = getSelected(c.getSource()); if (e == null) return 0;
                    c.getSource().sendSuccess(() -> Component.literal("§bSélection : " + e.shape + " | rayon " + e.radius +
                        " | position " + String.format(java.util.Locale.ROOT,"%.1f %.1f %.1f",e.x,e.y,e.z)), false); return 1;
                }))
                .then(Commands.literal("move-selected")
                    .then(Commands.argument("dx",FloatArgument.floatArg(-128,128))
                    .then(Commands.argument("dy",FloatArgument.floatArg(-128,128))
                    .then(Commands.argument("dz",FloatArgument.floatArg(-128,128)).executes(c -> {
                        EnergyEffect e = getSelected(c.getSource()); if (e == null) return 0;
                        remember(); e.x += FloatArgument.getFloat(c,"dx"); e.y += FloatArgument.getFloat(c,"dy"); e.z += FloatArgument.getFloat(c,"dz");
                        saveEffects(c.getSource().getServer()); c.getSource().sendSuccess(() -> Component.literal("§aSélection déplacée."), false); return 1;
                    })))))
                .then(Commands.literal("scale-selected")
                    .then(Commands.argument("factor",FloatArgument.floatArg(0.1f,5)).executes(c -> {
                        EnergyEffect e = getSelected(c.getSource()); if (e == null) return 0;
                        remember(); e.radius = Math.min(64,e.radius*FloatArgument.getFloat(c,"factor")); saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aTaille de la sélection modifiée."), false); return 1;
                    })))
                .then(Commands.literal("rotate-selected")
                    .then(Commands.argument("x",FloatArgument.floatArg(-360,360))
                    .then(Commands.argument("y",FloatArgument.floatArg(-360,360))
                    .then(Commands.argument("z",FloatArgument.floatArg(-360,360)).executes(c -> {
                        EnergyEffect e = getSelected(c.getSource()); if (e == null) return 0;
                        remember(); e.rotX += FloatArgument.getFloat(c,"x"); e.rotY += FloatArgument.getFloat(c,"y"); e.rotZ += FloatArgument.getFloat(c,"z");
                        saveEffects(c.getSource().getServer()); c.getSource().sendSuccess(() -> Component.literal("§aRotation de la sélection modifiée."), false); return 1;
                    })))))
                .then(Commands.literal("gradient-selected").then(rgbArguments(c -> {
                    EnergyEffect e = getSelected(c.getSource()); if (e == null) return 0;
                    remember(); e.r2=FloatArgument.getFloat(c,"red"); e.g2=FloatArgument.getFloat(c,"green"); e.b2=FloatArgument.getFloat(c,"blue");
                    saveEffects(c.getSource().getServer()); c.getSource().sendSuccess(() -> Component.literal("§aDégradé de la sélection modifié."), false); return 1;
                })))
                .then(Commands.literal("glow-selected")
                    .then(Commands.argument("intensity",FloatArgument.floatArg(0.1f,4)).executes(c -> {
                        EnergyEffect e=getSelected(c.getSource()); if(e==null)return 0;
                        remember(); e.glow=FloatArgument.getFloat(c,"intensity"); saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§bIntensité de la sélection modifiée."),false); return 1;
                    })))
                .then(Commands.literal("animate-selected")
                    .then(Commands.argument("mode",StringArgument.word())
                    .then(Commands.argument("speed",FloatArgument.floatArg(-5,5)).executes(c -> {
                        EnergyEffect e=getSelected(c.getSource()); if(e==null)return 0;
                        String mode=StringArgument.getString(c,"mode").toLowerCase();
                        if(!List.of("rotate","pulse","wave","static").contains(mode)){c.getSource().sendFailure(Component.literal("Modes : rotate, pulse, wave, static."));return 0;}
                        remember(); e.mode=mode; e.speed=FloatArgument.getFloat(c,"speed"); saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§aAnimation de la sélection modifiée."),false); return 1;
                    }))))
                .then(Commands.literal("remove").then(Commands.argument("id",IntegerArgument.integer(0)).executes(c -> {
                    int id=IntegerArgument.getInteger(c,"id");
                    if(id>=EFFECTS.size()){c.getSource().sendFailure(Component.literal("ID invalide. Utilise /energybuilder list."));return 0;}
                    remember(); removeEffectAt(c.getSource().getServer(), id);
                    saveEffects(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> Component.literal("§aCréation supprimée."),false); return 1;
                })))
                .then(Commands.literal("remove-selected").executes(c -> {
                    ServerPlayer player = c.getSource().getPlayerOrException();
                    int id = SELECTED.getOrDefault(player.getUUID(), -1);
                    if (id < 0 || id >= EFFECTS.size()) {
                        c.getSource().sendFailure(Component.literal("Sélectionne un effet avec la baguette avant de le supprimer."));
                        return 0;
                    }
                    remember();
                    removeEffectAt(c.getSource().getServer(), id);
                    saveEffects(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> Component.literal("§cEffet supprimé."), false);
                    return 1;
                }))
                .then(Commands.literal("undo").executes(c -> {
                    if(UNDO.isEmpty()){c.getSource().sendFailure(Component.literal("Rien à annuler."));return 0;}
                    List<EnergyEffect> before = copyEffects();
                    REDO.push(before); restore(UNDO.pop()); syncPresetDisplays(c.getSource().getServer(), before, EFFECTS);
                    SELECTED.clear(); saveEffects(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> Component.literal("§eDernière action annulée."),false); return 1;
                }))
                .then(Commands.literal("redo").executes(c -> {
                    if(REDO.isEmpty()){c.getSource().sendFailure(Component.literal("Rien à rétablir."));return 0;}
                    List<EnergyEffect> before = copyEffects();
                    UNDO.push(before); restore(REDO.pop()); syncPresetDisplays(c.getSource().getServer(), before, EFFECTS);
                    SELECTED.clear(); saveEffects(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> Component.literal("§eAction rétablie."),false); return 1;
                }))
                .then(Commands.literal("export").then(Commands.argument("name",StringArgument.word()).executes(c -> {
                    String name=safeName(StringArgument.getString(c,"name"));
                    Path file=exportDir().resolve(name+".ebuild");
                    try { Files.createDirectories(file.getParent()); Files.write(file,serializeEffects(),StandardCharsets.UTF_8);
                        c.getSource().sendSuccess(() -> Component.literal("§aExport terminé : config/energybuilder/exports/"+name+".ebuild"),false); return 1;
                    } catch(IOException ex){c.getSource().sendFailure(Component.literal("Échec export : "+ex.getMessage()));return 0;}
                })))
                .then(Commands.literal("import").then(Commands.argument("name",StringArgument.word()).executes(c -> {
                    String name=safeName(StringArgument.getString(c,"name"));
                    Path file=exportDir().resolve(name+".ebuild");
                    if(!Files.exists(file)){c.getSource().sendFailure(Component.literal("Fichier introuvable : "+file));return 0;}
                    try { List<EnergyEffect> imported=parseEffects(Files.readAllLines(file,StandardCharsets.UTF_8));
                        if(imported.isEmpty()){c.getSource().sendFailure(Component.literal("Fichier vide ou invalide."));return 0;}
                        remember(); EFFECTS.addAll(imported);
                        saveEffects(c.getSource().getServer());
                        c.getSource().sendSuccess(() -> Component.literal("§a"+imported.size()+" création(s) importée(s)."),false); return imported.size();
                    } catch(Exception ex){c.getSource().sendFailure(Component.literal("Échec import : "+ex.getMessage()));return 0;}
                })))
                .then(Commands.literal("clear").executes(c -> {
                    remember();
                    for (EnergyEffect effect : EFFECTS) if (!effect.displayTag.isEmpty())
                        removePresetDisplays(c.getSource().getServer(), effect);
                    EFFECTS.clear(); SELECTED.clear(); saveEffects(c.getSource().getServer());
                    c.getSource().sendSuccess(() -> Component.literal("§cToutes les créations ont été supprimées."),false); return 1;
                }))
            )
        );
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<net.minecraft.commands.CommandSourceStack, Float> rgbArguments(
            com.mojang.brigadier.Command<net.minecraft.commands.CommandSourceStack> action) {
        return Commands.argument("red", FloatArgument.floatArg(0,1))
            .then(Commands.argument("green", FloatArgument.floatArg(0,1))
            .then(Commands.argument("blue", FloatArgument.floatArg(0,1)).executes(action)));
    }

    private static void sendMenu(ServerPlayer player) {
        player.sendSystemMessage(Component.literal("§6§lENERGY BUILDER §8— §7Menu rapide"));
        player.sendSystemMessage(Component.literal("§e[Recevoir la baguette]").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder wand"))));
        player.sendSystemMessage(Component.literal("§e[Voir les créations]").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder list"))));
        player.sendSystemMessage(Component.literal("§b[Portail] ").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder preset portal")))
            .append(Component.literal("§d[Réacteur] ").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder preset reactor"))))
            .append(Component.literal("§a[Cristal] ").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder preset crystal"))))
            .append(Component.literal("§e[Étoile]").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder preset star")))));
        player.sendSystemMessage(Component.literal("§6[Cœur]").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder preset core"))));
        player.sendSystemMessage(Component.literal("§3[Tunnel]").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder preset tunnel"))));
        player.sendSystemMessage(Component.literal("§7[Commandes détaillées]").withStyle(style -> style.withClickEvent(new ClickEvent.RunCommand("/energybuilder help"))));
        player.sendSystemMessage(Component.literal("§8Astuce : clic droit avec la baguette près d'un effet pour le sélectionner."));
    }

    private static String helpText() {
        return "§6§lENERGY BUILDER\n"
            +"§e/create <circle|spiral|sphere|helix|double_helix|cube|star> <rayon> <r> <g> <b> §7Créer\n"
            +"§e/preview <forme> <rayon> <r> <g> <b> §7Aperçu temporaire\n"
            +"§e/preset <portal|core|tunnel|reactor|crystal|star> §7Modèle prêt à l'emploi\n"
            +"§e/list §7Lister | §e/select <id> §7Sélectionner | §e/deselect §7Désélectionner\n"
            +"§e/selected §7Détails | §e/remove <id> §7Supprimer | §e/remove-selected §7Supprimer la sélection + displays\n"
            +"§e/move-selected <dx> <dy> <dz> §7Déplacer la sélection\n"
            +"§e/rotate-selected <x> <y> <z> §7Tourner | §e/scale-selected <facteur> §7Redimensionner\n"
            +"§e/gradient-selected <r> <g> <b> §7Dégradé\n"
            +"§e/glow-selected <intensité> §7Intensité | §e/animate-selected <mode> <vitesse> §7Animation\n"
            +"§7Modes : rotate, orbit, pulse, breathe, wave, flicker, static.\n"
            +"§e/move <id> <dx> <dy> <dz> §7Déplacer\n"
            +"§e/rotate <id> <x> <y> <z> §7Tourner | §e/scale <id> <facteur> §7Redimensionner\n"
            +"§e/gradient <id> <r> <g> <b> §7Deuxième couleur\n"
            +"§e/glow <id> <intensité> §7Intensité visuelle\n"
            +"§e/animate <id> <rotate|orbit|pulse|breathe|wave|flicker|static> <vitesse> §7Animation\n"
            +"§e/undo §7Annuler | §e/redo §7Rétablir\n"
            +"§e/export <nom> §7Exporter | §e/import <nom> §7Importer\n"
            +"§7RGB entre 0 et 1. Les exports sont dans config/energybuilder/exports.";
    }

    private static boolean validShape(String s) { return List.of("column","holo_column","energy_column","circle","spiral","sphere","helix","double_helix","cube","star").contains(s); }
    private static String rgb(float r,float g,float b) { return Math.round(r*255)+"/"+Math.round(g*255)+"/"+Math.round(b*255); }
    private static String safeName(String name) { return name.replaceAll("[^a-zA-Z0-9_-]","_"); }
    private static Path exportDir() { return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("energybuilder").resolve("exports"); }

    private static EnergyEffect getSelected(net.minecraft.commands.CommandSourceStack source) {
        try {
            int id = SELECTED.getOrDefault(source.getPlayerOrException().getUUID(), -1);
            if (id < 0 || id >= EFFECTS.size()) { source.sendFailure(Component.literal("Aucune création sélectionnée. Utilise /energybuilder select <id>.")); return null; }
            return EFFECTS.get(id);
        } catch (Exception ex) { source.sendFailure(Component.literal("Cette commande doit être utilisée par un joueur.")); return null; }
    }

    private static EnergyEffect getEffect(net.minecraft.commands.CommandSourceStack source,int id) {
        if(id<0 || id>=EFFECTS.size()){source.sendFailure(Component.literal("ID invalide. Utilise /energybuilder list."));return null;}
        return EFFECTS.get(id);
    }
    private static void removePresetDisplays(MinecraftServer server, EnergyEffect effect) {
        if (effect.displayIds.isEmpty()) return;
        for (ServerLevel level : server.getAllLevels()) {
            if (!effect.dimension.equals(level.dimension().toString())) continue;
            for (String id : effect.displayIds.split(",")) {
                try {
                    var entity = level.getEntity(UUID.fromString(id));
                    if (entity instanceof Display.BlockDisplay display) display.discard();
                } catch (IllegalArgumentException ignored) { }
            }
        }
    }

    private static void syncPresetDisplays(MinecraftServer server, List<EnergyEffect> before, List<EnergyEffect> after) {
        java.util.Set<String> removed = new java.util.HashSet<>();
        for (EnergyEffect effect : before)
            if (!effect.displayTag.isEmpty() && removed.add(effect.displayTag)) removePresetDisplays(server, effect);
        for (EnergyEffect effect : after)
            if (!effect.displayIds.isEmpty()) removePresetDisplays(server, effect);
    }

    private static void removeEffectAt(MinecraftServer server, int id) {
        EnergyEffect removed = EFFECTS.get(id);
        if (!removed.displayTag.isEmpty()) {
            removePresetDisplays(server, removed);
            String group = removed.displayTag;
            EFFECTS.removeIf(effect -> effect.displayTag.equals(group));
            SELECTED.clear();
        } else {
            EFFECTS.remove(id);
            SELECTED.replaceAll((uuid, selectedId) -> selectedId > id ? selectedId - 1 : selectedId);
            SELECTED.entrySet().removeIf(entry -> entry.getValue() == id);
        }
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> customCreateCommand(String name, boolean centered) {
        return Commands.literal(name)
            .then(Commands.argument("shape", StringArgument.word())
            .then(Commands.argument("radius", FloatArgument.floatArg(0.5f, 16))
            .then(Commands.argument("red", FloatArgument.floatArg(0,1))
            .then(Commands.argument("green", FloatArgument.floatArg(0,1))
            .then(Commands.argument("blue", FloatArgument.floatArg(0,1))
            .then(Commands.argument("red2", FloatArgument.floatArg(0,1))
            .then(Commands.argument("green2", FloatArgument.floatArg(0,1))
            .then(Commands.argument("blue2", FloatArgument.floatArg(0,1))
            .then(Commands.argument("mode", StringArgument.word())
            .then(Commands.argument("speed", FloatArgument.floatArg(-5,5))
            .then(Commands.argument("glow", FloatArgument.floatArg(0.1f,4.0f))
                .executes(c -> createCustomEffect(c, centered)))))))))))));
    }

    private static int createCustomEffect(com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> c, boolean centered) {
        String shape = StringArgument.getString(c, "shape").toLowerCase();
        String mode = StringArgument.getString(c, "mode").toLowerCase();
        if (!validShape(shape) || !List.of("rotate","orbit","pulse","breathe","wave","flicker","static").contains(mode)) {
            c.getSource().sendFailure(Component.literal("Forme ou animation inconnue."));
            return 0;
        }
        ServerPlayer player = c.getSource().getPlayer();
        if (player == null) {
            c.getSource().sendFailure(Component.literal("Cette commande doit être exécutée par un joueur."));
            return 0;
        }
        var hit = player.pick(64.0, 1.0f, false);
        if (!(hit instanceof net.minecraft.world.phys.BlockHitResult blockHit)
                || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) {
            c.getSource().sendFailure(Component.literal("Vise un bloc pour placer l’effet."));
            return 0;
        }
        var target = centered
            ? new net.minecraft.world.phys.Vec3(blockHit.getBlockPos().getX() + 0.5, blockHit.getBlockPos().getY() + 0.5, blockHit.getBlockPos().getZ() + 0.5)
            : blockHit.getLocation();
        EnergyEffect effect = new EnergyEffect(player.level().dimension().toString(), target.x, target.y, target.z,
            FloatArgument.getFloat(c,"radius"), shape,
            FloatArgument.getFloat(c,"red"), FloatArgument.getFloat(c,"green"), FloatArgument.getFloat(c,"blue"));
        effect.r2=FloatArgument.getFloat(c,"red2"); effect.g2=FloatArgument.getFloat(c,"green2"); effect.b2=FloatArgument.getFloat(c,"blue2");
        effect.mode=mode; effect.speed=FloatArgument.getFloat(c,"speed"); effect.glow=FloatArgument.getFloat(c,"glow");
        remember(); EFFECTS.add(effect); saveEffects(c.getSource().getServer());
        String placement = centered ? "centré dans le bloc" : "placé au point visé";
        c.getSource().sendSuccess(() -> Component.literal("§aEffet " + shape + " " + placement + " : " + String.format(java.util.Locale.ROOT, "%.1f, %.1f, %.1f", target.x, target.y, target.z)), false);
        return 1;
    }

    private static void addPreset(ServerPlayer p,String shape,float radius,float r,float g,float b,float r2,float g2,float b2,String mode,float speed) {
        var center = targetBlockCenter(p);
        if (center == null) return;
        EnergyEffect e=new EnergyEffect(p.level().dimension().toString(),center.x,center.y,center.z,radius,shape,r,g,b);
        e.r2=r2;e.g2=g2;e.b2=b2;e.mode=mode;e.speed=speed;EFFECTS.add(e);
    }

    private static net.minecraft.world.phys.Vec3 targetBlockCenter(ServerPlayer player) {
        var hit = player.pick(64.0, 1.0f, false);
        if (!(hit instanceof net.minecraft.world.phys.BlockHitResult blockHit)
                || hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS) return null;
        var pos = blockHit.getBlockPos();
        return new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
    }
    private static void remember() {
        UNDO.push(copyEffects()); while(UNDO.size()>30) UNDO.removeLast(); REDO.clear();
    }
    private static List<EnergyEffect> copyEffects() { List<EnergyEffect> c=new ArrayList<>(); for(EnergyEffect e:EFFECTS)c.add(e.copy()); return c; }
    private static void restore(List<EnergyEffect> copy) { EFFECTS.clear(); EFFECTS.addAll(copy); }
    private static List<String> serializeEffects() { List<String> lines=new ArrayList<>(); for(EnergyEffect e:EFFECTS)lines.add(e.serialize());return lines; }
    private static List<EnergyEffect> parseEffects(List<String> lines) {
        List<EnergyEffect> parsed=new ArrayList<>();
        for(String line:lines){
            if(line.isBlank())continue;
            String[] p=line.split("\\t",-1);
            // Accept the first prototype's literal backslash-t separator and 9-field format.
            if(p.length==1 && line.contains("\\t")) p=line.split(java.util.regex.Pattern.quote("\\t"),-1);
            if(p.length!=9 && p.length!=19 && p.length!=21 && p.length!=22)throw new IllegalArgumentException("Format de création non reconnu.");
            EnergyEffect e=new EnergyEffect(p[0],Double.parseDouble(p[1]),Double.parseDouble(p[2]),Double.parseDouble(p[3]),
                Float.parseFloat(p[4]),p[5],Float.parseFloat(p[6]),Float.parseFloat(p[7]),Float.parseFloat(p[8]));
            if(p.length>=19){
                e.r2=Float.parseFloat(p[9]);e.g2=Float.parseFloat(p[10]);e.b2=Float.parseFloat(p[11]);
                e.rotX=Float.parseFloat(p[12]);e.rotY=Float.parseFloat(p[13]);e.rotZ=Float.parseFloat(p[14]);
                e.mode=p[15];e.speed=Float.parseFloat(p[16]);e.glow=Float.parseFloat(p[17]);e.phase=Float.parseFloat(p[18]);
            }
            if(p.length>=21){e.displayTag=p[19];e.displayPreset=p[20];}
            if(p.length==22)e.displayIds=p[21];
            parsed.add(e);
        } return parsed;
    }

    private void registerWandUse() {
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!(player instanceof ServerPlayer sp) || hand != net.minecraft.world.InteractionHand.MAIN_HAND)
                return net.minecraft.world.InteractionResult.PASS;

            var stack = sp.getItemInHand(hand);
            EditSession session = EDITING.get(sp.getUUID());
            if (isWand(stack)) {
                if (session != null) {
                    exitEditMode(sp);
                    sp.sendSystemMessage(Component.literal("§7Mode édition fermé : hotbar restaurée."));
                    return net.minecraft.world.InteractionResult.SUCCESS;
                }

                int nearest = -1;
                double best = 64.0;
                for (int i = 0; i < EFFECTS.size(); i++) {
                    EnergyEffect effect = EFFECTS.get(i);
                    if (!effect.dimension.equals(sp.level().dimension().toString())) continue;
                    double dx = effect.x - sp.getX();
                    double dy = effect.y - (sp.getY() + sp.getEyeHeight());
                    double dz = effect.z - sp.getZ();
                    double distance = dx * dx + dy * dy + dz * dz;
                    if (distance < best) { best = distance; nearest = i; }
                }

                if (nearest >= 0) {
                    SELECTED.put(sp.getUUID(), nearest);
                    enterEditMode(sp);
                    EnergyEffect picked = EFFECTS.get(nearest);
                    sp.sendSystemMessage(Component.literal("§bCréation #" + nearest + " sélectionnée (" + picked.shape + ")."));
                    sp.sendSystemMessage(Component.literal("§7Hotbar édition : clic droit sur un outil. La wand reste dans son slot pour restaurer l’inventaire."));
                } else {
                    createPulse(sp);
                    sp.sendSystemMessage(Component.literal("§aAucune création proche : impulsion énergétique !"));
                }
                return net.minecraft.world.InteractionResult.SUCCESS;
            }

            if (session != null) {
                int slot = sp.getInventory().getSelectedSlot();
                int tool = slot < session.wandSlot ? slot : slot - 1;
                if (tool >= 0 && tool < 8) applyEditTool(sp, session, tool);
                return net.minecraft.world.InteractionResult.SUCCESS;
            }
            return net.minecraft.world.InteractionResult.PASS;
        });

        net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (EDITING.containsKey(handler.player.getUUID())) exitEditMode(handler.player);
        });
    }

    private static boolean isWand(net.minecraft.world.item.ItemStack stack) {
        return stack.is(net.minecraft.world.item.Items.BLAZE_ROD)
            && stack.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)
            && WAND_NAME.equals(stack.getHoverName().getString());
    }

    private static void enterEditMode(ServerPlayer player) {
        var inventory = player.getInventory();
        int wandSlot = inventory.getSelectedSlot();
        net.minecraft.world.item.ItemStack[] original = new net.minecraft.world.item.ItemStack[9];
        for (int i = 0; i < 9; i++) original[i] = inventory.getItem(i).copy();
        EditSession session = new EditSession(original, wandSlot, inventory.getSelectedSlot());
        EDITING.put(player.getUUID(), session);

        String[] labels = {
            "Tourner −15°", "Tourner +15°", "Monter", "Descendre",
            "Agrandir", "Réduire", "Changer axe", "Supprimer l’effet"
        };
        net.minecraft.world.item.Item[] icons = {
            net.minecraft.world.item.Items.CLOCK, net.minecraft.world.item.Items.CLOCK,
            net.minecraft.world.item.Items.ARROW, net.minecraft.world.item.Items.ARROW,
            net.minecraft.world.item.Items.SLIME_BALL, net.minecraft.world.item.Items.MAGMA_CREAM,
            net.minecraft.world.item.Items.COMPASS, net.minecraft.world.item.Items.BARRIER
        };
        int tool = 0;
        for (int slot = 0; slot < 9; slot++) {
            if (slot == wandSlot) continue;
            inventory.setItem(slot, namedEditTool(icons[tool], labels[tool]));
            tool++;
        }
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    private static net.minecraft.world.item.ItemStack namedEditTool(net.minecraft.world.item.Item item, String name) {
        net.minecraft.world.item.ItemStack stack = new net.minecraft.world.item.ItemStack(item);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, Component.literal("§b" + name));
        return stack;
    }

    private static void exitEditMode(ServerPlayer player) {
        EditSession session = EDITING.remove(player.getUUID());
        if (session == null) return;
        var inventory = player.getInventory();
        for (int i = 0; i < 9; i++) inventory.setItem(i, session.originalItems[i].copy());
        inventory.setSelectedSlot(session.originalSelectedSlot);
        inventory.setChanged();
        player.inventoryMenu.broadcastChanges();
    }

    private static void applyEditTool(ServerPlayer player, EditSession session, int tool) {
        int id = SELECTED.getOrDefault(player.getUUID(), -1);
        if (id < 0 || id >= EFFECTS.size()) {
            player.sendSystemMessage(Component.literal("§cAucune création sélectionnée."));
            return;
        }

        if (tool == 6) {
            session.rotationAxis = (session.rotationAxis + 1) % 3;
            String axis = session.rotationAxis == 0 ? "X" : session.rotationAxis == 1 ? "Y" : "Z";
            player.sendSystemMessage(Component.literal("§bAxe de rotation : " + axis));
            return;
        }
        if (tool == 7) {
            remember();
            removeEffectAt(((ServerLevel) player.level()).getServer(), id);
            saveEffects(((ServerLevel) player.level()).getServer());
            exitEditMode(player);
            player.sendSystemMessage(Component.literal("§cEffet supprimé · inventaire restauré."));
            return;
        }

        EnergyEffect effect = EFFECTS.get(id);
        remember();
        String message;
        switch (tool) {
            case 0 -> { rotateEffect(effect, session.rotationAxis, -15.0f); message = "Rotation −15°"; }
            case 1 -> { rotateEffect(effect, session.rotationAxis, 15.0f); message = "Rotation +15°"; }
            case 2 -> { effect.y += 0.25; message = "Déplacé vers le haut"; }
            case 3 -> { effect.y -= 0.25; message = "Déplacé vers le bas"; }
            case 4 -> { effect.radius = Math.min(64.0f, effect.radius * 1.1f); message = "Taille +10 %"; }
            case 5 -> { effect.radius = Math.max(0.25f, effect.radius / 1.1f); message = "Taille −10 %"; }
            default -> { return; }
        }
        saveEffects(((ServerLevel) player.level()).getServer());
        player.sendSystemMessage(Component.literal("§a" + message + " · axe " + (session.rotationAxis == 0 ? "X" : session.rotationAxis == 1 ? "Y" : "Z")));
    }

    private static void rotateEffect(EnergyEffect effect, int axis, float degrees) {
        if (axis == 0) effect.rotX += degrees;
        else if (axis == 1) effect.rotY += degrees;
        else effect.rotZ += degrees;
    }

    private static final class EditSession {
        private final net.minecraft.world.item.ItemStack[] originalItems;
        private final int wandSlot;
        private final int originalSelectedSlot;
        private int rotationAxis = 1;

        private EditSession(net.minecraft.world.item.ItemStack[] originalItems, int wandSlot, int originalSelectedSlot) {
            this.originalItems = originalItems;
            this.wandSlot = wandSlot;
            this.originalSelectedSlot = originalSelectedSlot;
        }
    }

    private static void createPulse(ServerPlayer p) {
        ServerLevel level=p.level();DustParticleOptions dust=new DustParticleOptions(0x26BFFF,1.8f);
        for(int i=0;i<64;i++){double a=Math.PI*2*i/64;level.sendParticles(dust,p.getX()+Math.cos(a)*1.6,p.getY()+1,p.getZ()+Math.sin(a)*1.6,1,0,0,0,0);}
    }

    private static void renderEffect(ServerLevel level,EnergyEffect e,long tick,boolean preview) {
        if (e.shape.equals("column") || e.shape.equals("holo_column") || e.shape.equals("energy_column")) {
            renderColumn(level, e, tick, preview);
            return;
        }
        int points=e.shape.equals("sphere")?120:(e.shape.equals("star")?80:(e.shape.equals("cube")?48:(e.shape.equals("double_helix")?72:(e.shape.equals("spiral")||e.shape.equals("helix")?80:64))));
        double time=tick*0.025*e.speed;
        double pulse=(e.mode.equals("pulse")||e.mode.equals("breathe"))?1.0+(e.mode.equals("breathe")?0.2:0.12)*Math.sin(tick*0.08*e.speed):1.0;
        int strands=e.shape.equals("double_helix")?2:1;
        for(int strand=0;strand<strands;strand++) for(int i=0;i<points;i++){
            double t=(double)i/points,phase=strand*Math.PI;
            double angle=Math.PI*2*t+((e.mode.equals("rotate")||e.mode.equals("orbit"))?time:0);
            double radius=e.radius*pulse;
            double lx,ly,lz;
            switch(e.shape){
                case "spiral" -> {lx=Math.cos(angle+phase)*radius;ly=(t-0.5)*3.2;lz=Math.sin(angle+phase)*radius;}
                case "helix", "double_helix" -> {lx=Math.cos(angle*2+phase)*radius;ly=(t-0.5)*4.0;lz=Math.sin(angle*2+phase)*radius;}
                case "sphere" -> {double phi=Math.acos(1-2*t);lx=Math.cos(angle)*Math.sin(phi)*radius;ly=Math.cos(phi)*radius;lz=Math.sin(angle)*Math.sin(phi)*radius;}
                case "cube" -> {int edge=i/4;double u=(i%4)/4.0;double[] a=CUBE_VERTICES[CUBE_EDGES[edge][0]],b=CUBE_VERTICES[CUBE_EDGES[edge][1]];lx=(a[0]+(b[0]-a[0])*u)*radius;ly=(a[1]+(b[1]-a[1])*u)*radius;lz=(a[2]+(b[2]-a[2])*u)*radius;}
                case "star" -> {int vertex=i/8;double u=(i%8)/8.0;double a=-Math.PI/2+vertex*Math.PI/5,b=-Math.PI/2+(vertex+1)*Math.PI/5;double ra=vertex%2==0?radius:radius*0.42,rb=(vertex+1)%2==0?radius:radius*0.42;lx=Math.cos(a)*ra*(1-u)+Math.cos(b)*rb*u;lz=Math.sin(a)*ra*(1-u)+Math.sin(b)*rb*u;ly=0;}
                default -> {lx=Math.cos(angle+phase)*radius;ly=0;lz=Math.sin(angle+phase)*radius;}
            }
            if(e.mode.equals("wave")) ly+=Math.sin(angle*2+time)*0.22;
            if(e.mode.equals("flicker") && Math.sin(tick*0.31+i*12.9898+strand*3.1)<-0.25) continue;
            double spin=(e.mode.equals("rotate")||e.mode.equals("orbit"))?time:0;
            double rx=Math.toRadians(e.rotX)+spin*0.4,ry=Math.toRadians(e.rotY)+spin,rz=Math.toRadians(e.rotZ)+spin*0.25;
            double y1=ly*Math.cos(rx)-lz*Math.sin(rx),z1=ly*Math.sin(rx)+lz*Math.cos(rx);
            double x2=lx*Math.cos(ry)+z1*Math.sin(ry),z2=-lx*Math.sin(ry)+z1*Math.cos(ry);
            double x3=x2*Math.cos(rz)-y1*Math.sin(rz),y3=x2*Math.sin(rz)+y1*Math.cos(rz);
            float blend=(float)t;
            int color=blendColor(e.red,e.green,e.blue,e.r2,e.g2,e.b2,blend);
            float size=preview?1.35f:e.glow;
            emitDust(level, color, size, e.x+x3, e.y+y3, e.z+z2);
            if(!preview && e.glow>1.0f && i%3==0)
                emitDust(level, color, Math.min(4.0f,e.glow+0.7f), e.x+x3, e.y+y3, e.z+z2);
        }
    }
    private static void renderColumn(ServerLevel level, EnergyEffect e, long tick, boolean preview) {
        int segments = e.shape.equals("holo_column") ? 64 : 48;
        double time = tick * 0.025 * e.speed;
        double height = Math.max(3.0, e.radius * 2.8);
        double width = Math.max(0.08, e.radius * 0.16);
        double pulse = (e.mode.equals("pulse") || e.mode.equals("breathe"))
            ? 1.0 + 0.12 * Math.sin(tick * 0.08 * e.speed) : 1.0;

        for (int i = 0; i < segments; i++) {
            double t = (double) i / (segments - 1);
            double y = e.y + (t - 0.5) * height;
            if (e.mode.equals("wave")) y += Math.sin(tick * 0.05 * e.speed + t * Math.PI * 4) * 0.08;
            if (e.mode.equals("flicker") && Math.sin(tick * 0.31 + i * 12.9898) < -0.25) continue;
            int color = blendColor(e.red, e.green, e.blue, e.r2, e.g2, e.b2, (float) t);
            float coreSize = preview ? 1.5f : Math.min(4.0f, e.glow + 1.15f);
            float edgeSize = preview ? 0.8f : Math.max(0.35f, e.glow * 0.55f);

            if (e.shape.equals("column")) {
                emitDust(level, color, coreSize, e.x, y, e.z);
                for (int side = 0; side < 4; side++) {
                    double angle = side * Math.PI / 2 + time * (e.mode.equals("rotate") ? 0.12 : 0.0);
                    emitDust(level, color, edgeSize, e.x + Math.cos(angle) * width * pulse, y,
                        e.z + Math.sin(angle) * width * pulse);
                }
            } else if (e.shape.equals("holo_column")) {
                double orbit = e.mode.equals("rotate") || e.mode.equals("orbit") ? time * 0.35 : 0;
                for (int corner = 0; corner < 4; corner++) {
                    double angle = Math.PI / 4 + corner * Math.PI / 2 + orbit;
                    emitDust(level, color, edgeSize, e.x + Math.cos(angle) * e.radius * 0.48,
                        y, e.z + Math.sin(angle) * e.radius * 0.48);
                }
                if (i % 3 == 0) emitDust(level, color, coreSize * 0.72f, e.x, y, e.z);
            } else {
                emitDust(level, color, coreSize, e.x, y, e.z);
                double spin = e.mode.equals("rotate") || e.mode.equals("orbit") ? time : 0;
                for (int strand = 0; strand < 2; strand++) {
                    double angle = t * Math.PI * 8 + strand * Math.PI + spin;
                    double radius = width * 2.6 * pulse;
                    emitDust(level, color, edgeSize, e.x + Math.cos(angle) * radius, y,
                        e.z + Math.sin(angle) * radius);
                }
            }
        }

        int ringPoints = 16;
        double ringRadius = e.shape.equals("holo_column") ? e.radius * 0.48 : width * 1.2;
        for (int end = -1; end <= 1; end += 2) {
            double y = e.y + end * height * 0.5;
            for (int i = 0; i < ringPoints; i++) {
                double angle = (Math.PI * 2 * i / ringPoints) + time * (e.mode.equals("rotate") ? 0.15 : 0.0);
                int color = blendColor(e.red, e.green, e.blue, e.r2, e.g2, e.b2, end < 0 ? 0.0f : 1.0f);
                emitDust(level, color, preview ? 0.9f : Math.max(0.4f, e.glow * 0.65f),
                    e.x + Math.cos(angle) * ringRadius, y, e.z + Math.sin(angle) * ringRadius);
            }
        }
    }

    private static void emitDust(ServerLevel level, int color, float size, double x, double y, double z) {
        if (dotCollector != null) dotCollector.add(new EffectDot(x, y, z, color, size));
        else level.sendParticles(new DustParticleOptions(color, size), x, y, z, 1, 0, 0, 0, 0);
    }

    private record EffectDot(double x, double y, double z, int color, float size) {}

    private static String encodeDots(String dimension, List<EffectDot> dots) {
        StringBuilder out = new StringBuilder(dimension).append('\n');
        for (EffectDot dot : dots) {
            out.append(dot.x).append(',').append(dot.y).append(',').append(dot.z).append(',')
                .append(dot.color).append(',').append(dot.size).append(';');
        }
        return out.toString();
    }

    private static int blendColor(float r1,float g1,float b1,float r2,float g2,float b2,float t) {
        int r=Math.round((r1+(r2-r1)*t)*255),g=Math.round((g1+(g2-g1)*t)*255),b=Math.round((b1+(b2-b1)*t)*255);
        return (r<<16)|(g<<8)|b;
    }
    private static void tickEffects(MinecraftServer server) {
        for (EnergyEffect effect : EFFECTS)
            if (!effect.displayIds.isEmpty()) removePresetDisplays(server, effect);
        animationTick++;
        if (animationTick % 4 != 0) return;

        for (ServerLevel level : server.getAllLevels()) {
            String dimension = level.dimension().toString();
            List<EffectDot> dots = new ArrayList<>();
            dotCollector = dots;
            try {
                for (EnergyEffect effect : EFFECTS) {
                    if (!effect.dimension.equals(dimension)) continue;
                    if (effect.mode.equals("flicker") && animationTick % 32 >= 12) continue;
                    if (!effect.mode.equals("static")) renderEffect(level, effect, animationTick, false);
                    else if (animationTick % 20 == 0) renderEffect(level, effect, animationTick, false);
                }
            } finally {
                dotCollector = null;
            }
            if (!dots.isEmpty()) {
                EffectsDotsPayload payload = new EffectsDotsPayload(encodeDots(dimension, dots));
                for (ServerPlayer player : level.players()) {
                    if (ServerPlayNetworking.canSend(player, EffectsDotsPayload.TYPE))
                        ServerPlayNetworking.send(player, payload);
                }
            }
        }
    }
    private static void loadEffects(MinecraftServer server) {
        saveFile=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("energybuilder-effects.txt");
        EFFECTS.clear();UNDO.clear();REDO.clear();if(!Files.exists(saveFile))return;
        try{EFFECTS.addAll(parseEffects(Files.readAllLines(saveFile,StandardCharsets.UTF_8)));
            System.out.println("[EnergyBuilder] Loaded "+EFFECTS.size()+" saved effects.");
        }catch(Exception e){System.err.println("[EnergyBuilder] Could not load effects: "+e.getMessage());}
    }
    private static void saveEffects(MinecraftServer server) {
        if(saveFile==null)saveFile=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("energybuilder-effects.txt");
        try{Files.createDirectories(saveFile.getParent());Files.write(saveFile,serializeEffects(),StandardCharsets.UTF_8);}
        catch(IOException e){System.err.println("[EnergyBuilder] Could not save effects: "+e.getMessage());}
    }

    private static final class EnergyEffect {
        final String dimension; double x,y,z; float radius,red,green,blue,r2, g2,b2,rotX,rotY,rotZ,speed=1,glow=1.2f,phase;
        String shape,mode="rotate",displayTag="",displayPreset="",displayIds="";
        EnergyEffect(String dimension,double x,double y,double z,float radius,String shape,float red,float green,float blue){
            this.dimension=dimension;this.x=x;this.y=y;this.z=z;this.radius=radius;this.shape=shape;
            this.red=red;this.green=green;this.blue=blue;this.r2=red;this.g2=green;this.b2=blue;
        }
        EnergyEffect copy(){EnergyEffect e=new EnergyEffect(dimension,x,y,z,radius,shape,red,green,blue);
            e.r2=r2;e.g2=g2;e.b2=b2;e.rotX=rotX;e.rotY=rotY;e.rotZ=rotZ;e.speed=speed;e.glow=glow;e.phase=phase;e.mode=mode;
            e.displayTag=displayTag;e.displayPreset=displayPreset;e.displayIds=displayIds;return e;}
        String serialize(){return String.join("\t",dimension,Double.toString(x),Double.toString(y),Double.toString(z),
            Float.toString(radius),shape,Float.toString(red),Float.toString(green),Float.toString(blue),
            Float.toString(r2),Float.toString(g2),Float.toString(b2),Float.toString(rotX),Float.toString(rotY),
            Float.toString(rotZ),mode,Float.toString(speed),Float.toString(glow),Float.toString(phase),displayTag,displayPreset,displayIds);}
    }
}
