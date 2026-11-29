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

---

## ADDENDUM 2026-11-27 — GUI mandate (Tyler's order): all faction management is GUI-driven

Shipped as **ArgutusFactions 1.2.0** (Paper) / **1.2.0-hybrid1** (hybrid
1.21.1). Bare `/f` (or `/f menu`) opens the management GUI; `/f help`
keeps the text list. This is a presentation-layer retrofit only — **no
game rules changed**.

- **Coverage:** a hub (factionless: found / browse / accept-deny invite;
  members: full overview) with sub-panels for members & roles (paginated
  member list, per-member promote/demote/kick, invite picker, rename,
  description, open-recruitment toggle), treasury & taxes (deposit /
  withdraw with amount presets, tax projection, tax-rate picker that
  starts the same votes the command does, Oligarchy Board and
  Technocracy Council views), claims (claim / unclaim / sethome / home,
  paginated claim list, war-time overclaim), government & doctrines
  (government change with the informed detail + confirm flow, title
  picker, doctrine picker, composition view, and the government-specific
  actions: Republic elections, Warband challenge/accept, Monarchy crown,
  Fascist deputy, Theocracy rite, Feudal secession), diplomacy (faction
  list with relations; ally / truce / neutral / peace / war), politics &
  espionage (palace coup / popular revolt / Junta no-confidence / sign,
  revolt responses — step down, confidence vote, refuse — Watch toggle,
  spy missions with target picker, infiltrator planting, spy report,
  traitor exile / pardon, civil-war settlement), and a vote panel for
  any active vote.
- **Same logic underneath:** every click dispatches through
  `FCommand.guiAction`, i.e. the identical command handlers, so all
  rank/government/cooldown/cost rules are enforced exactly as in chat.
  Commands remain fully functional (console/RCON/admin depend on them).
  The GUI's own gating (`logic/GuiAccess`) is display-only.
- **Confirmations:** disband, leave, kick, unclaim, overclaim, war
  declaration, coup starts, revolt refusal (civil war), rite, doctrine
  change, spy missions, exile, civil-war settlement, and any withdrawal
  that would empty the treasury all require an explicit confirm screen.
- **Free text without commands:** faction creation name, rename,
  description and secession name are entered in an anvil rename field,
  which then hands off to the existing flows (creation still lands in
  the informed government pick menu).
- **Lists paginate** (45/page: members, claims, factions, pickers, spy
  targets) via `logic/GuiMath`; routing/pagination/access logic is
  unit-tested (14 new tests; suite at 129 per variant).

---

## Balance note — 2026-11-27 (claim cost tiers)

Claim cost is no longer a flat 50. It is tiered by how many chunks the
faction already holds, mirroring the upkeep tiers (Tyler's call, so small
factions pay less): holding 0-9 chunks the next claim costs **25**,
holding 10-19 it costs **40**, holding 20+ it costs **50**. Config:
`land.claim-cost-tier1/2/3` (defaults 25/40/50); `land.claim-cost` remains
as the fallback default for tier3 when the tier keys are absent. The
founding home chunk is still free. War overclaim cost (100) is unchanged.
Implemented in `logic/ClaimCost` (unit-tested); shipped in 1.2.1 /
1.2.1-hybrid1.

---

## ADDENDUM 2026-11-27 — Religious wars (ArgutusFaith integration, 1.3.0 / 1.3.0-hybrid1)

Wars now carry a **type set** on `WarData` (comma-joined, persisted): `TERRITORIAL`
(plain `/f war`, the historical default — old saves load as TERRITORIAL) and
`RELIGIOUS`. Declaring a second war of the other type against a faction you are
already fighting **adds** the type to the existing war (dual-type war); scores,
faith and applied terms survive. `WarData` also persists `faithId`, `callOpen`,
`scoreA`/`scoreB`, `appliedTerms` and `endedAt`. **Pair-key convention:** the war
key is the two faction ids sorted as strings joined by `|`; `scoreA` belongs to
the faction whose id sorts first in the key, `scoreB` to the other.
`FactionManager.addWarScore(a, b, scorerFactionId, points)` credits a side by
that convention and persists.

**Declaration** — `/f war <target> religious` (add `territorial` for a dual-type
declaration from the start), or the "Declare RELIGIOUS war" entry in the GUI
diplomacy/relation panel (confirm screen; the casus belli evidence is shown in
chat, and the government's normal authorization — leader or WAR vote — is the
confirm step). Flow: ArgutusFaith must be present (otherwise religious wars
simply cannot be declared; everything else is unchanged) → `religiousCBs`
must return at least one evidence line (shown to the actor; empty = denied,
"No religious casus belli") → the gate in `logic/ReligiousWarMath` (FAITH-SPEC
§F11.2): allowed iff a CB faith exists AND (state faith matches, OR a Theocracy
whose state/majority faith matches, OR majority matches AND state matches);
a faithless faction is never allowed. CB lines are `"KEY: text"` evidence and
do not carry a faith id, so the CB faith is the declarer's state faith, falling
back to its majority faith. **Costs** (treasury, charged when the war actually
declares — for vote governments, when the vote passes): declaration
`war.religious-declare-cost` (250; Theocracies pay ×
`war.religious-theocracy-cost-multiplier`, 0.5) plus the Call to the Faithful
cost `war.call-to-the-faithful-cost` (250; free for Theocracies). In v1 every
religious declaration opens a Call (`callOpen = true`). Insufficient treasury
denies the declaration (or aborts a passed vote with an announcement).

**Vote threading:** `FCommand.war()` stores a pending entry in `FactionManager`
(faction id → `faithId|dual`) when a religious WAR vote is created;
`FactionManager.executeVote` (the `Vote.Type.WAR` case) consumes it, charges
the treasury, and calls the typed `declareWar`. A plain vote has no pending
entry and declares a normal territorial war.

**Call to the Faithful** — `/f joinwar <faction>` (leader only; also a GUI
button on the relation panel when the viewed faction wages an open-call
religious war): the named faction must be a belligerent in a `callOpen`
religious war; the joiner's state OR majority faith must equal the war's
`faithId` (co-religionists only — others get a clear denial); the joiner must
not already be at war with the other belligerent. Cost
`war.religious-join-cost` (100, no call cost). The joiner declares a RELIGIOUS
war on the other belligerent with the same `faithId`.

