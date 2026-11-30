# ArgutusFactions — Architecture

A map for agents and humans landing in this codebase cold. Design rules live
in `SPEC.md` (Tyler-approved); this file is only about where things are.

## Variants

Two build trees carry identical sources except two files
(`ArgutusFactions.java` attribute names, `plugin.yml` version):

- `plugin-vanilla-build/` — Paper 26.3, JDK 25, version `X.Y.Z`
- `plugin-hybrid-1.21.1/` — Paper 1.21.1, JDK 21, version `X.Y.Z-hybrid1`

Write a change once in the vanilla tree, copy the changed files over, and
verify with `diff -rq` that only the two variant files differ.
`plugin-STALE-1.0.0-DO-NOT-BUILD/` is a fossil — never build it.

## Entry points

- `ArgutusFactions` (main class) — `onEnable` wires everything: Vault
  economy (hard dependency), `GovRegistry`, `FactionStore`,
  `FactionManager`, `PoliticsEngine`, the listeners, `/f` + `/faction`
  (both bound to `command/FCommand`), and the GUI (`gui/FactionMenu`,
  `gui/PickMenu` founding wizard).
- Schedulers (all in `onEnable`): minute tick (upkeep/tax schedule checks
  in Detroit time, vote resolution, duel expiry), hourly tick (succession
  stages + due constitution amendments), 10-minute safety save, 5-minute
  BlueMap overlay refresh.
- Commands: the whole player surface is `/f ...` in `command/FCommand`
  (text leg). The GUI dispatches through the same command layer — the GUI
  never grants a power the commands would deny (see `logic/GuiAccess`).

## Manager / engine map

- `FactionManager` — the hub. Owns ALL live state (see below), the claim
  methods, the economy bridge to Vault, government helpers, and the daily
  engine: `runDailyUpkeep` (04:00 Detroit: balance snapshots, upkeep +
  claim-drop on unpaid grace, watch, succession notices), plus the tax
  cycle. Its static nested `WarData` is the per-war record.
- `PoliticsEngine` — coups, civil wars, petitions/votes with political
  consequences, succession acts. Called by both legs; enforces authority
  itself.
- `MilitaryRuntime` — Phase 9 military: enlistment records, payroll,
  promotion, muster/dispatch parties, daily military cycle. Lazily created
  by `FactionManager.militaryRuntime()`.
- `gov/` — one `GovernmentModule` per government (11) behind `GovRegistry`;
  modules supply titles, tax/upkeep modifiers, buffs and per-government
  config reads. Government ids are the lowercase strings in `Faction`.
- `logic/` — pure, Bukkit-free rule classes (one per system: `TaxMath`,
  `UpkeepMath`, `CoupMath`, …). If a rule can be stated without Bukkit, it
  lives here and is unit-tested here. Class javadoc names the SPEC section.
- `model/` — plain state records (`Faction`, `Constitution`, `WarParty`,
  `Soldier`, …). No behaviour beyond small derived reads.
- `gui/` — `FactionMenu` (the /f hub and all panels; a `Holder` carries
  panel + context) and `PickMenu` (founding wizard). Display gating is
  `logic/GuiAccess`; layout math is `logic/GuiMath`; staged multi-step
  input state lives in small pure holders (`logic/AmendFlow`, …).

## Seams (cross-plugin)

- `hook/` is the ONLY public API surface for other Argutus plugins.
  `MilitaryHook` (NPCs reads ladder/pay math + party records),
  `ConstitutionHook` (Justice reads constitution views), `FaithHook`,
  `RacesHook`, `SkillsHook`, `LettersHook`, `CrownHook`, `BlockadesHook`,
  `NpcsHook`, `BlueMapHook` — each degrades gracefully when its target
  plugin is absent (`available()` / `HookResolution`). Other plugins never
  receive mutable model objects; hooks hand out views and primitives.
- Inbound direction: Factions reads other plugins through the same hook
  classes (e.g. race ids for composition, faith state for religious wars).

## Where state lives

- In memory: `FactionManager`'s maps — `factions` (id → `Faction`),
  `playerFaction` (member → faction id), `claimOwner` (claim key
  `"world:cx:cz"` → faction id; the maintained index behind
  `claimOwnerAt`/`claimOwnerIndex()`), `relations`, `wars`, `votes`,
  `snapshots`, plus Phase 2–10 state (coups, civil wars, infiltrators,
  pending war declarations, composition snapshots).
- Per-faction state hangs off `model/Faction` (members, claims,
  claimTimes, claimLords, treasury `TreasuryLedger`, constitution,
  traditions, military state).
- On disk: ONE file, `factions.yml` in the plugin data folder, written by
  `store/FactionStore` (atomic temp-file + rename). Persisted keys are a
  frozen surface — never rename them. Saves happen on mutation via
  `manager.save()`, plus the 10-minute safety save.
- Config: `config.yml` (Bukkit config); keys are likewise frozen. Numbers
  that are Tyler-locked design values are read from config with the locked
  default in code — the default in the call site is the design value.

## Testing

JUnit 5, Bukkit-free: pure logic is tested directly; Bukkit-bound wiring
is pinned by source-wiring tests (the `*Test` classes under
`src/test/java/com/argutus/factions/logic/` read the production sources
and assert call/gate placement). Suite size at 1.6.11: 323 per variant.
