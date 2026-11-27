# ArgutusFactions — custom factions plugin spec (APPROVED by Tyler, double-checked & build-ready 2026-11-25)

Paper plugin for the Argutus Gaming Minecraft server (Paper 26.3, Java 25,
ThinkPad, Docker). **TARGET CHANGED (Tyler, 2026-11-25 21:10): the new
server is the 1.21.1 hybrid (NeoForge + Bukkit plugins, built for Create
+ Aeronautics) — ArgutusFactions Phase 1 gets PORTED to 1.21.1 alongside
ArgutusCore and ArgutusRaces as part of the main-chat hybrid build, with
the same rotating Bible-verse MOTD and server identity. The staged 26.3
deploy is superseded; do not deploy this plugin to the 26.3 server.**
Replaces KingdomsX — same job (factions, land, diplomacy,
chat prefix), but ours: government is the core identity of a faction, and
government drives taxes, buffs, penalties, who can decide what, and how war
works. Built to sit alongside ArgutusRaces, Vault + DivinityEconomy (money),
LuckPerms, AuctionHouse, BlueMap. ALL numbers live in config.yml — tuning
needs no recompile.

**Scope (Tyler, 2026-11-25):** this is designed for a server much bigger
than a friends list — many factions, real recruitment, real politics.
Thresholds are percentages wherever possible so they scale, and caps
(member, claim, treasury) are config values, not constants. Honest
footnote: the CURRENT ThinkPad server is capped at 10 players; the spec
is built to outgrow it, and growing past 10 is a hardware conversation,
not a redesign.

## Core systems (v1)

- **Faction:** create / disband / rename, description, home chunk + `/f home`,
  open or invite-only, member cap (base 25, config `member-cap-base`;
  governments modify it), faction chat + ally chat (global chat keeps
  the `[Faction]` prefix — MC Bridge global-only relay rule unchanged).
  Respawn fees (double-check fix): respawning at your faction home costs
  25 unless your government says free; factionless world-spawn respawn
  costs 50; charged on respawn, never taking a balance below 0.
- **Ranks:** Leader, Council/Officer, Member, Recruit. What each rank can do
  (invite, kick, claim, spend treasury, set tax, declare war) is set BY
  GOVERNMENT, not one-size-fits-all.
- **Land:** chunk claims. Claim limit = 10 base + 5 per member, modified by
  government (below). Claimed land protects blocks, containers, doors from
  non-members (explosions / PvP rules in config). Claims must be contiguous
  from the home chunk (config toggle). Claiming a chunk costs a one-time
  50 (balance patch — land must be a real expense), paid from the treasury,
  or from the claiming player's own balance if the treasury is short
  (announced in chat). The founding HOME chunk is always free (balance
  patch #2: a brand-new faction has a 0 treasury and could never claim
  its first chunk — bootstrap bug).
- **Treasury:** a faction Vault account. Deposit = anyone in the faction.
  Withdraw / spend = per government rules. Treasury pays daily land upkeep,
  PROGRESSIVE by sprawl (balance patch): chunks 1–20 cost 2/day each,
  21–40 cost 5/day each, 41+ cost 10/day each. A 35-chunk faction pays
  115/day, not 70 — empires bleed, villages don't. Treasury empty at
  upkeep time = warning, then oldest claims auto-drop after a 24h grace
  period (governments may shorten it — Anarchist 12h). No silent wipes.
- **Informed pick menu (same pattern as ArgutusRaces):** at faction creation
  the founder gets a GUI showing EVERY government's full pros, cons, and tax
  model, with a confirm step. Government is not a surprise.
- **Government change:** costs 500 from the treasury, 7-day cooldown, 24h
  "transition" with no government buffs (prevents buff-hopping before a war).
  Who can trigger it depends on the CURRENT government (king decrees it,
  democracy votes, etc.).
- **Persistence:** per-faction + per-player YAML/SQLite, `/f admin reload`,
  admin commands `/f admin setgov / disband / bypass`.
- **Voting engine:** needed by several governments — in-game GUI + chat vote,
  24h default window, majority of votes cast, result announced in faction chat.

## Citizenship baseline — why join a faction at all (Tyler, 2026-11-25)

Being factionless must be a real, measurable disadvantage — not a
lockout (solo play stays viable: ArgutusCore homes, Jobs, and Races all
work factionless), but a tax on going it alone:

- **Land security:** only factions claim. A factionless player's base,
  chests, and farms are open to anyone who finds them. This alone is
  the biggest reason to join, and it costs the plugin nothing.
- **Economy:** factionless players pay +10 percentage points on
  AuctionHouse fees and get −5% on DivinityEconomy market sell prices
  (no guild, no licence). Members pay standard rates before their
  government's own modifiers.
- **Organised labour:** members earn +5% on Job payouts while working
  in their OWN faction's land — the baseline every government stacks
  on top of.
- **Respawn & travel:** `/f home` is members-only, and respawning at a
  faction home costs 25 (most governments; some are free). Factionless
  respawn at world spawn costs 50 (floor-protected, never negative).
- **Politics:** coups, espionage defence, the Watch, dividends,
  bounties — the entire strategic layer simply doesn't exist for the
  unaffiliated. At scale, a factionless player isn't neutral, they're
  a resource node.

Net effect: a faction member is roughly **10–15% more economically
efficient and their base is untouchable**; a solo player keeps total
freedom and pays for it forever. That's the incentive gradient the
whole plugin hangs on.