**War score & settlement** — settlement terms are chosen by the **winner's
leader BEFORE peace** via `/f settlement <term>` (no-arg lists terms, scores
and eligibility for the actor's religious wars). This is the chosen v1 route:
`war.settlement-window-hours` (24) is reserved in config but unused, because
WarData is removed at truce as before; making peace with an unclaimed victory
warns that unchosen terms are lost. The winner is the higher war score (tie =
no winner, no settlement). Terms: `TEMPLE_HANDOVER`,
`HOLY_SITE_CUSTODIANSHIP`, `FORCED_FREEDOM`, `FORCED_CONVERSION` (requires
`ReligiousWarMath.overwhelming`: score ratio ≥
`war.forced-conversion-score-ratio`, 2.0, and winner score ≥
`war.forced-conversion-min-score`, 50), `REPARATIONS` (amount
`war.faith-reparations`, 500, from the loser treasury — executed by
ArgutusFaith), `PRISONER_RELEASE`. Each term applies once per war;
FORCED_CONVERSION and FORCED_FREEDOM are mutually exclusive. Applying a term
calls `FaithHook.applyReligiousSettlement(term, winner, loser, faithId)` and
announces the returned text to both factions; applied terms persist on WarData.

**Annexation limit (§F11.3/§F11.6)** — during a **purely RELIGIOUS** war,
overclaim is refused ("Religious wars do not annex land") unless ArgutusFaith's
optional probes `isHolySiteClaim` / `isCoReligionistMajorityClaim` return true
for the claim. ArgutusFaith v1 does not implement those probes, so the shipped
v1 behaviour is: **religious-only wars never annex**; territorial and dual-type
wars overclaim exactly as before.

**Hook contract (consumed reflectively by `hook/FaithHook`, house style):**
ArgutusFaith's main class must expose public methods `stateFaithOf(UUID) ->
String`, `majorityFaithOf(UUID) -> String`, `religiousCBs(UUID, UUID) ->
List<String>` (evidence lines `"KEY: text"`),
`applyReligiousSettlement(String, UUID, UUID, String) -> String`,
`isCultState(UUID) -> boolean`, `religionName(String) -> String`. Optional:
`isHolySiteClaim(...)`, `isCoReligionistMajorityClaim(...)` (any signature;
probed reflectively). `plugin.yml` softdepends on ArgutusFaith. Religious wars
emit `FACTION_EVENT|type=religious_war_declared|...` in the same pipe format
as every other faction event (MC Bridge compatible).

## ADDENDUM 2026-11-27 — The Military System (Tyler: "add a military system into the factions, so you can join as an enlisted and work your way up. also allows you to participate in coups")

Institutionally this belongs to **ArgutusFactions**: the military is
a faction institution, open in PLAYER factions and NPC factions
alike. The rank and file are people the stack already has — faction
members (players) and **citizens** (ArgutusNPCs interlock: citizen
soldiers are citizens whose service the NPC layer tracks; the NPC
Guard role stays the claim-bound watch — enlisted soldiers are a
separate, ranked institution layered over membership, not a
replacement for guards). **Placement: RUNTIME is Phase 9** — it
rides with the NPC-faction politics build, because coups live
there (NPCs SPEC §25.9). The pure math ships ahead of the runtime
in this pass: `MilitaryMath` (both Factions variants, unit-tested).

### Enlistment & ranks

Any faction member — player or citizen — may **ENLIST** via the
`/f` panel (Military page, GUI-first). Discharge is free in
peacetime; wartime desertion is a dishonor record + grievance
(below). One underlying ladder, eight steps, names flavored per
government:

**Recruit → Private → Corporal → Sergeant → Lieutenant → Captain
→ Commander → General**

Flavor examples (full table in `MilitaryMath.rankName`): Junta
uses the ladder raw (it is a military government); Theocracy —
temple-guard track names (Initiate → Templar → … → Grand
Templar); Feudal — levy names (Levy → Man-at-Arms → … → Knight
Banneret); Warband — war names (Thrall-Fighter → Raider → … →
Warlord's Hand); Anarchist — the ladder exists as **reputation
titles only** (no enforced ranks, rotating coordinators).

**Promotion inputs** (`MilitaryMath.promotionScore`): service
time, war participation (musters answered, battles present),
defense events in claims, training cycles, and leader
commendations. Promotion thresholds per step are config; a
commendation is worth a fixed score block and leaders may commend
only a capped number per period (config) — commendations can't be
farmed by a friendly leader. **Demotion for cause** by the leader
(or a court vote where the government has courts) drops one step
and records the cause. Citizens promote on the Director's
personnel logic in NPC factions; in PLAYER factions citizens
auto-promote up to **Sergeant** and need leader approval beyond
(the leader's army is the leader's call). Players promote on the
same score in both faction kinds — the score is the score.

### Pay — a standing army is a standing expense

Soldiers are paid **military wages from the faction treasury on
the daily cycle**, a separate payroll line from citizen wages
(NPCs §28): soldiers are paid **even when idle** — that is the
point of a standing army, and the cost of one. Pay scales by rank
(`MilitaryMath.dailyPay`: base × rank step × government
multiplier):

- **Junta / Fascist / Warband — premium pay (×1.3) + faster
  promotion** (thresholds ×0.8): the military IS the state.
- **Republic — standard pay, ROTATION:** enlistment terms
  (config days); at term end a soldier may muster out with
  **pension credit** (a treasury-paid severance, config) or
  re-enlist. Small standing army, big reserve (below).
- **Collective — equal pay across ranks** (compressed ladder:
  rank steps add a fraction of the normal bonus — everyone eats).
- **Monarchy — standard + the Royal Guard:** an elite track at
  the capital claim (Commander+ posted at the capital; pay ×1.25,
  first call in defense and in regime weight below).
- **Theocracy — temple guard:** the enlisted track is restricted
  to members **of the state faith** (Faith addon; without Faith,
  to faction members), with a Priest-crossover (a Priest-desk
  citizen or a faithful player may hold temple-guard rank
  alongside their calling).
- **Feudal — LEVY system:** service is OWED per claim held
  (levy quota: N soldiers per claim, config); claim-holders hold
  the **knight track** (officer ladder) while their levies fill
  the enlisted ranks. Unmet levy = the lord's tax surcharge
  (config) — feudalism pays in service or in silver.
- **Technocracy — professional corps:** promotion is
  **skill-gated** — real Skill totals (Core /skills) count toward
  the promotion score and officer steps require skill thresholds.
- **Anarchist — militia:** no standing pay (muster pay only, per
  muster day), anyone may muster, coordinators rotate; the ladder
  is reputation, never command authority over players.

**Unpaid soldiers are coup fuel.** Every day the treasury cannot
meet military payroll, arrears accumulate per soldier; arrears
feed the §25.9 coup triggers directly (PoliticsMath input). An
army that isn't paid stops being yours — the spec means this
literally, in the math.

### Size caps & reserves

Standing soldiers are capped by population + government
(`MilitaryMath.standingCap`: soldiers ≤ population × gov
fraction — Warband/Junta high (0.5), Fascist 0.4, Monarchy/
Feudal/Theocracy 0.3, Technocracy 0.25, Republic/Collective 0.2,
Anarchist 0 standing (militia only)). Mustered-out veterans are
**reserves**: recallable in declared war (interlock: NPCs
veterans, §24.9 — seniority titles mark them), returning at their
muster-out rank for the war's duration.

### Duties — what soldiers DO

- **Garrison posts** in claims: a posted soldier adds to claim
  defense exactly as guard presence does — **player soldiers on
  duty count as guards** for guard-presence mechanics (crime
  catch rates, atrocity leash/guard rules, prisoner escape
  coverage) while posted. Posting is a GUI assignment (claim +
  shift), visible on the Military page.
- **War musters:** on declaration (or defense), enlisted members
  get a muster alert (GUI + login notice) with a rally point;
  answering musters is the core promotion input.
- **Patrol routes:** soldiers can be posted to faction roads/
  routes as route security — this is the Companies §17.9
  "security-staffing majority" made concrete: route garrisons
  are enlisted personnel posted under the faction/company
  arrangement that holds the route, and they count in route
  nationalization control exactly as §17.9 describes.

### Coups — the military is the instrument (extends NPCs §25.9)

§25.9 coup triggers (high Dread, unpaid soldiers, lost war,
atrocity/outlaw leader, ideology/faith pressure) produce **plots**
— but a plot is barracks talk until it has **MILITARY WEIGHT**
(`MilitaryMath.coupWeight`): the share of the officer corps
(Captain+) aligned with the plot, garrison posts held by plot
sympathizers (the capital post weighs most), enlisted sentiment
(a plot the ranks hate fails in the barracks — sentiment is the
satisfaction/arrears ledger read honestly), and treasury control
(whoever holds the treasury pays the army, and the army knows
it). Resolution weighs plot weight against **regime weight**
(loyal officers, capital guard/Royal Guard, the leader's
loyalty/Dread standing):

- **Success** → the §25.9 succession/coup results: leader
  replaced; government change follows the PLOT's alignment — a
  military coup in a Republic installs a **Junta** unless the
  plotters' stated aim was restoring elections (a declared plot
  aim, chosen when the plot ripens: SEIZE / RESTORE / INSTALL
  FAITH — a faith-aligned officer corps can install the state
  faith's candidate, interlocking the religious settlement,
  FAITH-SPEC §F9).
- **Failure** → purge: plotters are executed, exiled, or
  **imprisoned via the POW machinery** (NPCs §28.4). Player
  plotters get the prisoner/exile outcome — **never character
  deletion**; a failed-plot player may instead FLEE: forced
  migration to another faction with a bounty/grievance on their
  head.

**PLAYER PARTICIPATION (the point of the ask).** When a plot
ripens in a faction, its enlisted players and officers receive
**the approach** — an event-driven, deniable GUI prompt (no
persistent "coup menu"; it arrives like the §25.10 login notice
and leaves no standing UI): **JOIN** the plot / stay **LOYAL**
(report it — counter-plot: the leader is warned, the plot may
abort or accelerate) / **STAND ASIDE**. Choices are secret until
resolution (espionage/attribution rules apply — a reported plot
that was fed false names produces grievances, per espionage law).
Officer-rank players' choices weigh most; **a General is a
kingmaker** — a General joining a plot is most of its officer
weight in one person, and everyone at the resolution table knows
it.

**MILITARY GRADUATION.** A player who reaches **General** in an
NPC faction and wins a coup — or is acclaimed by the officer
corps on a leader vacancy (no plot needed: the corps acclaims
its own) — **becomes faction leader**: the barracks road to
graduation, parallel to the civic/contribution road (NPCs
§25.4). Regency rules (§25.5) apply if they go inactive.

**War interlocks.** Muster alerts on declaration; the captor's
capture-vs-kill policy (NPCs §28.4) applies to soldiers first
(they are the combatants); **executing captured enemy OFFICERS
is a worse atrocity class than executing enlisted** (officer
execution = execution infamy ×1.5, ledger-noted — officers are
ransom-value and honor-bound in a way the ranks are not).

### Director NEVER list — military additions

Extending NPCs §25.7: a Director **never enlists or discharges a
PLAYER**, **never promotes a player past Captain** (officer
promotion beyond Captain is the leader's call — in an NPC
faction, the Director proposes, the acclamation/succession rules
decide), **never starts or joins a coup plot**, and **never
orders a purge**. NPC-faction Directors manage CITIZEN soldiers
within mandate (postings, training cycles, payroll monitoring —
and a Director that sees arrears building says so in the
briefing, loudly). Coup math involving NPC factions follows the
§25 handicap rules: no Director-initiated offensive coups against
player factions, ever.

### GUI — the /f Military page

Enlist/discharge · your rank + promotion progress (score broken
into its inputs, same progress-display discipline as contracts) ·
**army payroll status** (soldiers can SEE whether the treasury
can pay them — transparency is deliberate: it feeds the politics)
· postings (garrison/patrol assignments) · muster alerts ·
reserves list. The coup approach is event-driven and deniable,
per above.

### Cross-references

- NPCs §25.10 franchise table: **Junta council suffrage now has
  its mechanism** — Junta votes belong to enlisted OFFICERS
  (Lieutenant+ on this ladder; the council IS the officer corps).
  **Feudal moot voters = levy knights/officers** (claim-holders
  on the knight track + officer citizens).
- NPCs §25.9: coup triggers unchanged; this section supplies the
  instrument (weight, participation, resolution, graduation).
- Companies §17.9: route security staffing = posted enlisted
  personnel (above).
- FAITH-SPEC §F9/§F11: temple-guard track; INSTALL FAITH plot
  aim; officer execution vs the religious-war atrocity ledger.

`MilitaryMath` test targets (shipped with this spec): rank
ladder order + flavor names, promotion score composition +
threshold eligibility, pay table (premium/compressed/elite
multipliers), standing caps by government, coup weight vs regime
weight margins, arrears accumulation. Runtime (enlistment state,
payroll line, postings, approaches, resolutions) is Phase 9.

## Addendum (2026-11-27): Muster, ROE, and War Goals — the Warlord Path

THE LOOP (military section intro): the treasury is weight too —
war funding (soldier wages in war, equipment from faction stocks,
ransoms) flows from the state the Director built. The warlord
spends what his builders made; the zero-build leader (NPCs SPEC
§28.9) fights with a faction behind him or not at all.

MUSTER (Phase 9 runtime, military system): in a DECLARED war, the
leader (or an officer with command rank) may MUSTER faction
soldiers into a war party: enlisted citizens take formation orders
(follow the commander / hold a position / escort a caravan or
prisoner column) up to a cap set by military size + commander rank.
They fight as soldiers do — weaker than players individually, real
in numbers, permanently killable (deaths ledgered, memorials,
families inherit). Outside declared war / outside the leash rules,
mustered soldiers stand down to garrison — no private armies
roaming in peacetime (peacetime escort = small honor-guard cap,
config). GARRISON WEIGHT: claims are defended by posted soldiers +
guards automatically; the war GUI shows EXPECTED DEFENDERS from
real postings — no hidden dice.
COMMAND RESPONSIBILITY: orders carry the order-giver's name.
Soldiers who kill civilians under a player's muster charge the
atrocity to the COMMANDER (and the faction), not just the sword.
The commander sets RULES OF ENGAGEMENT in the muster GUI
(weapons-free / soldiers-only / capture-preferred) and soldiers
follow the set ROE — a careful warlord keeps a clean ledger; a
reckless one owns his Dread.

WAR GOALS — RESOURCES & PRESTIGE (declaration flow gains these
beside territorial/religious): RESOURCE WAR goals: tribute in
goods (scheduled deliveries from the loser's stockpiles/
companies), temporary exploitation rights (winner's workers/
caravans may harvest a named resource claim/area for a term),
caravan toll seizure on a named route, stockpile seizure at a
named warehouse under war rules. War score from holding the
contested resource sites/routes + battles — never civilian harm.
PRESTIGE WAR goals: formal humiliation terms at peace — public
acknowledgment (gazette-posted submission text), tribute parade /
monument rights (winner may raise a victory monument in the
contested/border claim — Core blueprint system, catalog monument),
flag/colors concession (loser's banner displayed at the winner's
hall for a term), and a PRESTIGE SCORE: a standing faction rating
fed by war outcomes, monuments, tier, and faith/ideology standing,
feeding diplomacy weight and migration quality (renowned factions
attract better migrants and officer candidates; a humiliated
faction bleeds both until it redeems itself). Prestige is a number
with inputs/outputs, config-tuned, shown in /f — not a hidden vibe.
Both goal types are LIMITED wars: no annexation beyond their
terms (religious-war discipline); goals may combine in one
declaration with each goal's CB evidenced separately.
PrestigeMath/MusterMath land with the Phase 9 military runtime.

AUTONOMOUS WAR OPERATIONS + COMMAND PRESENCE (Tyler 2026-11-27):
DISPATCHED OPERATIONS — no player required in the field. From the
/f war/orders panel, a leader or authorized officer DISPATCHES a
war party under a CITIZEN OFFICER's field command with a standing
order: DEFEND (named claim/post), PATROL (route/area), RAID/
EXPEDITE (a war-goal target in a declared war — resource site,
route interdiction, monument site), ESCORT (caravan/prisoner
column), GARRISON RELIEF (reinforce a post). Composition is picked
from posted soldiers; the party physically travels (road network =
speed/safety per transport rules; cross-country slower, ambush-
prone). The citizen field commander executes with baseline
competence scaled by rank, EDUCATION (NPCs education system), and
experience — veterans of earlier actions are measurably better.
Parties follow the ROE set at dispatch, observe morale/rout
discipline (a losing party retreats toward home/rally instead of
feeding a grinder — retreat preserves soldiers, may abandon the
objective; Warband/Fascist doctrine may hold longer, config), and
file AFTER-ACTION REPORTS to /f (forces sent/returned, casualties
by name, objective result, loot/tribute secured) with gazette
summaries for major actions. Command responsibility: the ledger
charges the ISSUING authority (and faction) — sending them doesn't
launder orders. Peacetime dispatches: patrol/garrison/escort in
friendly/allied space only (war goals require a declared war).
COMMAND PRESENCE (SLIGHT — Tyler's word; small and capped): a war
party with the faction LEADER physically present gains ~+8%
effectiveness + morale/rout resistance (config); a player OFFICER
(command rank) present adds ~+4%; leader + officers stack with
diminishing returns to a HARD CAP of ~+12% total — presence helps,
it never turns peasants into paladins. Presence also improves
DISCIPLINE (fewer civilian-harm incidents/ROE violations — the
ledger notices supervision) and retreat quality (fewer stragglers
captured). The trade is RISK, stated in the orders GUI: a present
leader/officer is a body on the field — killable and CAPTURABLE
under the POW rules (a captured leader is the most valuable
prisoner class in the ransom model). NPC field commanders can
likewise be captured/killed (a veteran general's death is
gazette-front-page + a prestige hit). Muster-follow and dispatched
modes are the same parties with/without the presence flag — the
bonus computes from who is actually there when fighting happens.
PresenceMath (Phase 9): presenceBonus(leaderPresent,
officersPresent, config) hard-capped; retreat threshold by
doctrine; report completeness; attribution for dispatched parties.

MERCENARIES (cross-reference — NPCs SPEC §29, Tyler 2026-11-27):
everything in this addendum is the machinery mercenary bands are
hired INTO. A band under a field-service contract forms war
parties under the muster/dispatched-operations rules above,
without exception: the hirer sets the ROE in the same GUI, the
party travels and reports the same way, and COMMAND
RESPONSIBILITY charges the hirer for the band's conduct exactly
as for his own enlisted — renting swords does not launder
orders. What mercenaries change is only the LEDGER's other
columns: their wages are a contract payroll (NPCs §29.2, with
the unpaid-void invariant — an unpaid band departs, and a
muster built on it collapses honestly instead of fighting on
credit), their strength counts against the mercenary caps
(NPCs §29.3 — never the majority of a war host), and their
casualties weigh less in Crown exhaustion (NPCs §29.7). Player
members of a band (§29.6) fight under the band-service flag:
their conduct in a band operation ledgers to the band under the
EMPLOYER's command responsibility, not their own faction's.
MercenaryMath lands with the same Phase 9 military runtime as
PrestigeMath/MusterMath above.

---

## CONSTITUTIONS — implementation (v1.4.0, shipped 2026-11-27, both variants)

Built on the pre-existing pure `ConstitutionMath` + `ConstitutionMathTest`
(docKind, article gates, amendment rules, eternity clauses, coup
classification). v1.4.0 adds the runtime around it. BUILD + TEST ONLY at
ship time — staged jars, not deployed.

### Data model (persisted in factions.yml, per faction)

- Faction fields: `last-leader-activity` (epoch millis), `heir`,
  `interim-since`, `succession-notice-sent`, `succession-vote-pending`,
  `interim-spend-day` / `interim-spend-today`, `succession-history`
  (list of `atMillis|oldLeader|newLeader|rule` ledger entries).
- `constitution:` — `{government, doc-kind, adopted-via
  (FOUNDING|MIGRATION|CONVENTION), adopted-at, review-pending,
  sunset-extensions, amendments: [{article, text, via, at}],
  pending: {article, text, via, apply-at, proposer} (delayed amendment),
  archived: [prior constitutions, snapshot form, on government change]}`.
  Field names are general on purpose — Phase 9 NPC regency reuses the shape.
- Article text is NOT stored: it is generated deterministically from the
  government by `logic.ConstitutionText` (six books — I Government &
  Succession, II Rights, III Law & Justice, IV Property & Economy,
  V Faith, VI Military — 2–4 articles each, stable `Art. III.2`-style
  citations and slug ids; the ConstitutionMath eternity ids —
  elections, jury-trial, no-status-crimes, tenets, compensation-floor,
  contract-sanctity — are real articles in their governments). WARBAND
  renders its oral code marked UNWRITTEN, ANARCHIST its principles marked
  NON-BINDING, FEUDAL a charter-web summary.

### Provenance

- FOUNDING: `createFaction` / `createSystemFaction` generate + store the
  constitution; the founder gets "Your constitution: <DocKind> — read it
  with /f constitution".
- MIGRATION: on enable, every existing faction without one gets a
  constitution from its CURRENT government, adoptedVia=MIGRATION, with
  `reviewPending`. The leader sees ONE highlight line when opening /f
  until they run `/f constitution` (which clears it). No nagging. The
  migration note (log + highlight) states gates don't change until
  Justice/Phase 9 consume the articles. The succession activity clock
  also starts at migration (grace — never retroactive).
- CONVENTION: government change archives the old constitution into
  `archived` and generates the new government's, adoptedVia=CONVENTION.

### Viewer

`/f constitution` renders the document in chat: title, docKind + note,
adoptedVia, the six books with citations, per-article amendment suffixes,
amendment history, pending amendment, sunset-extension count, archived
constitutions. `/f info` shows the heir, constitution kind/provenance,
interim status, and succession count.

### Amendment mechanics shipped (per ConstitutionMath.amendmentRule)

- Eternity clauses (`ConstitutionMath.isEternityClause`) refuse
  everywhere with an "ENTRENCHED" message, before any rule runs.
- LEADER_DECREE (fascist) / CROWN_DECREE (monarchy): leader applies
  immediately, ledgered.
- OATH_RENEGOTIATION (feudal): leader applies, recorded as a renegotiated oath.
- COUNCIL_EXTENSION (junta): leader applies; `sunsetExtensions` counter increments.
- TENET_BOUND (theocracy): leader applies after the eternity gate (the
  `tenets` article itself is eternity-refused). Full tenet checking
  lights up with ArgutusFaith — noted, not built.
- SUPERMAJORITY_DELAY (republic): member vote via the existing Vote
  machinery (new `Vote.Type.AMENDMENT`, payload `article|text`), 2/3 of
  votes cast; on pass the amendment is stored as `pendingAmendment` with
  `applyAt = now + constitution.amendment-delay-hours` (default 24) and
  the hourly task applies due ones.
- ASSEMBLY_SUPERMAJORITY (collective): same vote, applies immediately on pass.
- COUNCIL_SCORE (technocracy): officer/council vote, simple majority of votes cast.
- PROPERTY_ENTRENCHED (oligarchy): Board vote (boardOf, 1h window);
  leader applies directly only if no board exists.
- CUSTOM (warband) / NONE (anarchist): refused with flavour text
  (nothing is written / nothing binds).
- Every applied amendment: appended to `amendments`, a FactionEvents
  line (`type=constitution_amended`), and a `GAZETTE|...` log line.

### Succession (player factions)

- Activity: leader join (MechanicsListener), any /f command (FCommand),
  and chat (ChatListener) all stamp `lastLeaderActivity`.
- Config `succession:` — notice-days 7, interim-days 14,
  succession-days 30, grace-days 7, interim-treasury-cap 200.
  Pure ladder in `logic.SuccessionMath.stageFor` /
  `stageForMillis`; an hourly task drives the stages.
- NOTICE: FactionEvents `succession_notice` line + message to online officers (once).
- INTERIM: persisted `interimSince`; the officer council holds capped
  powers — government change blocked in `FactionManager.changeGovernment`,
  amendments blocked in `/f constitution amend`, treasury capped at
  `interim-treasury-cap`/day enforced at: direct `/f withdraw` (all
  direct branches record spend), voted SPEND execution, and treasury-paid
  claim costs. NOT capped (by design): upkeep/tax/system charges — an
  interim council must still be able to keep the lights on; espionage
  and doctrine costs are the known remainder if a stricter cap is wanted.
- SUCCESSION (at succession-days): (1) named heir (`/f heir <player>`,
  leader-only, member-only, `/f heir clear`; shown in /f info) in every
  government; else per-government fallback (`SuccessionMath.fallbackRule`):
  republic/collective = ELECTION via the existing Vote machinery
  (ELECTION vote for the senior officer as candidate, all members
  eligible, 24h; on pass the ELECTION execution completes the succession;
  on failure it falls back to the senior officer — the machinery elects
  a named candidate, it is not an open ballot), monarchy = HEIR_CHAIN
  (senior officer by join order), fascist = SECOND (deputy, else senior
  officer), warband = CHALLENGE (senior officer, event says
  "by challenge-right"), all others = SENIOR_OFFICER (longest-serving
  officer, tiebreak earliest join; falls back to longest-serving member
  when a faction has no officers). Solo factions (no candidate) stay due.
  Completion writes the `successionHistory` ledger entry, a
  FactionEvents `type=succession` line, clears interim/heir, and stamps
  the new leader's activity.
- Returning leader: joining during the interim reclaims automatically
  (interim cleared, `succession_reclaim` event, council stands down) —
  the grace window is the whole interim up to completion. After a
  COMPLETED succession there is no auto-reclaim.

### Gate hook (live-by-data)

`hook.ConstitutionHook` (+ `ArgutusFactions.constitutionHook()` /
`constitutionOf(factionId)`): `constitutionOf` returns a view exposing
docKind, nationalizationCashFraction, statusOffenseAllowed(offense),
privatePrisonAllowed (reads the live republic ban article from the
amendment record), commutationAllowed(serious), imprisonmentAllowed,
courtReviewPower — all delegating to ConstitutionMath with the faction's
current government. These gates are LIVE as data today.

### Consumers not yet built (named)

- Justice: law-editor greying + sentencing caps consuming the hook's
  article gates (status offenses, private prisons, commutation,
  imprisonment, court review).
- Phase 9: crisis runtime (coup classification already in
  ConstitutionMath) and NPC-faction regency reusing the succession data shape.


## INTERFACE LAW (Tyler 2026-11-27 — standing rule, all plugins in the stack)

Every player-facing function ships TWICE: (1) a GUI path in the
relevant hub/panel — the primary surface: buttons, lists, confirms,
progress displays — and (2) a TEXT COMMAND with FULL functional
parity: anything doable in the GUI is doable by command and vice
versa, never a stub, never read-only. Commands follow the house
pattern (hub command + subcommands, tab completion, help output).
Admin/RCON surfaces keep the house pattern (console status/override
commands) IN ADDITION, not instead. Controller parity rides on the
GUI side. Every release report carries an interface-parity line per
plugin; an exception is named explicitly as parity debt with the
release that closes it — silence is not a waiver.

---

## MILITARY — implementation (v1.5.0 / 1.5.0-hybrid1, Phase 9, shipped 2026-11-27, both variants)

BUILD + TEST ONLY — staged jars at `staged-phase9/`, not deployed, not pushed.

### Shipped
- **Pure logic + tests:** `MusterMath` (party caps by commander rank, peacetime honor-guard cap, expected defenders from real postings, morale, ROE capture/civilian-harm tables, AAR completeness), `PresenceMath` (leader +8% / officer +4% / hard cap +12% — locked numbers, config `military.presence.*`; retreat thresholds by doctrine; straggler quality), `PrestigeMath` (score from wars won/lost, monuments, tier; rating bands; diplomacy-weight + migration-quality feeds), `CrisisMath` (crisis classification on ConstitutionMath coup classes), `EspionageAccess` (NONE/RESIDENT/WORKER/OFFICER from infiltrator depth). 20 new tests; 195/variant green.
- **Enlistment runtime** (`MilitaryRuntime`, state in `model/Soldier` + `model/MilitaryState`, persisted in factions.yml): enlist/discharge/recall, 8-step ladder with `MilitaryMath.rankName` flavor, standing caps, wartime-desertion dishonor record, reserves at muster-out rank. **Seam choice (flagged):** Factions owns PLAYER enlistment + all ladder/pay/promotion MATH; citizen soldiers stay NPCs-tracked per spec — `hook/MilitaryHook` exposes ladder data, thresholds, citizen auto-promotion ceiling (Sergeant), pay and standing caps for NPCs to consume. ONE source of truth for the math.
- **Promotion:** `promotionScore` wired on the daily cycle (service days accrue daily; musters/battles/defense/training/commendations feed the record); auto-promotion at thresholds; player promotion past Captain parks as leader-approval-pending (leader approves via GUI + `/f military approve`); demotion-for-cause records the cause; leader commendations capped per day (config). Technocracy officer steps skill-gated via SkillsHook (graceful: no Core = no officer promotion past the gate).
- **Payroll:** daily treasury line via `MilitaryMath.dailyPay` with all government rules — Junta/Fascist/Warband ×1.3 + ×0.8 thresholds (in MilitaryMath), Republic rotation terms + pension credit on muster-out, Collective compressed ladder, Monarchy Royal Guard (Commander+ at capital claim, ×1.25), Theocracy faith-gated enlistment (FaithHook when present, else members), Feudal levy quota per claims + unmet-levy surcharge, Anarchist muster-day pay only + reputation titles. **Arrears** accumulate per soldier and feed PoliticsEngine coup thresholds (up to −15 points by arrears pressure) — the §25.9 input is wired.
- **Postings/musters:** garrison (claim) + patrol (route) postings; expected-defenders in the war GUI computed from REAL postings; muster alerts on war declaration (both sides) and leader/officer muster calls, delivered in-GUI + at login, answering tracked.
- **Order layer:** war-party records + dispatch orders (DEFEND/PATROL/RAID/ESCORT/GARRISON_RELIEF) with dispatch-time ROE and issuer attribution into FactionEvents + GAZETTE lines; after-action report records viewable in /f. **Split (flagged):** physical citizen-party movement is NPCs-entity-side — parties/orders/AAR filing are exposed via `MilitaryHook.activeParties/fileAfterActionReport`; Factions spawns no NPC entities.
- **War goals:** `/f war <faction> goal <TRIBUTE|EXPLOITATION|TOLL|STOCKPILE|ACKNOWLEDGMENT|MONUMENT|FLAG> <detail>` — LIMITED wars, goals + named target persisted on WarData, per-goal CB line recorded at declaration. Prestige shown in `/f info` and `/f military`; diplomacy/migration feeds exposed on MilitaryHook.
- **Coup participation:** when a plot's threshold is checked, enlisted receive THE APPROACH (GUI prompt + login notice, no standing menu); JOIN/LOYAL/ASIDE choices secret until resolution; at resolution `MilitaryMath.coupWeight` vs `regimeWeight` computed from the choices and ledgered (GAZETTE + FactionEvents); LOYAL reporters disclosed to the leader only after resolution. Graduation rides existing succession/coup machinery (a General plotter who wins takes leadership via the normal coup path).
- **Constitutional crisis runtime:** hourly `CrisisMath.evaluate` over succession-dispute, arrears pressure, instability/incite grievance and interim state → per-faction crisis state with named resolution paths, FactionEvents + GAZETTE lines, login notice.
- **Mercenary board door:** /f Military + War panels and `/f mercenary` open the board via `hook/NpcsHook` reflection when ArgutusNPCs exposes it; graceful "board unavailable" otherwise. Board itself is NPCs-owned.
- **Espionage seam:** `FactionManager.espionageAccessLevel(actor, target)` + `ArgutusFactions.espionageAccessLevel(...)` + MilitaryHook — best access level from live infiltrator depth (member=RESIDENT, reporting=WORKER, officer-ranked host member=OFFICER). /f spy runtime untouched.
- **Director NEVER additions enforced by absence:** no Director-callable enlist/discharge/promote-player or coup-participation API exists; `EspionageAccessTest.directorLimitsAreStructural` pins the MilitaryMath ceilings.
- **Interface parity:** every military function ships in the /f GUI (Military + War Orders + Coup Approach panels) AND as `/f military ...` text commands with tab completion; console surface `/f admin military status|payroll|crisis <faction>`.

### Named remainders
- Citizen-soldier postings are NPCs-side records: expected-defenders counts PLAYER postings only until the NPCs wave adds its citizen counts through the hook.
- Prestige faith/ideology standing inputs read 0 until ArgutusFaith exposes a standing value; wars-won/lost counters increment only via future settlement hooks (monuments via MilitaryHook data when NPCs/Core report them).
- Crisis "leader violated constitution" input: no violation ledger exists in Faction data yet, so CONSTITUTIONAL crises fire from the other inputs; the classifier supports the flag the day a ledger lands.
- Coup approach weight is ledgered at resolution and arrears shift thresholds, but the pre-existing signature-threshold coup flow is not replaced by a weight-only resolution (deliberate: existing tested flow stays authoritative).
- Battle/defense event counters on Soldier records are written by the daily/training/muster paths; live PvP-kill battle credit awaits the NPCs/combat wave hook.

---

## ADDENDUM 2026-11-27 — Faction Traditions (Phase 10 expansion wave, DESIGN — approved by Tyler 2026-11-27, not yet built)

A faction is its government plus its racial mix — and until now that
was the whole identity. Two Fascist factions with the same composition
played the same game. **Traditions** are the third identity layer:
a small number of permanent, identity-defining traits a faction
**is**, chosen rarely and earned mostly — "Seafaring", "Horse Lords",
"Night Worship". Where DOCTRINES (Flavor layer, above) are a small
economic +/− pair a leader can swap for 250 on a 7-day cooldown,
traditions are the opposite pole: slow, gated, deed-bound, and
replaced at real political cost. Doctrines are policy. Traditions
are character.

**The one rule that shapes everything below:** a tradition is never
a bonus silo. Every tradition effect is stated as a modifier on a
NAMED mechanic that already exists — ShipMath's bill, TransportMath's
danger term, the ModifierStack pipeline, the altar radius, Crown's
liberty-desire input. If a proposed tradition cannot name the
existing number it bends, it does not ship.

### Slots — few, and they grow with the faction

- **Founding: 1 slot**, filled at creation (see Acquisition).
- **Town tier: +1 slot** (2 total). **City tier: +1 slot** (3 total).
  Tier reads the NPCs population ladder (NPCs SPEC §16.3,
  `PopulationTiers`: Hamlet 5 / Town 10 / City 20 citizens) — the
  same ladder that already gates desks, claim allowance and NPC
  companies, so a tradition slot is one more reason to want citizens.
- **One people, one count:** the tier population for slot
  unlocks is the faction's PLAYER MEMBERS + CITIZENS COUNTED
  TOGETHER — the combined headcount is read against the same
  §16.3 ladder (5 / 10 / 20). A 12-player faction with zero
  citizens holds 2 slots; a 4-player faction with 6 citizens
  is a Town of 10 and holds 2 slots. (Tyler's ruling R35,
  closing ruling 2026-11-27 20:53 EST: "why not count both
  players and npcs together" — this SUPERSEDES the Pass 1
  `max(citizen tier, member-count tier)` reading, adopted
  20:52 and replaced 20:53 the same evening.)
- **A 4th "legacy" slot** — earned by a defining feat
  (win a declared war, raise a cathedral-tier temple, reach the top
  PrestigeMath band) — SHIPS ENABLED (Tyler's ruling R34,
  2026-11-27): `traditions.legacy-slot-enabled: true`. The tier
  slots are 3; the legacy slot is the fourth, and it is only ever
  feat-earned, never tier-granted.
- Slots are ceilings, not entitlements: an unfilled slot is just a
  faction that hasn't become anything else yet. Losing a tier
  (citizens die, members leave) does NOT strip a held tradition —
  identity doesn't evaporate on a bad week — but no NEW slot opens
  until the tier is regained. (Mirrors §16.3's "a tier you cannot
  feed is a tier you lose" for unlocks; held traditions are stickier
  than desks because they are identity, not furniture.)

### Acquisition — picked once, earned ever after

**Founding pick (slot 1 only).** At faction creation, after the
government pick in the informed pick menu, the founder picks ONE
tradition from those whose GATE the founding faction already meets
(government, composition, state faith — gates below). Meeting the
gate is the whole requirement: there is NO minimum faction age
beyond it (Tyler's ruling R36, 2026-11-27) — a faction founded
this morning that somehow meets a gate may pick it. A tradition
whose gate is a DEED (Seafaring, Road Wardens, Master Masons…) can
never be a founding pick: a faction founded this morning has not
run a port for thirty days, whatever its founder clicks. The pick
menu shows the deed-locked traditions greyed with their conditions
— the menu teaches the game, same as the government menu.

**Earned traditions (every slot after the first, and any tradition
with a deed gate).** Each earned tradition has a DEED: a faction-
level condition tracked on the daily cycle from ledgers that
already exist — port operation days and commissioned ships (NPCs
§28.6), completed caravan journeys (NPCs §24.5 / TransportMath),
road-network length held (NPCs §20), template buildings completed
(NPCs §19), espionage missions resolved (Factions Espionage /
NPCs §25.11), days fed without a hunger strike (NPCs §16). When
the deed completes, the tradition becomes AVAILABLE; the faction
takes it into a free slot through its government's decision rule
(below). Availability is announced in faction chat + the /f
Traditions panel: "Your faction has become Seafaring. Take it, or
let it pass." An available tradition not taken within 90 days
(config) lapses back to progress — deeds describe what a faction
IS, and a faction that stopped sailing is no longer Seafaring.

**Zero-build guarantee, applied:** deed progress binds the FACTION,
never the leader's hands. Progress accrues from citizens working,
ships sailing, caravans arriving, soldiers mustering — the daily-
cycle activity of the whole faction. A leader who never places a
block and rarely logs in still earns Seafaring if his faction's
port runs (his succession clock is a separate, existing problem).
No tradition deed may require a named player to personally perform
an action; if a deed can't be counted from faction-level ledgers,
it is redesigned until it can.

**Decision rules — who says yes.** Taking or replacing a tradition
uses the faction's government decision pattern, mirroring
`ConstitutionMath.amendmentRule` (a new pure function,
`TraditionMath.decisionRule(government)`, same shape, separately
tested): LEADER_DECREE (Fascist) / CROWN_DECREE (Monarchy) — leader
decides; SUPERMAJORITY vote (Republic, Collective) via the existing
Vote machinery (new `Vote.Type.TRADITION`); council/board/score
rules for Junta / Oligarchy / Technocracy as per their amendment
rows; TENET_BOUND (Theocracy — the state faith's tenets gate which
traditions may be taken at all, see matrix); OATH_RENEGOTIATION
(Feudal — taking a tradition is an oath-term, ledgered as such);
CUSTOM (Warband — the leader announces it at muster; flavor, same
effect); CONSENSUS (Anarchist — the general-assembly model,
R40, Tyler-confirmed 2026-11-27 20:53 EST: "do it like that";
Gord's design under Tyler's delegation earlier that evening,
from real-world anarchist practice: NO leader decree exists, because
there is no authority who can pick for the commune. Any member
or citizen may PROPOSE a tradition; it is adopted only by
CONSENSUS of the faction's members/citizens. A failed consensus
changes nothing — the faction simply does not take the
tradition — and replacement follows the same road: proposed,
consented, or nothing. The agreement is recorded like every
other government's act; only the decider differs).

### Replacement — rare, costly, and it can shake the state

- One tradition at a time; treasury cost 500 (config
  `traditions.replace-cost`); per-slot cooldown 30 days (config).
  The founding tradition may be replaced like any other — no slot
  is sacred — but see the crisis rule.
- **Identity crisis trigger:** replacing a tradition that is the
  faction's FOUNDING tradition, or one held ≥ 90 days (config),
  files a grievance input into the Phase 9 crisis runtime
  (`CrisisMath.evaluate`, Factions Military implementation): the
  hourly evaluation may classify an IDENTITY crisis alongside the
  existing succession/arrears/instability inputs, with the named
  resolution paths that system already has. A young tradition
  swapped early is a policy change; a founding tradition repudiated
  is a people asking who they are now, and the politics engine
  gets a say.
- **What replacement ALSO does (R37 — Tyler-confirmed
  2026-11-27 20:53 EST: "yes both"; first decided by Gord
  under Tyler's delegation earlier that evening):**
  repudiating a FOUNDING
  tradition (or one held ≥ 90 days) appends an event to Crown's
  legitimacy ledger — through Crown's own event path, as a
  NEGATIVE triumph-class event (`TRADITION_REPUDIATED`, priced
  in Crown's config; Crown SPEC §C4 carries the class). Crown's
  rule stays absolute — no API path adds or removes legitimacy
  outside its event ledger (tested invariant) — and it is
  respected exactly: the ledger is Crown's, the price is
  Crown's; this system only files the fact, as tournaments and
  great projects already do. The CrisisMath input above stands
  IN ADDITION: the people ask who they are, and the crown's
  standing hears about it. An ordinary young-tradition swap
  stays Factions-internal (FactionEvents + GAZETTE lines only).

### The traditions — 16

Each entry: **Gate** (founding eligibility / deed), **Effect**
(modifiers on named mechanics only), flavor line in quotes.
All numbers are config DESIGN DEFAULTS under `traditions.*`,
awaiting Tyler and the closing balance audit.

**1. Seafaring** — *Gate:* deed-locked. Operate a PORT with ≥1
commissioned ship on a SHIP-mode route for 30 cumulative days
(NPCs §28.6, ShipMath / TransportMath Mode SHIP).
*Effect:* ship commission bills ×0.85 (`ShipMath.bill`); SHIP-mode
caravan danger ×0.8 (TransportMath danger term — today 0.5× base
for ships); port fee income +10% (treasury collection pool,
capped — see Stacking). *"The tide is a road, and we run coaches."*

**2. Horse Lords** — *Gate:* deed-locked. Complete 25 caravan
journeys on ROAD-mode routes (NPCs §24.5, TransportMath Mode ROAD).
*Effect:* ROAD-mode caravan travel time ×0.85 (TransportMath speed
term); dispatched-party road travel ×0.85 (Phase 9 dispatched
operations move per transport rules — the muster addendum's travel
term). *"We do not walk to war. We arrive."*

**3. Master Smiths** — *Gate:* founding-eligible if the faction
hosts a company whose industry identity is smithing (Companies §5);
otherwise earned when citizens have held smithing-industry jobs
for 30 cumulative days (NPCs §18 / §16.5 labor pool).
*Effect:* equipment-from-stocks cost for musters −20%
(`MilitaryMath` equipment line — the treasury weight the warlord
path already charges); smithing-industry companies in faction land
+10% output (Companies industry production). *"Other factions buy
swords. Ours remember making them."*

**4. Night Worship** — *Gate:* the state faith is an Undeath faith,
OR vampire EFFECTIVE-race share ≥ 25% of composition — read through
Subrace Unity's one shared function (`RacesHook.getEffectiveRace`):
a vampire of any base race counts as Vampire here, so a Cursed
Treant counts toward this gate. Founding-eligible if the gate is
already met at creation.
*Effect:* state-faith temple conversion radius ×1.25 (ArgutusFaith
temple-presence mechanic, Faith SPEC §temple presence); the Vampire
homeland-synergy row (sunlight damage halved in own land, Racial
Composition above) also applies to vampire members standing in
ALLIED factions' land — the shaded homeland extends to friends.
*"What the sun forbids, the night provides."*

**5. Steppe Riders** — *Gate:* deed-locked; government Warband,
Junta or Fascist only. Win 5 dispatched RAID operations (Phase 9
dispatched operations, RAID order type).
*Effect:* cross-country (off-road) dispatched-party travel ×0.8
(transport cross-country term); RESOURCE war-goal score from held
sites +10% (Muster/War Goals addendum — war score input, not a
damage number). *"Home is wherever the herd stopped last night."*

**6. Rooted Groves** — *Gate:* Treant BASE-race share ≥ 25% of
composition. This gate deliberately reads the base-race field, NOT
the effective race: a Cursed Treant is Vampire to the composition
function and does NOT count here (he counts toward Night Worship
instead — one person, two inheritances, each system reads its own;
the asymmetry is designed, and KEPT by Tyler's ruling R38).
Founding-eligible.
*Effect:* Verdant Presence radius +4 in own land (extends the
Treant homeland-synergy row: 8 → 12 by synergy, → 16 with this
tradition); crop yield in own land +5% (yield pool, capped).
*"We were here before the roads. We will be here after them."*

**7. Counting Houses** — *Gate:* founding-eligible for Merchant
Oligarchy; otherwise earned by hosting 2+ companies (any industry)
for 30 cumulative days (Companies §1 / §18 tenancy records).
*Effect:* AuctionHouse fees −3 points for members in faction land
(the citizenship-baseline fee pool); contract posting fees −25%
(Companies §6 contract lifecycle). *"Every coin in the world
passes a desk eventually. We own desks."*

**8. Iron Discipline** — *Gate:* government Junta or Fascist only;
founding-eligible.
*Effect:* arrears pressure input to coup thresholds halved
(`MilitaryMath` arrears feed into PoliticsEngine — the tradition
modifies the INPUT, thresholds themselves untouched); garrison
expected-defenders ×1.1 (`MusterMath` expected defenders from real
postings — postings unchanged, the same soldiers simply count for
more because they hold formation). *"Pay them late and they still
stand. That is the whole secret."*

**9. Sacred Architecture** — *Gate:* founding-eligible for
Theocracy; otherwise earned by raising a temple-tier or cathedral-
tier temple of the state faith (ArgutusFaith temple tiers, town-
planner building set).
*Effect:* temple/cathedral material bills ×0.8 (Faith temple
construction via `BuildMaterials` bills); altar buff radius +25%
of base (Factions altar system; order rule vs Holy Homeland in
Stacking, below). *"Stone remembers what sermons forget."*

**10. Road Wardens** — *Gate:* deed-locked. Hold ≥ 40 chunks of
road network (NPCs §20, `RoadPlanner`) for 30 consecutive days.
*Effect:* toll income from own-road toll posts +15% (NPCs §24.6
tolls — treasury collection pool, capped); road maintenance cost
−20% (RoadPlanner maintenance term). Expressly does NOT enable
player road speed — NPCs Open Question Q13 stays Tyler's to
answer; this tradition touches caravans, tolls and upkeep only.
*"A road is a promise. We collect on promises."*

**11. Bountiful Harvest** — *Gate:* deed-locked. 30 consecutive
days with zero citizen hunger strikes and a food stockpile ≥ the
faction's 7-day draw (NPCs §16 money loop / food stores).
*Effect:* citizen food draw ×0.9 (a named input of the NPCs
ModifierStack pipeline, §17.1); plague outbreak roll modifier
−25% (NPCs health & plague system — fed people resist).
*"Nobody marches on an empty stomach. Ours never march."*

**12. Archivists** — *Gate:* founding-eligible for Technocracy;
otherwise earned by operating a SCHOOL (NPCs education system,
TEACHER desk) for 30 cumulative days.
*Effect:* citizen education leveling speed +15% (NPCs education —
the same education term that scales dispatched-party field
commanders); member Skill XP +5% in own land (XP pool, under the
global +50% cap). *"We write it down. That is why we win later."*

**13. Oathbound** — *Gate:* government Monarchy or Feudal Pact
only; founding-eligible.
*Effect:* liberty desire of this faction's Crown subjects −10
points (Crown's subject liberty-desire model — a modifier on the
input, subjects still compute their own desire); subject tribute
compliance +10% (Crown subject tribute term). *"An oath is a wall
you carry with you."*

**14. Shadow Brokers** — *Gate:* deed-locked. Resolve 10 successful
espionage missions (Factions Espionage & Subterfuge / NPCs §25.11
mission ledger).
*Effect:* espionage action success +5 points (Factions espionage
table; total espionage modifiers respect the existing caps —
espionage defence across all sources already caps at +40, and the
attack side takes the matching config cap, see Stacking); planted-
agent upkeep −25% (espionage cost line). *"Every court has two
governments. We are the other one."*

**15. Master Masons** — *Gate:* deed-locked. Complete 10 template
buildings through the town planner (NPCs §19, TownPlanner
completion records).
*Effect:* all template-building material bills ×0.9
(`BuildMaterials` bills — real materials from storage, still never
spawned); planner construction duration ×0.85 (TownPlanner project
term). *"Any fool can stack stone. We leave cathedrals."*

**16. Hall of the Dead** — *Gate:* deed-locked. A memorial wall
(NPCs §24.9 veterans & memorial wall) bearing ≥ 10 names.
*Effect:* veteran training aura strength +25% (the §24.9 aura as
carried in ModifierStack); citizen strike-speed ×0.9
(ModifierStack strike-speed input — inside the pipeline's
[0.25, 2.0] clamp, which still closes last). *"The dead hold the
walls the living sleep behind."*

### Gating matrix — summary

| Tradition | Founding pick? | Government gate | Race / faith gate | Deed |
|---|---|---|---|---|
| Seafaring | No — deed only | — | — | Port + ship route, 30 days |
| Horse Lords | No — deed only | — | — | 25 ROAD caravan journeys |
| Master Smiths | If smithing company hosted | — | — | Smithing jobs held 30 days |
| Night Worship | If gate met | — | Undeath state faith OR vampire effective share ≥ 25% | — |
| Steppe Riders | No — deed only | Warband / Junta / Fascist | — | Win 5 dispatched raids |
| Rooted Groves | If gate met | — | Treant base-race share ≥ 25% | — |
| Counting Houses | Oligarchy only | Merchant Oligarchy | — | Host 2+ companies 30 days (non-Oligarchy) |
| Iron Discipline | Yes | Junta / Fascist | — | — |
| Sacred Architecture | Theocracy only | — | State faith (temple deed for others) | Raise temple-tier+ temple |
| Road Wardens | No — deed only | — | — | 40 road chunks held 30 days |
| Bountiful Harvest | No — deed only | — | — | 30 days fed, zero hunger strikes |
| Archivists | Technocracy only | Technocracy | — | Operate a SCHOOL 30 days |
| Oathbound | Yes | Monarchy / Feudal Pact | — | — |
| Shadow Brokers | No — deed only | — | — | 10 successful espionage missions |
| Master Masons | No — deed only | — | — | 10 template buildings completed |
| Hall of the Dead | No — deed only | — | — | Memorial wall with 10+ names |

Government × tradition hard blocks beyond the table: a Theocracy
under TENET_BOUND may be barred by its state faith's tenets from
specific traditions (Faith tenet check at take-time — e.g. a faith
that abhors undeath bars Night Worship regardless of vampire
share); a Cursed Theocracy (variant, above) reads its gates through
the cursed rule set, as it does everything else. Anarchist factions
take traditions by consensus vote and hold them identically —
identity without a state to hold it is still identity (Open
Question 7).

### Stacking discipline — the rule the audit will test

Traditions were designed against the stack, not in ignorance of it.
There are exactly THREE bonus channels in the stack, and traditions
live in two of them, under the caps that already close those
channels:

1. **The Factions additive pools (player-facing economy/combat).**
   Race + government + doctrine already stack ADDITIVELY, never
   multiplicatively, under the global caps (Flavor layer, balance
   patch #2): **XP gain +50%, PvP damage +15%, defence −25% taken,
   treasury collection +15%, espionage defence +40 total.**
   Traditions feed THE SAME pools as a fourth additive source —
   Seafaring's port income and Road Wardens' tolls land in the
   treasury-collection pool, Archivists' XP lands in the XP pool,
   Shadow Brokers respects the espionage caps. No tradition creates
   a new pool, and no tradition effect is multiplicative into these
   pools, ever.
2. **The NPCs ModifierStack pipeline (§17.1).** Citizen numbers
   resolve base → trait → race tag (zero, by law) → government →
   doctrine → **tradition** → company → hard caps. The tradition
   layer slots between doctrine and company, and the pipeline's
   own hard caps still close the stack: worker rate ≤ 50% of a
   player (RateMath ceiling), strike-speed product clamped to
   [0.25, 2.0]. Bountiful Harvest's food draw and Hall of the
   Dead's strike-speed and veteran aura enter HERE and nowhere
   else.
3. **The household standing channels (NPCs §28) — traditions never
   touch these.** Channel 1 (bloodline: fixed kin 0.15 / heir 0.25,
   equal for every member forever, no compounding) and Channel 2
   (office/title benefits, live only while the title is held) are
   standing and loyalty, not economy or combat. No tradition reads
   or writes either channel; no bloodline or title modifies a
   tradition pool. The channels are audited separately precisely
   because they cannot leak into each other.

**Per-pool tradition sub-cap:** traditions together may contribute
at most **+10 points** to any single capped pool (config
`traditions.pool-subcap`) — doctrines stay the bigger lever,
traditions differentiate. `/f info` shows tradition contributions
and cap hits exactly as it already shows doctrine cap hits, so
nobody wastes a slot on a capped stat.

**Radius and duration modifiers are not pool stats** (altar radius,
temple conversion radius, Verdant Presence radius, travel-time
multipliers, material-bill multipliers): they stack by a fixed
order — composition synergy first, then tradition, then
government×composition named synergies — and total radius
multiplication from all sources caps at ×3 (config). Worked case:
a Theocracy Ethnostate with Sacred Architecture gets altar radius
×2 (Holy Homeland) then +25% of base (Sacred Architecture) =
×2.25, under the ×3 cap. Bill/duration multipliers from traditions
never compound with each other because no two traditions modify
the same bill (checked in the list above — Master Masons owns
template bills, Sacred Architecture owns temple bills, Seafaring
owns ship bills).

### NPC factions and the Director

- **Personas pick coherently.** NPC faction founding (NPCs §25)
  draws traditions from the same gates, evaluated against the
  faction's actual government, race mix, state faith and geography:
  a coastal Merfolk-majority persona faction founds with Seafaring
  available only if it meets the deed — it can't, on day one — so
  personas found with gate-met traditions (a Treant-grove faction
  takes Rooted Groves; a Junta takes Iron Discipline) and EARN the
  deed-locked ones through the same trackers as players, at the
  Phase 9 handicap cadence (deed progress accrues under the same
  handicap block as everything else NPC factions do). Persona
  policy profiles (NPCs §25, leader personas) weight which
  available tradition an NPC faction takes first — a MISER doesn't
  rush Counting Houses' replacement fees, a zealot persona takes
  its faith tradition before its economic one. Coherence is the
  requirement: the persona system already exists to make NPC
  factions behave like somebody; traditions are one more thing
  they behave like somebody ABOUT.
- **The Director NEVER touches traditions.** Extending the Director
  NEVER list (NPCs §25.7 and the Military addendum's additions):
  at NO mandate — OFF, ADVISOR, STEWARD, VICEROY — may the Director
  pick, take, replace, or drop a tradition for any faction, player
  or NPC-run (NPC factions' traditions are persona decisions, made
  by the persona layer, not the Director's management cycle). One
  exception, proposals only: an **ADVISOR**-mandate Director may
  PROPOSE a tradition in its daily briefing ("the port has run 30
  days — the faction has become Seafaring; take it?") with the
  leader's one-click approval executing the take through the
  normal decision rule — mirroring ADVISOR's proposals-only
  definition exactly. STEWARD and VICEROY gain nothing here:
  identity is above the Director's pay grade at every mandate,
  and there is no config that relaxes this (hard limit, stated
  like the rest of the NEVER list).

### Data, config, surfaces

- **Persistence (factions.yml, per faction):** `traditions:
  [{id, slot, acquired-via (FOUNDING|DEED), acquired-at}]`,
  `tradition-progress: {deed-id: count}` (daily-cycle counters fed
  from the existing ledgers named in each deed),
  `tradition-available: [ids]` (deed complete, awaiting decision),
  `tradition-cooldown-until` per slot. Pure logic in
  `TraditionMath` (slot count, gate evaluation, deed thresholds,
  decision rules, pool routing + sub-cap) with unit tests, house
  pattern. Per-faction visibility choice (R39, below) persists as
  `traditions-visibility: PUBLIC | HIDDEN` on the faction record.
- **Config block `traditions.*`:** slot tier thresholds (reuse of
  §16.3 values by reference, not duplication), deed thresholds as
  listed, replace-cost 500, replace cooldown 30d, availability
  lapse 90d, identity-crisis held-days 90, pool-subcap 10, radius
  cap ×3, legacy-slot-enabled true (R34). **Every number is a DESIGN
  DEFAULT awaiting Tyler / the closing balance audit.**
- **Interface Law:** the /f hub gains a **Traditions panel** —
  held traditions with flavor + live effect lines, progress bars
  toward every earnable tradition (progress is the faction's own,
  always private; what OTHERS see of held traditions follows the
  faction's visibility choice, R39 below), available traditions awaiting
  decision with the government's decision-rule prompt, and the
  replacement flow with its cost and crisis warning shown BEFORE
  confirm. The founding flow's informed pick menu gains the
  tradition step. **Text parity:** `/f tradition list | info
  <id> | progress | take <id> | replace <slot> <id>` with full
  tab completion; **admin/RCON in addition:** `/f admin tradition
  status | grant | revoke <faction> …`. Controller parity rides
  the GUI side, as everywhere.
- **Visibility (Tyler's ruling R39, 2026-11-27):** whether a
  faction's HELD traditions are public is the FACTION'S OWN
  choice — `traditions-visibility: PUBLIC | HIDDEN` (leader-set,
  DESIGN DEFAULT PUBLIC). PUBLIC: held traditions show to anyone
  in `/f info`, identity worn openly like heraldry. HIDDEN: held
  traditions show only to the faction's own members; an outsider
  reads them only through espionage access (the Phase 9 espionage
  read — a hidden tradition is intel, and stealing the knowledge
  of it is an espionage product). Deed PROGRESS is private to the
  faction under either setting.

### OPEN QUESTIONS — RULING PASS 1 (Tyler, 2026-11-27)

All eight questions were resolved in Ruling Pass 1 (2026-11-27
20:46 EST) and the chapter amended to match. Nothing here
remains open. The CLOSING RULINGS (same evening, 20:53 EST)
then superseded R35 and confirmed R36, R37 and R40 — the
items below carry both wordings where they differ.

1. **Slot count — RESOLVED (R34):** the 4th "legacy" slot is
   ON — it ships enabled, feat-earned (Slots section amended).
2. **Pure-player factions — RESOLVED-SUPERSEDED (R35):**
   Pass 1 (20:52) adopted the explained draft — slot unlocks
   read `max(citizen tier, member-count tier)`. Tyler's
   closing ruling (20:53) REPLACED it: "why not count both
   players and npcs together" — the tier population is
   PLAYER MEMBERS + CITIZENS COUNTED TOGETHER against the
   §16.3 ladder (Slots section amended).
3. **Founding pick breadth — RESOLVED (R36,
   Tyler-confirmed 2026-11-27 20:53 EST: "yeah, makes
   sense"; explained in Pass 1):** the
   GATE is the requirement — no minimum faction age beyond
   meeting it (Acquisition section amended).
4. **Legitimacy and repudiation — RESOLVED (R37,
   Tyler-confirmed 2026-11-27 20:53 EST: "yes both"; first
   decided by Gord under Tyler's delegation):** YES — repudiating a
   founding tradition appends a Crown legitimacy ledger event
   through Crown's own event path (`TRADITION_REPUDIATED`,
   negative triumph-class, priced in Crown's config), IN
   ADDITION to the crisis-runtime input (Replacement section
   and Crown §C4 amended).
5. **The designed asymmetry — RESOLVED (R38):** KEPT — Rooted
   Groves reads base-race Treant share, Night Worship reads
   effective vampire share, exactly as designed.
6. **Visibility — RESOLVED (R39):** a PER-FACTION CHOICE —
   public, or hidden behind espionage (Interface Law section
   amended).
7. **Anarchist factions — RESOLVED (R40, Tyler-confirmed
   2026-11-27 20:53 EST: "do it like that"; Gord's design
   under Tyler's delegation, from real-world anarchist
   practice):**
   NO leader decree — traditions are proposed by any member or
   citizen and adopted by CONSENSUS in general assembly;
   replacement likewise; a failed consensus changes nothing
   (Decision rules amended).
8. **Deed thresholds under the handicap block — RESOLVED
   (R41):** CONFIRMED — NPC factions earn deed-locked
   traditions at the handicapped 0.7× cadence; the handicap
   applies to culture too.

## CLAIM VIEWER — implementation (v1.5.1 / 1.5.1-hybrid1, built 2026-11-27, both variants)

Ordered by Tyler from live play 2026-11-27 21:20 EST ("do it"): players
could not see who owned the land around them. The viewer reads the SAME
claim state Crown's BlueMap political layer renders — each Faction's
claims() set of `world:cx:cz` chunk keys, indexed by owner
(ClaimMap.ownerIndex). No forked claim state, no second claims file.
Scope is FACTION land only (company claims are a separate store and are
not shown).

Surfaces (Interface Law — full parity, one derivation in logic/ClaimMap):

- **GUI chunk map** (hub → Claims → Chunk Map; the factionless hub also
  carries it as "Scout the Land"): a north-up chunk grid centered on the
  player's chunk in a 54-slot panel — lime wool = the viewer's faction,
  light gray = unclaimed, a stable palette color per other faction
  (deterministic order shared with the text symbols). Every cell's lore
  names the owner (or "unclaimed wilderness"), the chunk coords, the
  block range, and states that north is up; the center cell is marked
  "You are here". The bottom-row info item repeats the centering,
  orientation and color legend.
- **/f map**: the same window as ASCII in chat — `+` the viewer's
  position (legend names that chunk's owner), `#` own faction, one
  letter per other faction (first free letter of its name), `.`
  unclaimed — followed by a legend caption naming every symbol.
- **Claims list**: the GUI Claims list panel (pre-existing, paginated)
  and **/f claims** now print the same labelled data — world, chunk
  coords in the store's native units, derived block range and center,
  claim date and fief lord where present (previously /f claims printed
  raw keys).

Window: `land.map-half-width` (default 4) × `land.map-half-height`
(default 2) chunks around the viewer — a 9×5 window, clamped to the
GUI grid; text and GUI always agree. Permissions: the map is open to
faction members and the factionless alike (scouting is the use case);
the claims list remains the viewer's own faction only (a factionless
player gets the clean "not in a faction" answer). No new admin surface
was needed.

