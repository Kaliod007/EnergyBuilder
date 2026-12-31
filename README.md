# Energy Builder

Server-side Fabric mod for Minecraft **26.4.1** (Java 25).

## Current features

- Admin-only commands and builder wand; right-click near a saved effect to select it.
- Shapes: circle, spiral, sphere, helix, double helix, cube and star.
- One-shot preview before saving.
- RGB gradients with two endpoint colors.
- Animation modes: rotate, orbit, pulse, breathe, wave, flicker and static.
- Visual glow intensity using particles (not real block lighting).
- Edit selected creations: move, rotate, resize, recolor, animate and adjust glow.
- Presets: portal, core, tunnel, reactor, crystal and star.
- Undo/redo, persistent saves, named import/export.
- Server-side particles; other players do not need the mod installed.

## Quick start

Run `/energybuilder menu` for the clickable chat menu. It includes quick actions for the wand, saved effects and presets.

Examples:

- `/energybuilder create circle 3 0.1 0.7 1`
- `/energybuilder preview star 3 1 0.4 0.05`
- `/energybuilder preset reactor`
- `/energybuilder select 0` or right-click near an effect with the wand
- `/energybuilder move-selected 0 1 0`
- `/energybuilder rotate-selected 0 45 0`
- `/energybuilder scale-selected 1.5`
- `/energybuilder gradient-selected 1 0.2 0.8`
- `/energybuilder animate-selected breathe 1.2`
- `/energybuilder glow-selected 2.0`
- `/energybuilder undo` / `/energybuilder redo`
- `/energybuilder export my_build` / `/energybuilder import my_build`

RGB values range from 0 to 1. Export files are stored in `config/energybuilder/exports`.

## Interface and limitations

The interface is a clickable server-side chat menu. A fully custom graphical screen with its own window and buttons requires a client-side component and is not included in this server-only version.

Glow uses larger/brighter-looking particles, not actual world light sources. Preview displays a temporary particle snapshot and does not save the effect.

## Build and testing

GitHub Actions builds the JAR with Java 25. Open the latest successful workflow run and download its artifact ZIP, then extract the JAR into the server's `mods` folder.

A successful CI build confirms compilation only. A live Minecraft server test is still required to validate gameplay, effects, saving and performance.