## The tax engine (applies to all governments)

Paper can't reliably track "income" — DivinityEconomy/Vault only shows a
balance. So tax is a **WEEKLY levy on member balances above a tax-free
floor**, collected Sundays at 04:00 ET (balance patch, 2026-11-25: the
original daily levy at these rates took up to 712/day from a 5,000-balance
player against a 1,000/day Jobs income cap — confiscation, not tax, and
it made saving impossible. All government tax rates in this spec are
WEEKLY rates. Upkeep stays daily — that's the drip the weekly tax funds):

- Taxable = max(0, **average balance** − 250 floor), where average balance
  is the mean of daily snapshots taken at each upkeep tick that week
  (balance patch #2: taxing a Sunday snapshot invited Sunday-eve spending
  sprees, item conversion, and alt-storage dodges. You can't dodge an
  average). Levy = taxable × faction's rate.
- Nobody is ever taxed into negative, and the floor means brand-new / broke
  players pay 0. Recruit rank pays half rate (config).
- Collected tax goes straight to the treasury and is announced:
  "Taxes collected: X from N members. Treasury: Y."
- Offline players are taxed ONLY once a faction is established (Tyler's
  ruling, 2026-11-25): faction has **5+ members OR 30+ claimed chunks**
  (config: `offline-tax-min-members: 5`, `offline-tax-min-claims: 30`).
  Below both thresholds, offline members are exempt — a small faction's
  claim limit (10 + 5/member) keeps its upkeep low enough for active
  members to cover. When a faction first crosses a threshold it gets a
  3-day warning in faction chat before the first offline collection, so
  nobody is ambush-taxed for not playing.
- A member can see exactly what they'll pay: `/f tax` shows their balance,
  the floor, the rate, and their projected levy.

## The eleven governments

### 1. Monarchy — one ruler, fast and stable
- **Decides:** King/Queen alone — tax, treasury, war, government change, kicks.
- **Tax:** King sets the rate, 0–30% (default 15%). No vote, changes instantly.
- **Buffs:** Land upkeep −25%. Claim limit +20%. Treasury gets +10% "royal
  mint" bonus on tax collected.
- **Negatives:** If the leader is offline 7+ days, faction enters Regency:
  all buffs off and upkeep +25% until they return or an officer pays
  1,000 from their own balance to crown a successor (themselves). Members have zero say — a bad king is the faction's
  problem to solve by leaving or revolting (leave penalty waived in Regency).
- **War:** King declares instantly.

### 2. Republic — everybody votes, everything is slow
- **Decides:** Leader is a President (elected, 14-day term, `/f elect`).
  Tax changes, treasury spends over 250, war, and government change all
  require a passed vote.
- **Tax:** Voted rate, hard-capped 0–20% (default 15% — balance patch #2:
  at 10% a max-claim Republic cleared 70/week over upkeep, ~12x poorer
  than a Monarchy the same size; the vote can still lower it).
- **Buffs:** +10% XP for all members while in faction land. Claim limit
  +10 flat, AND member cap +5 (restored 2026-11-25 when Tyler widened
  the scope beyond a friends server — at scale, caps bind again).
  Tax morale: members get Luck attribute +1 for 24h after a tax vote
  passes (double-check fix: "small Luck bonus" now means a number;
  participation is visible — voter list is public in the faction).
- **Negatives:** Nothing big happens fast — a war vote takes 24h, so a
  Republic can be raided before it can legally respond in kind. President
  alone can only spend up to 250/day from the treasury.
- **War:** Vote required (24h).

### 3. Theocracy — the faith taxes and heals
- **Decides:** High Priest/Priestess leads; a Council of 2–3 Clergy (officers)
  must agree (2 of 3) on war and government change. Tax is doctrine — fixed.
- **Tax:** Mandatory tithe, fixed 10%, cannot be lowered. Ever. That's the deal.
- **Buffs:** Members Regen I (slow tick) while in their own faction land near
  the faction altar (a placed block, config item). +25% damage vs undead.
  Respawn at faction home costs nothing (other governments: 25). Land
  upkeep −15% (the faithful maintain the temples — balance patch #2: at a
  fixed 10% tithe with no discount the treasury cleared only ~70/week,
  same starvation as the old Republic).
- **Negatives:** Tithe is non-negotiable even when broke above the floor.
  Cannot ally with a faction whose members are majority Demon/Tiefling race
  (ArgutusRaces check) — holy wars only. Altar destroyed = buffs off until
  it's re-placed.
- **War:** Council vote (fast — 1h window, 2 of 3 clergy).
- **Variant:** a Demon Ethnostate running this government becomes a
  **Cursed Theocracy** instead (see Racial composition). Same church,
  inverted god.

### 4. Merchant Oligarchy — money is the vote
- **Decides:** The 3 richest members (by lifetime treasury contributions) are
  the Board. Board majority decides tax, war, spending. Leader is Chairman —
  tie-breaker only.
- **Tax:** Lowest income levy: Board sets 0–12% (default 5%). BUT a 5%
  transaction tax on AuctionHouse sales by members goes to the treasury
  (config — needs AuctionHouse hook; if the hook fails, fallback is +3%
  on the levy).
- **Buffs:** Treasury earns 2% interest per WEEK, capped at 100/week
  (balance patch: the original 2%/day compounded 5,000 → 9,057 in a
  month — free money from nothing). Claim upkeep −10%.
  Members get 5% better DivinityEconomy market prices if the hook allows,
  otherwise a flat WEEKLY dividend of 25 per member at collection time
  when treasury > 5,000 (double-check fix: the original said "daily
  dividend" — a leftover from the daily-tax draft, and it had no amount).
- **Negatives:** Voting power is literally wealth — a new member has no say
  until they've contributed. Joining costs a 100 entry fee to the treasury.
  If the treasury falls below 500, all buffs off ("insolvent") — except
  during the faction's first 7 days (balance patch #2: founding grace,
  every treasury starts at 0).
- **War:** Board vote (1h window) — wars are business decisions.

### 5. Warband — no taxes, take it from other people
- **Decides:** Warlord leads. Anyone can challenge for leadership: `/f challenge`
  = a duel (both must accept location/time in faction land); winner leads.
- **Tax:** **0%. There is no tax.** Treasury fills only from: tribute — 15%
  of money a member earns from mob kills / Divinity market sales while in
  enemy or neutral land is auto-routed (config %, toggleable per source we
  can actually hook), voluntary deposits, and raid loot.
- **Buffs:** +10% melee damage in enemy/neutral territory. Claim upkeep 0
  for the first 15 chunks. Looting a killed enemy player: 5% of their
  carried balance drops as a payable bounty from their balance (config,
  floor-protected so it can't grief a broke player).
- **Negatives:** Claim limit is HALF normal — warbands don't build empires.
  No alliances (truces only, max 3 days). **No `/f home` teleport**
  (balance patch — a warband with free land, no tax, and a damage buff
  was strictly the best government on the server; no state, you walk).
  Treasury instability is real: no tax base means upkeep on big land
  will bankrupt you, by design.
- **War:** Warlord declares instantly, and warbands are always war-eligible
  targets (no newbie protection timer — config).

### 6. Collective — everything pooled, everyone equal
- **Decides:** No permanent leader — a rotating Coordinator (weekly, by
  roster). Any member can call a vote on anything; majority rules.
- **Tax:** The big one: flat 40% WEEKLY levy — but it's not gone, it's
  pooled. At each weekly collection, after the week's upkeep is covered,
  surplus treasury above a 1,000 reserve is split EQUALLY back to all
  members as a dividend.
- **Buffs:** Hunger drains 20% slower in faction land (shared kitchens,
  thematically). Equal dividend means a broke member still eats — strongest
  safety net of any government. Land upkeep −10% (communal maintenance)
  and member cap +5 (restored at scale, see Republic).
  **Dividend eligibility (balance patch #2):** only members who were
  TAXED this cycle and have been in the faction 7+ days receive a
  dividend — no joining on Saturday to collect on Sunday. (The transfer
  is big by design: in a mixed faction a 10,000-balance member nets
  roughly −2,800/week while a 300-balance member nets +1,000. That's the
  ideology working as intended — but it only pays people who paid in.)
- **Negatives:** 40% is 40% — rich players subsidise everyone and will feel
  it. Private incentive is weak by design: chests in faction land are
  faction-accessible (config toggle, default ON for the Collective only —
  this is the one government where your stuff is everyone's stuff).
- **War:** Full member vote (24h). Collectives are slow to anger.

### 7. Fascist Regime — unity, mobilisation, one will
- **Decides:** Supreme Leader alone, like a Monarchy — but officers are
  appointed and dismissible at will, and there is no Regency succession:
  a dead/absent Leader is replaced by his appointed Deputy, instantly.
- **Tax:** Leader sets 10–25% (default 18%). Minimum is 10% — the state
  is never unfunded.
- **Buffs:** Mobilisation: +5% job/market earnings for members (balance
  patch #2: at +10% this alone was worth up to 500/day faction-wide —
  more than every other government's economy buff combined; +5% is
  still the best personal-earnings buff in the game), land upkeep −15%,
  war declared instantly, espionage defence +25% (secret police — see
  Espionage).
- **Negatives:** Ideological enemies: CANNOT ally with a Republic,
  Collective, or Anarchist faction (relations locked at Neutral or worse).
  Foreign-trade sanction: members pay +5 percentage points on
  AuctionHouse fees. Members
  cannot leave while the faction is at war. High-tax resentment: while
  the tax rate is above 20%, coup support thresholds against this
  faction drop by 10 points (double-check fix: this was a vibe, now
  it's a number).
- **War:** Leader declares instantly.

### 8. Military Dictatorship (Junta) — rule by officers
- **Decides:** The Commander leads, but power lives with the officer
  corps: officers (and only officers) can vote no-confidence and trigger
  a coup at a lower threshold than any other government (see Coups).
  Distinct from Fascism: no ideology, no production machine — just the army.
- **Tax:** Fixed military levy 15%, automatically rises to 25% in war and
  drops back when peace returns. Nobody votes on it. The army is fed first.
- **Buffs:** Members take 10% less PvP damage in their own land (garrison),
  home respawn is free, land upkeep −20% while at war,
  espionage defence +15%.
- **Negatives:** Peacetime decay: after 14 days with no war, ALL buffs
  halve — an army with nothing to do rots. Economy penalty: −5% job and
  market earnings (balance patch #2: at −10% the personal swing vs a
  Fascist's earnings buff was ~1,050/week per member — nobody would
  ever pick Junta; −5% still hurts, which is the point). Recruits have no
  rights: no votes, half tax floor protection, kickable at will.
- **War:** Commander declares instantly; an officer majority can also
  declare (1h vote) if the Commander is absent.

### 9. Anarchist Free Association — no rulers, no tax, no safety net
- **Decides:** Nobody. There is no Leader — only a rotating Spokesperson
  with zero powers (chat title only). Kicks and every binding decision
  need a 75% member vote. This is the only government that is coup-proof:
  there is nobody to overthrow.
- **Tax:** **0%, enforced by the plugin** — an Anarchist faction cannot
  set a tax at all. A voluntary pot exists; giving is public and praised,
  never compelled.
- **Buffs:** Members keep everything they earn, can leave at any time with
  no penalty or cooldown, and get +10% XP everywhere (balance patch #2:
  at +5% this was the weakest buff in the game; +10% EVERYWHERE — not
  land-bound like the Republic's — is the anarchist niche). Land upkeep
  −25% (mutual aid, no bureaucracy — the voluntary pot has to be able
  to actually carry the land). Infiltration yields almost nothing (see
  Espionage) — there's no central plan to steal.
- **Negatives:** Upkeep is paid from the voluntary pot, and the grace
  period before claims drop is 12h instead of 24h — no state, no bailout.
  Reduced claim limit (+3 per member instead of +5 — only the Warband
  claims less). Cannot declare formal
  war and cannot sign binding alliances (truces are handshakes, 24h max).
  Anyone can invite anyone — glorious freedom, and an espionage hole.
- **War:** None. Members PvP as individuals; the Association never does.

### 10. Feudal Pact — a king of kings, lords with real land
- **Decides:** A King rules the capital, but Officers are LORDS: each lord
  personally controls the cluster of claims (their fief) they claimed,
  and the King cannot unclaim, tax-spend, or govern inside a fief
  directly. Two-tier power is the whole point.
- **Tax:** Layered. Members pay 10% to their lord's fief fund; each lord
  pays 30% of the fief fund upward to the royal treasury (balance patch
  #2: at 20% the King cleared ~175/week — he couldn't fund a war, a
  Watch, or a single espionage mission). **Who pays upkeep (clarified):**
  each fief fund pays the upkeep of ITS OWN claims first; the royal
  treasury pays only the capital's claims. The King sees less money
  than a Monarch — but the realm is bigger, and it pays for itself
  locally.
- **Buffs:** Largest claim limit in the game: every lord adds their own
  claim pool (+15 per lord, on top of per-member claims). Upkeep −15%
  inside a lord's own fief (local management works).
- **Negatives:** SECESSION is always on the table: a lord can take their
  fief and leave to found their own faction — and if the King tries to
  strip a lord first, that's a civil war trigger (see Civil Wars). Tax
  leakage is structural: a rich fief under a weak king is a breakaway
  state waiting to happen.
- **War:** King declares; a lord can declare their own fief NEUTRAL in a
  war (their claims keep peacetime protections) — once per war, and the
  King remembers it.

### 11. Technocracy — ruled by the scoreboard (ArgutusCore hook)
- **Decides:** The Council is the 3 members with the highest TOTAL
  ArgutusCore Skills levels, recalculated automatically at each weekly
  tax collection. The highest-level member is the Director. Nobody is
  elected and nobody is appointed — if you out-level the Director, you
  ARE the Director, announced in faction chat. Power is a high score.
  Council/Director eligibility requires 7+ days in the faction (balance
  patch #2 — a max-level stranger can't walk in and take the state on
  day one; tenure rules now match coups).
- **Tax:** Council sets 0–20% (default 10%, weekly); changes need 2 of 3
  Council votes (fast 1h window — experts, not politicians).
- **Buffs:** +15% Skills XP for all members (a state that runs on
  competence makes everyone more competent), land upkeep −10%
  (efficient administration), espionage defence +10% vs Recon/Map
  (their records are systems, not gossip).
- **Negatives:** Leadership instability BY DESIGN: a grinder can take
  your faction over without a coup, a vote, or a word — just by playing
  more than you. Low-skill members have zero political voice. If the
  Council's average total level falls below the config threshold,
  buffs halve ("incompetent administration") — a Technocracy of
  beginners is just a faction with extra steps. Depends on ArgutusCore
  Skills data; if that's ever offline, the Council freezes as-is.
- **War:** Council majority (1h vote).

## Flavor layer — Titles & Doctrines (Tyler-approved, 2026-11-25)

Flavor WITHOUT new governments to balance. Two cosmetic/choice layers
stack on top of any government:

**Titles (display only, zero mechanics):** at creation the founder picks
the faction's style title, shown in chat and `/f info` — a Monarchy can
be a Kingdom, Empire, Principality, or Sultanate; a Republic a
Federation, Commonwealth, or Free Cities; a Fascist Regime a National
State or Directorate; a Junta a Command or Protectorate; an Anarchist
Association a Commune, Free Territory,
or Syndicate; and so on per government (full lists in config). Changing
title costs 100 and shares the government-change cooldown. Same
government, different flag.

**Doctrines (one per faction, one small +/− pair, ONE balance table):**
picked at creation; changing costs 250 with a 7-day cooldown.
- **Militarist:** +5% PvP damage in enemy/neutral land. AuctionHouse
  fees +5%.
- **Mercantile:** +5% on market/AuctionHouse sell prices. Land upkeep
  +10%.
- **Agrarian:** +10% crop yields and Farmer payouts in faction land.
  Mining/Woodcutting/Digging payouts −5%.
- **Industrial:** +10% Miner/Woodcutter/Digger payouts. Crop yields
  −10% in faction land.
- **Scholarly:** +10% Skills XP. PvP damage dealt −5%.
- **Ascetic:** Land upkeep −20%. Weekly tax rate capped at 12% —
  unavailable to governments whose tax is fixed or floored above that
  (Junta, Collective, Fascist above its 10% floor is fine at exactly
  the floor — config decides edge cases, default: Fascist CAN take it
  and is pinned to 10–12%).

A Fascist Agrarian National State and a Fascist Militarist National
State are the same government playing two different games. That's the
flavor engine — doctrines multiply governments, they don't add to them.

**Global stacking caps (balance patch #2):** buffs from different
sources (race + government + doctrine) stack ADDITIVELY, never
multiplicatively, and two totals are hard-capped: **XP gain bonus
+50%** (a Human Technocracy with Scholarly doctrine would otherwise
hit ~+58%) and **PvP damage bonus +15%** (Warband + Militarist +
Fascist-adjacent stacking otherwise creeps past every defence buff in
the game). Defence/damage-reduction bonuses cap at −25% taken. Caps
live in config; hitting the cap is shown in `/f info` so nobody wastes
a doctrine pick on a capped stat.

## Racial composition — Ethnostate vs Melting Pot (Tyler, 2026-11-25)

A faction's racial makeup (from ArgutusRaces) is a strategic choice
with teeth in BOTH directions. Composition is calculated like taxes:
from the week's daily membership snapshots (no Sunday reshuffling),
at the weekly collection, and needs 4+ members to count at all —
below that a faction is "Founding" and has no composition status.

### Homeland synergy (the prize both sides are fighting over)

In their own faction land, members can receive their race's homeland
bonus. Ethnostates get it at FULL strength for the state race; Dominant
factions at HALF for the state race; Melting Pots at HALF for EVERY
member (their own race's bonus). All values respect the global caps.

- **Human:** +5% Job payouts in own land
- **Elf:** +5% movement speed in own land
- **Dwarf:** ore double-drop chance +10 points in own land
- **Vampire:** sunlight damage halved in own land (a shaded homeland)
- **Orc:** +5% melee damage in own land
- **Halfling:** crop double-drop chance +15 points in own land
- **Tiefling:** Hellish Rebuke trigger chance +10 points in own land
- **Merfolk:** dry-out clock paused in own land
- **Demon:** water/rain damage halved in own land
- **Aarakocra:** flight hunger drain −50% in own land
- **Treant:** Verdant Presence radius 8 → 12 in own land

### Ethnostate — 90%+ one race (the "state race")

- **Pros:** Homeland synergy at FULL strength. **Cohesion:** coup
  support thresholds against this faction are +15 points and civil-war
  triggers need +10 points more — a people that is one people does not
  split easily. **Unity:** land upkeep −10% and tax collection +10%
  bonus (compliance; total treasury collection bonuses from all sources
  cap at +15%).
- **Cons:** Your recruitment pool is ONE race out of eleven — growth
  has a hard ceiling set by how many players picked your race on day
  one. **One shared weakness:** the whole faction burns in the same
  sunlight, melts in the same water, grounds in the same rain — an
  enemy doesn't need a strategy, they need a weather report and a
  clock. **Kinship lock:** an Ethnostate cannot ally with an Ethnostate
  of a DIFFERENT race (same-race ethnostates ally freely).
- **Honorary citizens:** the up-to-10% who aren't the state race are
  second-class by mechanic, not vibes: no homeland synergy, +5 points
  on their tax rate, cannot hold Officer rank or higher. If their
  share crosses 10% the faction drops to Dominant at the next weekly
  calculation — purity is a status you maintain, not a box you tick.

### Dominant — 75–89% one race (the transitional state)

Half homeland synergy (state race only), cohesion +5 points, no
alliance lock, no second-class citizens. Most "ethnostates" will
actually live here — one friend of the wrong race shouldn't cost you
everything, and now it costs you exactly half.

### Melting Pot — 4+ races, none above 40%

- **Pros:** Homeland synergy at HALF for every member — the only
  composition where a Dwarf and a Merfolk in the same faction BOTH get
  a homeland bonus. **Diversity dividend:** +1% Job payouts per
  distinct race present, cap +8%, faction-wide in own land.
  **Open recruitment:** literally anyone can join — at scale,
  recruitment speed is the strongest strategic resource there is, and
  the Melting Pot has eleven times the Ethnostate's pool. **Cosmopolitan
  trade:** AuctionHouse fees −5 points, and it can ally with anyone its
  government allows.
- **Cons:** **Fractious:** coup thresholds against it are −10 points,
  and when a civil war comes it splits along racial home clusters —
  the fault lines are pre-drawn. **Tax friction:** the treasury
  receives only 90% of the levy (a state that needs translators
  collects worse). No full synergy, no unity bonuses, ever.

### Government × composition synergies (named, caps still apply)

- **Holy Homeland** (Theocracy + Ethnostate): altar buff radius ×2.
- **National Unity** (Fascist + Ethnostate): espionage defence +10
  points more (total espionage defence modifier caps at +40).
- **Representative Diversity** (Republic + Melting Pot): +5% XP in own
  land on top of the Republic's own.
- **Proletarian International** (Collective + Melting Pot): dividend
  tenure requirement drops from 7 days to 3 — they integrate newcomers
  faster than anyone.
- **Kinship Warband** (Warband + Ethnostate): the +10% melee bonus also
  applies in their OWN land, not just enemy/neutral.
- **Rootless Association** (Anarchist + Melting Pot): XP bonus rises
  to +15% everywhere.
- **Cursed Theocracy** (Theocracy + Demon Ethnostate): NOT blocked —
  it transforms. See the variant below. A church of demons doesn't
  stop being a church. It just starts worshipping something else.

The design intent, stated plainly: an Ethnostate is a **tall** faction
— stronger per member, harder to break, capped growth, one throat to
choke. A Melting Pot is a **wide** faction — weaker per member, easier
to coup, splits along visible lines, and can recruit the entire
server. Different governments cash those shapes out differently, which
is what makes racial makeup a play-style choice instead of a skin.

### Variant: Cursed Theocracy (Tyler, 2026-11-25)

When a **Demon Ethnostate** (90%+ Demon) runs a **Theocracy**, the
government doesn't break — it flips. The faction's government displays
as **Cursed Theocracy** everywhere (chat, `/f info`, pick menus). It
uses the Theocracy code path with an inverted rule set:

- **Formation — the Desecration Rite:** placing the first Cursed Altar
  costs **666 from the treasury** (config, obviously) and takes a 7-day
  Rite transition with no altar buffs. You don't drift into damnation
  by accident; you pay for it and you wait for it.
- **Soul Tithe:** the fixed 10% tithe stays, unlowerable, renamed.
  Some things even hell doesn't negotiate.
- **Cursed Altar** (config block, nether-themed): members near it in
  their own land get **Strength I** — the mirror of the holy altar's
  Regen. The altar preaches offense.
- **Curse the living:** +25% damage vs LIVING mobs (the mirror of the
  holy +25% vs undead).
- **Hellfire rebirth:** home respawn stays free, and respawning grants
  30s of Fire Resistance.
- **Dark pact diplomacy — the alliance lock REVERSES:** a Cursed
  Theocracy cannot ally with a normal Theocracy (ever — the schism is
  permanent while the variant lasts, and Incite Unrest / Decapitate
  actions against normal Theocracies get +10 points success: schism
  agents are already inside), but it CAN ally with Demon-, Vampire-,
  and Tiefling-majority factions that a normal Theocracy is barred
  from touching.
- **Cons — and they're real:** the Cursed Altar's chunk is **always
  visible** on enemy claim maps (Recon/Map reveal it for free; evil
  advertises). Members take **+15% damage from normal-Theocracy
  members** (smite is a vulnerability, not a bonus — it sits outside
  the PvP bonus cap) and suffer **Weakness I** inside a normal
  Theocracy's altar radius (holy ground burns them back). Espionage
  defence stays +10% (terror networks work like confession networks).
- **Collapse:** if the faction drops below Ethnostate composition, the
  variant dies at the next weekly calculation — it reverts to a normal
  Theocracy (with the normal Demon-majority alliance locks, which will
  hurt), and re-cursing requires a fresh Rite and a fresh 666. No
  flickering the curse on and off with one invite.
- Tiefling ethnostates do NOT trigger this — a Tiefling Theocracy is a
  normal, if spicy, Theocracy. Only full Demons flip the church.

## Coups (all governments — Tyler, 2026-11-25: "allow coups")

Any faction of 4+ members can be taken over from inside. Three routes:

- **Palace coup:** an Officer+ gathers SECRET signed support from 40% of
  members (supporters are hidden until it fires — and discoverable by
  counter-espionage). If the Leader has been offline 3+ days (or the
  faction is in Regency), hitting 40% is enough: leadership transfers,
  no fight. If the Leader is ACTIVE, hitting 40% instead forces a 24h
  confidence vote — majority of votes cast deposes them (double-check
  fix: the draft never said what 40% does to a leader who's awake).
- **Popular revolt:** any Member can start a petition; at 60% signed
  support the Leader must step down, call a general vote (24h, majority
  decides), or refuse — refusing a 60% petition is a civil war trigger.
- **Junta exception:** officer no-confidence needs only 30% of OFFICERS.

**Mechanics & anti-abuse:** the plotter posts a 250 bond from their own
balance (lost if the coup fails). Plotters and supporters must have been
in the faction 7+ days. Per-player coup cooldown 14 days. Support
thresholds are percentages with a floor: a coup always needs at least
**2 signed supporters besides the plotter**, however small the faction
(balance patch #2 — 40% of a 4-person faction is 1.6 people, and one
friend is not a movement). A successful coup is the ONE way to change
government with no 500 cost — the new leader picks the government in
the takeover menu — but the normal 7-day government-change cooldown
STARTS at the takeover (balance patch #2: no coup → free change →
paid change chaining).
Treasury stays with the faction. After any coup: 3 days of Instability
(no government buffs, upkeep +25%) while the new order settles.
A failed coup marks the plotters Traitors for 7 days: the Leader can
exile them (kick with no penalty and no rejoin for 14 days) or pardon
them publicly. A failed coup with 30%+ support does not just fizzle —
it becomes a civil war.

## Civil wars (Tyler, 2026-11-25)

- **Triggers:** a failed coup with 30%+ support; a Leader refusing a 60%
  revolt petition; a Feudal King trying to strip a Lord's fief; a
  secession attempt contested by the King.
- **The split:** Loyalists keep the faction name, home chunk, and a share
  of the treasury proportional to their member count. Rebels form a
  temporary Rebel faction (own name chosen by the rebel leader) and keep
  the claims containing their members' set homes (their ArgutusCore
  `/home` points — balance patch #2, "homes" now means a thing the
  plugin can actually check) — Feudal rebels keep their whole fief —
  plus their proportional treasury share. Nobody loses personal money
  or items. Ever.
- **The war:** 72 hours. PvP between the two sides is on everywhere.
  Claim contesting is enabled ONLY between the two civil-war sides (the
  one exception to v1's no-raiding rule): hold the enemy home chunk for
  a CUMULATIVE 60 minutes to win outright — the timer pauses while a
  defender stands in the chunk but never resets (balance patch #2: with
  keep_inventory on and home respawns, a continuous-hour hold against
  defenders respawning IN the chunk was nearly impossible). If the
  timer runs out, the side holding more claims wins. No espionage
  actions between civil-war sides — they're already at war, spying on
  your own civil war is paperwork.
- **The peace:** Losers choose: accept amnesty and rejoin the winners
  (default ON — small server, grudges shouldn't nuke the player base),
  be exiled (leave, 14-day no-rejoin), or — if the Rebels still hold a
  capital chunk at the timer — survive as a permanent new faction with a
  government of their choice. Winners cannot be hit by another civil war
  for 14 days.

## Espionage & subterfuge (Tyler, 2026-11-25)

Paid covert actions, bought from a faction's treasury against a target
faction, run from `/f spy`. Every action has a cost, a cooldown (24h per
faction per action type), and a success roll modified by both sides'
governments. Failed rolls can expose you.

- **Recon (100):** reveal the target's treasury, member count, claim
  count, and officers' last-online times. 85% success.
- **Map claims (150):** reveal the target's claimed-chunk map (text grid /
  BlueMap markers for your faction only). 75%.
- **Steal funds (150):** take 10% of the target treasury (cap 1,000).
  50%. A critical failure exposes the acting FACTION by name. (Balance
  patch #2: the original 200 / 40% / 5%-cap-500 version had NEGATIVE
  expected value against every treasury under 10,000 — literally never
  worth pressing. The new numbers break even around a 3,000 treasury
  and profit against rich targets, which is who theft should target.)
- **Sabotage (300):** target's land upkeep +100% for 3 days AND their
  Watch (below) is disabled for the duration. 50%. (Balance patch #2:
  the original +50% for 1 day inflicted ~58 coins of damage for a 300
  cost — a rounding error with a price tag. ~345 of damage plus a
  blinded Watch is a real weapon, especially against a faction already
  near empty, where it forces claim drops.)
- **Incite unrest (400):** target's next coup threshold drops by 15
  percentage points for 7 days. 45%. This is how you weaponise Coups.
- **Decapitate (500 + 5% of the TARGET's treasury):** target's government
  buffs are disabled for 24h ("leadership in chaos"). 35%. Critical
  failure exposes faction AND the officer who ordered it. Balance patch:
  the cost scales with the target so rich factions can't farm poor ones,
  and a successfully decapitated faction is IMMUNE to Decapitate for
  7 days — no permanent buff shutdown.

**Alert immunity (balance patch #2):** after any SUCCESSFUL hostile
action (Steal, Sabotage, Incite, Decapitate) the target is immune to
further hostile actions for 48h. Recon/Map are exempt (looking isn't
touching). When only a few factions exist, the others ganging one
target with daily sabotage is a death spiral, not a strategy.
**Defence cap (double-check fix):** total espionage defence modifier
caps at +40 points, and every action keeps a minimum 5% success chance
— no faction is ever fully spy-proof, and Fascist + Watch stacking
(25 + 20) stops at the cap like everything else.
**Counter-espionage:** any faction can fund a Watch (treasury upkeep,
25/day, toggle — balance patch #2: at 50/day the Watch ate 40% of a
small faction's entire weekly tax income) for +20% defence against all
actions and a chance to identify the attacking faction after any
attempt, success or fail.
**Government modifiers:** Fascist +25% defence (secret police), Junta
+15%, Theocracy +10% (confession networks), Republic recon is EASIER
against them (+10% attacker — open records) but sabotage harder (−10%),
Anarchists are −25% defence (wide open) but Recon/Map/Steal yield half
value — there's no central state to rob. Merchant Oligarchy can pay
double to hire the best spies (+10% attack) — config-gated.
**Infiltrators (Phase 3):** a member can be flagged, hidden even from
admin lists shown in-game, as an agent planted in another faction,
filing `/f spy report` intel to their true faction. Each report raises
their Exposure meter; at 100% the host faction is told exactly who the
mole is and can exile + bounty them. Coup plots (above) can also be
discovered early by a successful counter-espionage roll against the
plotting faction — a discovered plot loses its secrecy, not its bond.

## Diplomacy & war (v1, deliberately simple)

- Relations: Ally / Truce / Neutral / Enemy, set per government rules above.
- Enemy = PvP allowed in each other's land, claim contesting in v2.
- **Wars lapse (balance patch):** a war with no PvP kill and no claim
  contest between the two sides for 7 days auto-peaces. No declaring war
  on a dead faction to farm "at war" bonuses forever — this is aimed
  squarely at the Junta's peacetime decay, and it applies to everyone.
- No claim-breaking/raiding system in v1 — war in v1 is PvP + bounty +
  land-edge skirmish. Overclaim/raiding is a v2 design question for Tyler
  (it decides whether this stays friendly-small-server or gets hardcore).

## Decisions

1. **LOCKED (Tyler, 2026-11-25): Replace KingdomsX outright.** No trial
   alongside it, and NO migration — `poopy` was only a test kingdom, do not
   re-found it. When Phase 1 deploys (empty-server window, fresh player
   count in the same command chain, per the standing rule): remove the
   KingdomsX jar, back up its data folder, and all factions start fresh
   under ArgutusFactions. The Kingdoms `[G]` chat prefix goes with it —
   ArgutusFactions supplies its own faction prefix in global chat, and the
   MC Bridge global-only relay rule is unchanged.

2. **LOCKED (Tyler, 2026-11-25): Offline tax — yes, but only for factions
   of a certain size.** Threshold rule in the tax engine above (5+ members
   or 30+ claims, 3-day warning on crossing). Small factions are exempt.
3. **LOCKED (Tyler, 2026-11-25): Keep the spicy mechanics as designed.**
   Warband kill-bounty (5% of a killed enemy's balance, floor-protected so
   it can't grief a broke player) and Collective shared chests (faction-
   accessible chests in faction land, default ON for the Collective only,
   config toggle) both stay.

4. **LOCKED (Tyler, 2026-11-25): Expand the roster + add the dirty
   systems.** Fascist Regime, Military Dictatorship, Anarchist Free
   Association, and Feudal Pact added (10 governments total). Coups,
   civil wars, and espionage/subterfuge are all IN as designed above.

## Decisions (continued)

5. **LOCKED (Tyler, 2026-11-25): Balance patch + Technocracy + flavor
   layer approved.** Weekly (not daily) tax, progressive upkeep + 50
   claim cost, Oligarchy interest weekly-capped, scaling Decapitate cost
   + 7-day immunity, wars lapse after 7 inactive days, Warband loses
   `/f home`. Technocracy added as government #11. Flavor comes from
   Titles + Doctrines, NOT more governments — the roster is CLOSED at 11.

6. **LOCKED (Tyler, 2026-11-25): Racial composition + citizenship
   baseline + scope widened.** Faction membership now carries a real,
   quantified advantage over going factionless (land security, ~10–15%
   economic efficiency, the whole political layer). Composition —
   Ethnostate (90%+ one race: full homeland synergy, cohesion, unity
   economy; capped recruitment, one shared weakness, kinship alliance
   lock, second-class honorary citizens), Dominant (75–89%, half
   synergy), Melting Pot (4+ races, none >40%: half synergy for all,
   diversity dividend, open recruitment; fractious, tax friction) —
   is calculated weekly from daily snapshots, with named government ×
   composition synergies. The spec is designed for a server much
   bigger than the current 10-slot box; member-cap buffs restored.

7. **LOCKED (Tyler, 2026-11-25): Balance patch #2 — full second pass.**
   Average-balance tax assessment (kills snapshot dodging); founding
   home chunk free + personal-balance fallback for claim costs;
   Republic default tax 15% and claim-limit buff instead of member cap;
   Theocracy upkeep −15%; Collective dividend requires having been
   taxed + 7-day tenure, and gets upkeep −10% instead of member cap;
   Fascist mobilisation +5% and AH sanction +5 points; Junta economy
   penalty −5%; Oligarchy founding insolvency grace; Anarchist XP +10%
   everywhere, upkeep −25%, 12h grace; Feudal upward share 30% with
   fief funds paying their own claims' upkeep; Technocracy council
   7-day tenure; global caps (XP +50%, PvP damage +15%, damage
   reduction −25%); coup supporter floor of 2 and coup-set governments
   start the change cooldown; civil-war home hold is cumulative 60
   minutes and rebel claims key off ArgutusCore set-homes; Steal and
   Sabotage rebuilt to positive expected value; Watch 25/day; 48h
   hostile-action alert immunity after any successful hit.

## Build phases

- **Phase 1:** Core faction/claims/treasury/tax engine + Monarchy + Republic
  + Warband (the three simplest governments, three totally different tax
  models: set-by-one, voted, none) + Titles (cosmetic, cheap).
- **Phase 2:** Theocracy, Oligarchy, Collective, Fascist Regime, Military
  Dictatorship (all variants of the leader/council code paths) + voting
  polish + COUPS + espionage missions (Recon through Decapitate) and
  counter-espionage Watch + Doctrines + racial composition STATUS
  (Ethnostate / Dominant / Melting Pot calculation, cohesion and
  economy effects, citizenship baseline penalties for the factionless).
- **Phase 3:** Anarchist Association + Feudal Pact (the two structurally
  weird governments: no leader / two-tier fiefs) + Technocracy (needs the
  ArgutusCore Skills API stable) + CIVIL WARS (split, claim contesting,
  peace terms) + planted infiltrators + homeland synergy table and
  government × composition synergies (needs the ArgutusRaces hook for
  the passive-effect rows: Vampire shade, Merfolk dry-out, Aarakocra
  flight hunger, Treant radius).
- **Phase 4 (v2, separate approval):** raiding/overclaim between factions,
  BlueMap claim overlay, MC Bridge faction-event posts (founded / war
  declared / coup / government change / civil war).