---

## PHASE 10 — implementation (v1.6.0 / 1.6.0-hybrid1, built 2026-11-27, both variants)

BUILD + TEST ONLY — staged jars at `staged-phase10/`, not deployed.
230/230 tests per variant (206 baseline + 24 new).

### Job 1 — Traditions (chapter above, rulings R34–R41)
- Pure `logic/TraditionMath`: all 16 traditions with gates/deeds; slots =
  1 founding + Town (10) + City (20) with tier population = PLAYER MEMBERS
  + CITIZENS COUNTED TOGETHER (R35 as superseded — `combinedPopulation`,
  unit-tested against the max-of-either reading); legacy 4th slot SHIPS
  ENABLED (`traditions.legacy-slot-enabled: true`), feat-earned only
  (war won / cathedral / top PrestigeMath band "Legendary").
- Gates: deed-locked traditions are never founding picks; R36 no age
  floor beyond the gate; R38 asymmetry KEPT and unit-tested — Night
  Worship reads the EFFECTIVE vampire share (`RacesHook.raceIdOf`, which
  prefers `getEffectiveRace`), Rooted Groves reads the BASE Treant share
  (new `RacesHook.baseRaceIdOf`, getRace only).
- Decision rules mirror `ConstitutionMath.amendmentRule`'s shape
  (`TraditionMath.decisionRule`); vote governments route through the
  existing Vote machinery (new `Vote.Type.TRADITION`); Anarchist =
  CONSENSUS (R40): zero objections + ≥half the assembly participating,
  enforced in `resolveVote` — a failed consensus changes nothing.
