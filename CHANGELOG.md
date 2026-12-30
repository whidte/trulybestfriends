# Changelog

All notable player-facing changes to **Truly Best Friends Forever** are documented here in English.
The release workflow automatically extracts the section matching `mod_version` (e.g., `## [1.0.1]`) for CurseForge and GitHub Releases.

## [1.0.1]

### Added
- **Absorption Display**: Living pets with yellow Absorption hearts now display their remaining Absorption amount in the Pet Details panel (both compact sidebar and fullscreen view), synced live from the world.
- **Public Addon API**: Added unified server and client extension APIs across Forge 1.20.1 and NeoForge 1.21.1 for addon mods (custom side tabs, attribute row overlays, and pet lifecycle/NBT events).

### Changed
- **Summon Wheel**: Resized the outer Area Recall icon in the Summon Wheel to its native 16×16 pixel scale so it matches the other pixel elements.
- **Revive Cost Display**: Enhanced revive material cost rendering with live inventory availability checks.

### Fixed
- Guarded server-side entity iteration during pet sync against concurrent modification errors.
