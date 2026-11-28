# ArgutusFactions

Custom factions plugin for the Argutus Gaming Minecraft servers, built
around one idea: **government is a faction's identity.** A faction's form of
government drives its taxes, buffs, penalties, who can decide what, and how
its wars and politics play out.

- **11 governments** — Monarchy, Republic, Warband, Theocracy, Oligarchy,
  Collective, Fascist, Military Dictatorship (Junta), Anarchist, Feudal,
  Technocracy.
- **Taxes & upkeep** — weekly tax on member savings above a threshold, plus
  per-chunk land upkeep, paid into the faction treasury (via Vault).
- **Politics** — coups with secret signature-gathering, espionage and
  infiltrators, government doctrines, composition effects, and civil wars.
- Land claiming, diplomacy, and faction chat prefixes; faction data is
  per-server (each server's world has its own politics).

## Versions

- **1.6.0 / 1.6.0-hybrid1** — current release: Phase 10 — Traditions
  (16, R34–R41), the R15 first-refusal veto seam + war-declaration veto
  seam, R67 war-lapse abolition (no auto-peace by default), the
  LIFT_BLOCKADE settlement term (Blockades §B8.4), and the diplomacy
  INSTANT/BY-LETTER form choice (Letters §L14). See SPEC.md.
- **1.3.0 / 1.3.0-hybrid1** — religious wars (ArgutusFaith
  integration — war types, casus belli gate, Call to the Faithful, war score,
  religious settlements, religious-war annexation limit). See SPEC.md.
- **1.1.0** — Phases 1–4: governments, taxes, coups,
  espionage, doctrines, civil wars.
  - `plugin-hybrid-1.21.1/` — hybrid 1.21.1 build (Youer, NeoForge + Bukkit)
  - `plugin-vanilla-build/` — Paper 26.3 build
  - `plugin/` — original Paper tree

## Building

Maven. JDK 21 for the hybrid build, JDK 25 for the Paper builds:

```sh
cd plugin-hybrid-1.21.1 && mvn package   # hybrid 1.21.1
cd plugin-vanilla-build && mvn package   # Paper 26.3
```

The locked design authority is `SPEC.md`.