- Replacement: 500 treasury, 30-day per-slot cooldown. REPUDIATION
  (founding tradition, or held ≥90 days — R37) does BOTH: stamps
  `identityCrisisUntil`, which the hourly `CrisisMath.evaluate` (new
  IDENTITY kind) reads in MilitaryRuntime, AND files
  `TRADITION_REPUDIATED` to Crown's legitimacy ledger through Crown's
  own path (`hook/CrownHook`: dedicated event method if Crown exposes
  one, else CrownManager's ledger append; FactionEvents fallback so the
  fact is never lost). Ordinary young swaps stay Factions-internal.
- Stacking: traditions feed the existing pools as a fourth additive
  source with the per-pool sub-cap +10 (`traditions.pool-subcap`,
  `FactionManager.traditionPoolPoints`); radius stacking order and the
  ×3 cap live in `TraditionMath.stackedRadius` (spec worked case tested).
- Deeds: faction-level counters via `recordTraditionProgress` (public
  API + admin command) fed from faction ledgers — zero-build by
  construction; NPC pace 0.7× (R41). Availability lapses after 90 days
  on the daily (04:00) cycle. Visibility R39: `traditions-visibility`
  PUBLIC/HIDDEN, leader-set; HIDDEN reads require membership or
  espionage access (`traditionsVisibleTo`).
