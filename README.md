# Energy Builder

Server-side Fabric mod for Minecraft **26.4.1** (Java 25).

## Current implementation

- Admin-only commands and builder wand; right-click near a saved effect to select it.
- Shapes: circle, spiral, sphere, helix, double helix, cube and star.
- Preview effects before saving.
- RGB gradients with two endpoint colors.
- Animation modes: rotate, orbit, pulse, breathe, wave, flicker and static, with adjustable speed.
- Visual glow intensity control (particle size/halo; not real block lighting).
- Editing by ID or current selection: move, rotate on three axes, resize.
- Presets: portal, core, tunnel, reactor, crystal and star.
- List and remove saved effects.
- Undo/redo history for editing operations.
- Persistent effect storage and named export/import files.
- Server-side particles; players do not need to install the mod.

## Commands

All commands are under `/energybuilder`. Run `/energybuilder menu` in-game for the command guide.

Examples:

- `/energybuilder create circle 3 0.1 0.7 1`
- `/energybuilder preview spiral 3 1 0.4 0.05`
- `/energybuilder preset portal` (also `core`, `tunnel`, `reactor`, `crystal`, `star`)
- `/energybuilder select 0` (or right-click near an effect with the wand), then `/energybuilder selected`\n- `/energybuilder move-selected 0 1 0` / `/energybuilder rotate-selected 0 45 0` / `/energybuilder scale-selected 1.5`\n- `/energybuilder move 0 0 1 0`
- `/energybuilder rotate 0 0 45 0`
- `/energybuilder scale 0 1.5`
- `/energybuilder gradient 0 1 0.2 0.8`
- `/energybuilder animate 0 pulse 1.2`
- `/energybuilder glow 0 2.0`
- `/energybuilder undo` / `/energybuilder redo`
- `/energybuilder export my_build` / `/energybuilder import my_build`

RGB values range from 0 to 1. Export files are stored in `config/energybuilder/exports`.

## Interface and limitations

The current interface is a server-side chat command menu. A fully custom graphical screen with buttons requires a client-side component and is not included in this server-only build.

Glow is implemented with larger/brighter-looking particles, not actual world light sources. Preview is a temporary particle display and does not save the effect.

## Build

GitHub Actions builds the JAR with Java 25. Open the latest successful workflow run and download its artifact ZIP. Extract the JAR into the server's `mods` folder.

**Build status:** source compiles in GitHub Actions. A live Minecraft server test is still required before treating the mod as production-ready.