- Persistence: per-faction in factions.yml (held slots, progress,
  available, cooldowns, visibility, legacy feats, crisis stamp).
- Surfaces: /f hub Traditions panel (held, progress, available with
  take/founding clicks, replacement via confirm screen with the
  REPUDIATION warning shown BEFORE confirm, visibility toggle, veto
  release) + `/f tradition list|info|progress|take|founding|replace|
  visibility|propose` with tab completion + `/f admin tradition
  status|grant|revoke|progress|legacy`. Founding pick: creation now
  prompts the founder; the pick itself is panel/command (the PickMenu
  government flow is unchanged).

### Job 2 — R15 veto seam (Factions owns; Crown §C12 cites)
- Pure `logic/ClaimVeto` + registry in FactionManager, persisted in
  factions.yml (`claim-discoveries`). Claim identity is the claim
  viewer's store format (`world:cx:cz`, `ClaimMap.Coord.key()`) — no
  new claim state. `claimChunk` checks the veto FIRST: a third party's
  claim over a DISCOVERED structure inside an ACTIVE charter's running
  first-refusal window is REFUSED outright, no charge; outside the
  window/door charters block nothing (all unit-tested).
- War half (§C11 remainder R1): `logic/WarDeclarationVeto` callbacks
  registered on the manager are consulted at the top of the full
  `declareWar` — every declaration path (direct, voted, religious,
  goals) passes through it.
- Published contract (on `ArgutusFactions` + FactionManager):
  `registerDiscovery(claimKey, holderFactionId, holderPlayerId,
  charterId, windowEndsAt)`, `setCharterActive(charterId, active)`,
  `releaseClaimVeto(claimKey, holderFactionId, holderPlayerId)`,
  `activeClaimVeto(claimKey, claimerFactionId, claimerPlayerId)`,
  `registerWarDeclarationVeto(WarDeclarationVeto)`,
  `unregisterWarDeclarationVeto(...)`,
  `warDeclarationVetoReason(declarer, target)`.
  Player surfaces: `/f veto` (list mine + blocking-here), `/f veto
  release`; admin `/f admin veto list|register|charter`.

### Job 3 — R67 abolition
- The 7-day auto-peace lapse is REMOVED from shipped behavior:
  `war.lapse-days` now defaults to **0 = NO lapse** (`logic/
  WarLapseMath`; the daily cycle only lapses when a positive value is
  configured). Wars end by treaty/victory/exhaustion-forced peace.

### Job 4 — LIFT BLOCKADE settlement term (Blockades §B8.4, door 1)
- `LIFT_BLOCKADE` joins `/f settlement`'s term list and applies to ANY
  war the leader's faction is winning (blockades are not religious-only),
  chosen BEFORE peace like every term, once per war. Optional indemnity
  (`/f settlement LIFT_BLOCKADE [amount]`, default
  `war.lift-blockade-default-indemnity: 0`) transfers loser treasury →
  winner treasury; an unaffordable indemnity refuses the term.
- Lift rides `hook/BlockadesHook`. DOCUMENTED CONTRACT for deploy-time
  verification: Blockades 1.0.0 exposes NO lift-by-war API (public
  surface is reads only), so the hook probes for
  `liftBlockadesForWar(String warId, String blockaderUuid, double)` /
  `liftForWar(...)` on the Blockades plugin or its manager — warId is
  the Factions pair key, the same key Blockades' FactionsHook derives.
  Until Blockades grows it, the term records + emits the
  `lift_blockade` FactionEvent/Gazette line, the indemnity moves at
  settlement, and the blockades stand down under Blockades' own
  war-ended closure when the peace lands. GUI parity: Diplomacy →
  relation panel gains a "Settlement: LIFT BLOCKADE" confirm button
  while at war (no-indemnity form; the amount form is the command).

### Job 5 — Diplomacy FORM choice (Letters §L14)
- When ArgutusLetters is present, the relation panel's Declare War /
  Declare RELIGIOUS War buttons route through a FORM panel: INSTANT
  (the historical confirm + declaration, byte-identical; §L7.6 stigma
  named on it) or BY LETTER (channel picker: NPC_COURIER,
  PLAYER_CARRIER, CONTRACT_COURIER, DIPLOMATIC_POUCH — the pouch
  carries the R61 warning: guaranteed delivery earns ZERO §L7
  bonuses). Without Letters, the LETTER option does not render and
  the panel is exactly as before.
- Text parity (§L14's own syntax): `/f war <target> [religious]
  [territorial] letter [CHANNEL]` — instant syntax untouched. LETTER
  hands the act to Letters' dispatch surface (`hook/LettersHook` →
  manager `createDraft` Tier 2 DECLARATION + `dispatch`); NO instant
  declaration and no instant religious charge — the war opens through
  the letter's delivery. Vote governments thread the form through the
  WAR vote (`pendingLetterWars`, consumed in `executeVote`); a failed
  dispatch after a passed vote declares nothing and says why.
- Pure `logic/DiplomacyForm` (form/channel parsing, R61 predicate)
  is unit-tested.

## Changelog — 1.6.2 / 1.6.2-hybrid1 (audit sweep, 2026-11-28)

Audit-fix pass over ArgutusFactions (audit: ~/workspace/argutus-audit-2026-11-28.md). No locked numbers or government mechanics changed; the by-design faucets (runWeeklyTax credit exceeding withdrawals incl. Monarchy mintBonus and Ethnostate +10%, runOligarchyWeek treasury interest) are deliberate and untouched.

- **HIGH-1 (hooks):** SkillsHook, FaithHook, NpcsHook (both latches: board + citizens), CrownHook, BlockadesHook, LettersHook and BlueMapHook converted to the proven ArgutusNPCs 1.4.2 discipline via a new shared `hook/HookResolution` classifier: transients (target absent / not yet enabled / manager null) NEVER latch and retry on next call; partial success never latches the missing remainder (SkillsHook skills/essentials halves resolve independently); FaithHook/LettersHook resolve their method sets all-or-nothing into locals before committing; only genuine reflective signature failures against an ENABLED target hard-cache, logged with a distinguishing "GENUINE failure" line. BlueMapHook's already-SAFE API-not-ready retry branch keeps its exact behaviour.
- **MED-16:** RacesHook — plugin-absent / not-enabled are transient (no latch); `resolved` is set only after the `getRace` lookup succeeds; a lookup throw against an enabled Races is the genuine-failure path (manager nulled, distinctly logged).
- **HIGH-4 (sibling):** every published Phase-10 API entry point in ArgutusFactions (registerDiscovery, setCharterActive, releaseClaimVeto, activeClaimVeto, registerWarDeclarationVeto, unregisterWarDeclarationVeto, warDeclarationVetoReason, traditionIdsOf, traditionsVisibleTo, recordTraditionProgress) now null-guards `manager` and degrades to 0/false/empty/no-op, matching ArgutusArtifacts/ArgutusJustice.
- **LOW-5:** LettersHook.declarationBonus() now resolves lazily inside the accessor (HIGH-1 discipline) instead of reading an unresolved lettersPlugin field.
- **LOW-8 (mitigation):** runWeeklyTax now saves after EACH faction's processing (incl. the Feudal branch), so a crash mid-run can only skew the faction in flight, not every faction processed before it. All other Vault legs were verified to already save promptly (see build report).
- **MED-8:** FactionStore.save() is atomic — temp file in the same directory + ATOMIC_MOVE rename (with a non-atomic fallback). Daily stamps still persist in the same store file, unchanged.
- **LOW-13:** the stale pre-hook 1.0.0 tree `plugin/` quarantined (renamed, README inside) — never build or push from it. NOTE: the GitHub sync record still lists the old `plugin/` paths from the previous snapshot; flagged for the record owner, not changed unilaterally.
- Tests: new AuditSweep162Test (HookResolution classification + source-wiring guards). Full suites green on both variants.

## Note — 2026-11-28: distance-law follow-on checked, NO spacing rule exists on the Factions side (no code change)

Tyler's distance-law ruling (2026-11-28 20:32 EST: "Allow cities to be whatever distance apart" — distance never blocks founding; ownership does) was closed out on the NPCs side by NPCs 1.5.7, which named ONE follow-on: expansion target picking (`nextExpansionLocation`) — if a spacing rule lived on the Factions side, it was Factions' to remove. It was inspected end to end on 2026-11-28 (both trees; `FactionManager.java` is identical across variants). Verdict: **no minimum-distance, separation, or buffer rule exists anywhere in ArgutusFactions. The ruling is already satisfied; nothing was removed and no version was bumped.**

Evidence — what actually governs founding and expansion targets instead:

- **`nextExpansionLocation` is not Factions code.** It lives in ArgutusNPCs' `hook/FactionsHook.java` (:312, both NPCs trees) and reflectively reads Factions' `claimOwner` map + the faction's claim set. It returns the first cardinally-adjacent chunk absent from `claimOwner` — an UNCLAIMED chunk touching the faction's own land. Its only filters are ownership and adjacency-to-self; there is no distance term. Callers: the Director's QUEUE_CLAIM (queues for leader approval, never auto-bought) and `directorBuyClaim`, which then goes through the hook's `claimForFaction` — whose gates are ownership (`ALREADY_OWNED` / `CLAIMED_BY_OTHER`), the claim cap, and contiguity (`NOT_CONTIGUOUS`). ArgutusFactions exposes no expansion-target API of its own (the word "expansion" appears nowhere in the Factions sources).
- **Founding (`FactionManager.createFaction`, :783):** the founding home chunk is the founder's current chunk, claimed free iff `!claimOwner.containsKey(key)`. The ONLY founding gate is ownership of that one chunk. No distance from world spawn, no distance from other factions or their capitals, no buffer. Two factions may found in directly adjacent chunks. `createSystemFaction` (civil-war rebels, via PoliticsEngine) assigns the rebels' existing claims — likewise no distance logic.
- **Claiming (`FactionManager.claimChunk`, :911):** gates in order are the ClaimVeto first-refusal (a charter/discovery hold, not distance), ownership ("That chunk is already claimed."), the claim-count limit, contiguity (below), and the tiered cost. No separation from foreign claims — a claim may border an enemy's claim with zero buffer.
- **Config (both trees, identical `land:` section):** keys are claim-base / claim-per-member / tiered claim-cost / contiguity-required / map window / upkeep tiers. No distance, separation, buffer, or radius key exists anywhere in the file; the only "distance" string in the vanilla sources is an espionage GUI flavour line about recon odds, unrelated to land.
- **SPEC itself:** no occurrence of "distance", "apart", or "separation" anywhere in this document before this note.

The one proximity rule that DOES exist, named so the record is unambiguous: **`land.contiguity-required` (default true)** — a new claim must touch the faction's OWN existing claims (`claimChunk` + `isAdjacentToOwn` :891; mirrored in the NPCs hook's `claimForFaction` and in `OverclaimMath` for wartime overclaims). Contiguity is a connectivity rule about one's own territory, the structural opposite of a separation rule: it imposes no minimum distance between factions, towns, or capitals, and it is not part of expansion target picking beyond the fact that contiguous growth is what the Director queues. It was NOT touched by this follow-on; if Tyler ever wants non-contiguous claiming, that is a separate ruling against this config key, not a spacing removal.

## Changelog — 1.6.3 / 1.6.3-hybrid1 (ENCLAVES — contiguity gate removed, 2026-11-28)

Tyler's ruling (2026-11-28 20:45 EST, in direct reply to the contiguity flag in the note above): **"Enclaves allowed."** The separate ruling that note anticipated has been made: the contiguity gate on claiming is OUT. A faction may claim chunks that do NOT touch its existing claims — colonies, enclaves and exclaves anywhere on the map are legal.

Enforcement points removed (both trees; `FactionManager.java` and `PoliticsEngine.java` were identical across variants and remain so):

- **`FactionManager.claimChunk`:** the `land.contiguity-required` block ("Claims must be contiguous with your existing land.") is deleted. That read used `getBoolean("land.contiguity-required", true)` — the default-true path is deleted with it, so the key's ABSENCE can never silently re-impose the gate. A comment at the gate site records the ruling and the surviving gate order.
- **`FactionManager.isAdjacentToOwn`:** deleted — both of its callers (claimChunk, PoliticsEngine's overclaim) are gone, and a workspace-wide check found no other caller: ArgutusNPCs' hook mentions the name only in a javadoc comment and never invokes it.
- **`OverclaimMath.canOverclaim` + `PoliticsEngine.overclaim`:** the adjacency term is removed from the wartime seizure rule (the parameter is dropped; the refusal message no longer demands "a non-home enemy claim adjacent to your land"). A wartime seizure may now stand as an enclave inside enemy territory. The other overclaim conditions are unchanged: active war, target not the enemy's home chunk, enemy above 1 claim (the last claim can never be taken), overclaim cooldown ready — plus the religious-war annexation limit downstream, untouched.

Remaining claim gates, EXACTLY as before, in their original order in `claimChunk`: ClaimVeto first-refusal → ownership ("That chunk is already claimed.") → claim cap ("Claim limit reached") → tiered cost (incl. the interim-officer spend cap and the founding-free first claim). Founding (`createFaction`) is unchanged — it was already distance-free. `transferClaim` (overclaim / civil-war settlement) never had a contiguity gate and is unchanged.

**Config disposition:** `land.contiguity-required` is REMOVED from the bundled `config.yml` in both trees (a comment in the `land:` section records the removal). Live server configs that still carry the key are inert — no code reads it any more — the standard pattern from the NPCs distance-key removals.

**NPCs-side mirror — NAMED FOLLOW-ON (not touched by this build):** ArgutusNPCs' `hook/FactionsHook.claimForFaction` enforces its OWN inline copy of the adjacency rule and returns `ClaimResult.NOT_CONTIGUOUS` for a non-adjacent programmatic claim; it does not read Factions' config or call Factions' (now deleted) helper. It likewise only ever queues/buys ADJACENT targets via `nextExpansionLocation`. Until an NPCs build removes that copy, Director-bought claims (QUEUE_CLAIM approvals and `directorBuyClaim`) remain contiguity-gated even though player claiming is free. Removing it is an ArgutusNPCs change, to be dispatched separately.

**Tests:** `OverclaimMathTest` updated to the 4-argument signature — the old `mustBeAdjacentToOwnClaims` refusal test now asserts the opposite (`enclaveSeizureNeedsNoAdjacency`); every other refusal (war, home chunk, last claim, cooldown) still pinned. New `Enclaves163Test` (source-wiring guards, AuditSweep162Test pattern): claimChunk contains no contiguity config read / adjacency call / refusal string; FactionManager retains no contiguity machinery (no config read, no helper definition); the four remaining claim gates are present in claimChunk in their original order; OverclaimMath/PoliticsEngine carry no adjacency term or message; the bundled config carries no `contiguity-required` key. Full suites green on both variants (counts in the build report).
