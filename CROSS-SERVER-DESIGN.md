# Unitary Factions + Cross-Server Invasion — DESIGN ONLY (Brief 5 of 5, Wave 2)

**Status:** DESIGN ONLY — commissioned 2026-11-30, Tyler's order
"Finish it all." No code is written by this brief, and no SPEC is
edited by it. Every open question is decided here by recommendation
and named as a judgment call in §17; every call is reversible later
by Tyler's ruling. Nothing in this brief asks for a ruling before
build.

**Reserved SPEC section:** the Factions SPEC
(`~/workspace/minecraft-factions/SPEC.md`) carries **no numbered
§-sequence of its own** — its chapters are titled addenda and
changelogs (through 1.6.11), and every `§N` reference inside it
points into another plugin's SPEC (NPCs §§16–29, Companies §17/§19,
Crown §C12, Faith §F11). There is therefore no free integer in a
Factions-owned sequence to take, and taking an NPCs number (68+)
would collide with the NPCs wave that already reserves §§68–72.
**This brief reserves Factions SPEC §U1 — "Unitary Factions &
Cross-Server Invasion" — the first chapter of a new U-series in the
Factions SPEC**, to be written into the SPEC at build time, quoting
this brief. (§U1 is stated here only; the SPEC is not edited.)

**Live facts grounded at design time:** Factions **1.6.11** on both
servers (hybrid 1.21.1 and vanilla Paper 26.3). Tyler's **Argutus**
exists today as **two separate records**: vanilla — Fascist, leader
Tyler, capital town with citizens, faction treasury ≈ **1,233.64**;
hybrid — same leader, Fascist, no town, treasury **98.3**. NPCs
towns, citizens, and town treasuries are per-world by NPCs' own data
model; this brief names that seam (§3.3, §10) and does not absorb it.

**Locked numbers untouched:** claim cost tiers **25 / 40 / 50**,
war overclaim cost **100**, progressive daily upkeep bands
(1–20 × 2, 21–40 × 5, 41+ × 10, before government modifiers),
government-change cost/cooldown, and every government rule in the
SPEC stand exactly as shipped. Where this brief appears to move a
number, it is flagged as a judgment call in §17.

---

## 1. Faction law — restated, not redesigned

Tyler's ruling, designed inside, never around:

1. A faction is **ONE entity spanning both servers** — a single
   record carrying identity, roster, diplomacy (wars / alliances),
   government, and the **FACTION treasury**.
2. A member is a member on both servers. Joining on one joins on
   both; leaving / being kicked on one leaves / is kicked on both.
3. A war is the faction's war everywhere. Diplomacy is read and
   written against the one record, never against a per-server copy.
4. The **only** per-world things are the physical ones: **towns,
   claims, citizens, and TOWN treasuries** (NPCs' data).
5. There is **no sub-unit layer** — no chapters, no charter, no
   federation. Nothing in this design introduces one, and no field,
   rank, or surface may imply one.
6. The shared-dimension idea is **dropped**. It is not revived,
   referenced as a fallback, or left as a config stub.
7. **Inventories never cross.** A player who travels carries their
   person, their faction standing, and nothing in their bags by
   this design's doing. Cross-server travel itself is the player's
   own act of logging into the other server; this brief builds no
   portal, no transfer, and no inventory bridge.

## 2. The spine — "Shard-and-Refresh" (identical across all five Wave 2 briefs)

Shared state lives as **ONE FILE PER RECORD** (named by immutable
record UUID, never by name) in a shared directory both servers
bind-mount — the same mechanism as today's wallet / skills /
renown shares.

1. **Load-fresh-on-read:** no long-lived in-memory copy of a shared
   record; any read that judges money, membership, diplomacy, or
   war state loads fresh from disk.
2. **Atomic write:** temp file in the same directory + atomic
   rename.
3. **Revision-checked mutation:** each record carries `revision` +
   `writer`; mutation = read-fresh → modify → write only if the
   on-disk revision still matches, under a per-record lock (lock
   dir, stale-lock steal after a named timeout, steal logged).
   Mismatch = abort, reload, retry once, then fail honestly.
4. **Single logical owner per record:** the record names its owner
   server; structural writes only by the owner; transactional
   writes by either server under rule 3 (§4 says which, per record).
5. **No cached second copy of any shared figure anywhere** — the
   FACTION treasury especially: one figure, one record.

**Why this spine, briefly:** it is the discipline the stack already
proves with the wallet / skills / renown shares — files both
containers can see, no database to run, no network service to fail,
and a failure story a log file can tell. It trades a small read cost
on every judging read for the elimination of the entire class of
"which server's copy is true?" bugs, which is the class that loses
treasuries.

**Failure modes named for the spine generally** (faction-specific
treatment in §14): stale lock after a crash; both-claim race on a
new record; clock skew (revision counters, not timestamps, carry
correctness — timestamps are display and diagnostics only);
record loss / corruption; same-record same-second contention
serializes or retries — never both win silently.

**This spine's specific risk for factions:** war and claim actions
are latency-sensitive in a way ledger reads are not. A player
standing in a contested chunk cannot wait on a cold read that the
action does not need. The split in §3 is designed so combat never
does: **the claim INDEX stays per-server** (claims are physical,
§1.4), so block-break / container / PvP-in-claim checks resolve
from local data at local speed and never touch the shared
directory. Load-fresh is paid only where a judgment is actually
made — war state at declaration / overclaim / invasion-window
checks (small files, one read per action, not per hit or per
block), treasury at spend / deposit, membership at join / leave /
rank-gated actions. Per-hit, per-block, and per-tick paths read
**no** shared file. That is the whole latency design: fresh where
it judges, local where it ticks.

## 3. The unitary record, and the local / shared line

### 3.1 The record — `factions/<factionUuid>.yml` in the shared directory

One file per faction, named by the faction's immutable UUID —
never by name (names change; §8.4 shows why name can never be a
key). Fields:

| Field | Notes |
|---|---|
| `id` | Immutable faction UUID. The filename. Never reused after disband. |
| `revision` / `writer` | Spine rule 3. `writer` = server id (`vanilla` / `hybrid`) + plugin version of the last successful mutation. |
| `owner-server` | Spine rule 4. See §4. Values: `vanilla` / `hybrid`. |
| `name` / `description` / `title-style` / `doctrine` | Identity. Display data; uniqueness is **not** claimed for `name` (§8.4). |
| `created-at` / `created-server` | Founding facts. `created-at` is a tie-break input (§9), never a correctness input. |
| `government` (+ government state: tax rate, votes in flight, change cooldown / transition, constitution, traditions, composition status) | The one government of the one faction. A vote opened on one server is the faction's vote; its result applies on both. |
| `leader` (player UUID, nullable for Anarchist / NPC-led) / `deputy` / officer appointments | Player UUIDs, identical on both servers because the roster is one roster. |
| `members` | Map player UUID → { rank, joined-at, tenure / contribution inputs that are faction-global }. Per-server physical facts about a member (where their home is, what town they live in) are **not** here — they are NPCs / Core per-world data. |
| `treasury` | **The one FACTION treasury figure.** A single number in this record and nowhere else (spine rule 5). No per-server treasury field, no cached balance, no "last known" display copy that any code path may spend against. |
| `diplomacy` | Map other-faction UUID → relation (Ally / Truce / Neutral / Enemy), symmetric writes handled per §3.2. |
| `wars` | Map war pair-key → WarData, on the shipped convention (pair key = two faction ids sorted as strings joined by `|`; types TERRITORIAL / RELIGIOUS, scores, faithId, callOpen, appliedTerms, endedAt — all as shipped in the religious-wars addendum). War state lives in the shared record of **both** belligerents' concern; §3.2 names the write discipline. |
| `invasions` | Map operation id → invasion operation (§12). Lives on the **attacker's** record; the defender reads it load-fresh by target-faction reference (§12.2). |
| `espionage` / `coups` / `civil-war` state, Watch, alert-immunity clocks | Faction-global political state, as shipped, moved whole — these were never physical. Cooldowns and immunities are faction-wide: an action spent on one server is spent everywhere. |
| `military` | Enlistment, ranks, payroll arrears, muster state — faction-global, as shipped. Soldiers are members; their physical posting is per-world (§12.6). |
| `capital-faction-ref` | `capital-server` + `capital-town-ref` (an NPCs town id on that server), nullable. A **pointer to** physical data, not a copy of it. At most one capital for the faction. |
| `kind` | `PLAYER` / `NPC` (seeded or emergent, NPCs §25) / `REBEL` (civil-war temporary, §9.3). |
| `seed-key` | Nullable. For NPC-seeded factions only: the config seed slot that founded it (§8.5). Diagnostic and merge-evidence only — never proof by itself. |
| `link-state` | Merge / link bookkeeping (§§7–8): `UNLINKED`, `LINK-PENDING` (+ code hash, expiry, initiating server), `MERGED-INTO:<uuid>` (tombstone only, §7.3), `DECLINED-PAIR:<otherUuid>` (§8.3). |

**Absent-safe loading is mandatory:** every field above loads with
the shipped defaults when absent, exactly as WarData loads old
saves as TERRITORIAL today. A 1.6.11-era record migrated by §7
must be indistinguishable from a record born unitary.

### 3.2 Diplomacy and wars — two records, one truth, no dual-write illusion

A relation or war touches two factions' records. The spine has no
transactions across files, and this brief does not pretend
otherwise:

- The **pair-keyed war record is authoritative in the record of
  the faction whose id sorts first** in the pair key (the shipped
  `scoreA` / `scoreB` convention already keys on that sort). The
  other belligerent's record carries only a `wars-index` entry:
  pair key + pointer, **no scores, no terms, no state copy** —
  an index is not a second copy of a figure (spine rule 5 is about
  figures and state, and the index carries neither).
- Relation changes are **transactional writes on both records,
  sequenced**: write the initiator's record under rule 3, then the
  counterpart's under rule 3. If the second write fails after its
  one retry, the action reports failure honestly and a
  reconciliation pass (owner-server daily beat, §6) re-derives the
  counterpart's relation entry from the initiator's — relations
  are declared by one side and mirrored, so the initiator's entry
  is the source the mirror is repaired from. A half-written
  relation is a named failure mode (§14), never a silent state.
- War declaration, war score, and settlement terms are written
  only to the authoritative record, under rule 3, by either
  belligerent's server (transactional). Both servers read that
  record load-fresh for any war judgment.

### 3.3 What stays local — the per-server FactionStore becomes a view

The line, drawn precisely:

**Moves to the shared record (one copy, load-fresh):** identity,
roster and ranks, government and all government state, faction
treasury, diplomacy, wars, invasions (attacker's record),
espionage / coup / civil-war political state, military roster,
traditions, composition status, link state.

**Stays in the local store (per-server, physical):**

- **Claims:** chunk → faction UUID, per server, exactly as today.
  A claim is a fact about *this world's* ground. The claim index
  (`claimOwner`) is rebuilt / maintained locally and is never
  read from, or written to, the shared directory.
- **Claim-derived local caches that are recomputed, not stored
  shared:** per-server claim counts (a count of *this* server's
  claims for the faction — used for *this* server's upkeep line
  and claim-limit checks are computed as the **sum across both
  servers' local stores only at judging moments**; see §6 for
  upkeep and §14 for the honest cost), home-chunk location
  **on this server** (a faction may have a home chunk per world
  it holds land in; `/f home` goes to the home of the world the
  player is standing in — the faction-global "home" as a legal
  fact is the capital pointer, §3.1).
- **Feudal fiefs on this server** (which lord controls which
  local claim cluster — the claims are local, so the fief map
  over them is local; the lord's *rank* is shared).
- **Per-server caches of NOTHING shared.** This is a hard rule,
  stated as a test pin (T3): no field of §3.1 may be persisted
  in a local file, and no in-memory copy of a shared figure may
  outlive the action that read it. Display code may hold a value
  for the duration of one menu render / one message, and must
  re-read for the next.

**The view:** `FactionStore` per server becomes (a) a reader /
writer of shared records under the spine, presenting the same
`FactionManager` API the shipped hooks already consume, plus
(b) the owner of the local physical store above. Existing
in-plugin callers and every reflective consumer (§11) see the
same shapes; what changed is where the bytes live.

### 3.4 Towns point at the one record — the NPCs seam

Each NPCs town (per-world, NPCs' data, unchanged) carries a
`factionId`. From §U1 that id is the **unitary faction UUID** —
the same id on both servers for the same faction. A town's
treasury stays the town's, in NPCs' store, on its own server.
NPCs' town → faction reads (government, treasury standing where
NPCs lawfully reads it, diplomacy) resolve through the Factions
hook against the shared record, load-fresh wherever NPCs judges
money or war. **This brief does not move, copy, or redesign any
town, citizen, or town-treasury data.** The seam is: NPCs keeps
its records; the id they point at now denotes one faction
instead of a per-server one.

## 4. Ownership — who may write what

**Owner server (structural writes):** the server holding the
faction's **capital town** (the `capital-server` of §3.1). If
the faction holds no capital town, the owner is the **server
where the faction was created** (`created-server`), until it
acquires a capital. If a capital moves worlds (a town on the
other server is designated capital), ownership transfers at
that designation — a structural write performed by the *new*
owner after the transfer is recorded, with the transfer itself
written by the old owner under rule 3 (the one structural write
the old owner performs *about* ownership).

Structural writes (owner only): founding / disband, government
change execution, capital designation, ownership transfer,
merge execution (§7), record-schema migration, reconciliation
repairs (§3.2, §6).

**Transactional writes (either server, spine rule 3):** treasury
deposit / spend, tax collection posting, join / leave / kick /
rank change, relation proposals and accepts, war declaration /
score / settlement, espionage actions, invasion declaration and
operation state transitions (§12), votes (cast and close),
military enlist / discharge / payroll posting, daily-beat
postings by the server §6 assigns.

**Why capital-holds-ownership:** the capital is where the
faction's physical life is densest and where its Director (§10)
and daily beats already run; putting structural authority there
means the server most likely to be awake for the faction is the
one that may restructure it, and the rule is checkable from the
record itself with no external registry.

## 5. Reads under load-fresh — the judging-read list

To keep §2's latency promise auditable, the judging reads are
enumerated. Each loads the shared record fresh, at most once per
action, and caches nothing past the action:

- Treasury balance for any spend, withdraw, fee, bond, or cost
  gate (claim cost fallback order — treasury first, then the
  player's balance — is unchanged shipped law).
- Membership / rank for any rank-gated action, join / leave,
  tax assessment, dividend eligibility, coup support counting.
- Diplomacy / war state for war declaration, overclaim,
  invasion declaration and window checks, PvP-in-enemy-land
  judgments that depend on war (as opposed to claim ownership,
  which is local).
- Government (buffs, tax model, war authorization path) at the
  moment an action is authorized — a government change executed
  on the other server is in force for the next action here,
  with no reload command and no restart.

Non-judging display reads (`/f info`, lists, maps) also load
fresh — they are cheap and the alternative is a stale display
that players will screenshot as evidence — but they are not
correctness-critical and may batch one read per panel render.

## 6. Daily beats — once, not twice, from the one treasury

Beats that touch faction state, and who runs them:

| Beat | Runner | Rule |
|---|---|---|
| Daily land upkeep | **Owner server only**, once per faction per day | Sums claim counts from **both** servers' local stores (reads the other server's exported per-faction claim-count file — a physical count, not a shared figure; §14 names its staleness bound), applies the shipped progressive bands + government modifiers **to the combined total as one sprawl figure** (an empire's chunks bleed at empire rates wherever they stand — splitting the bands per server would halve the price of sprawl, a locked-number change this brief does not make), charges the **one treasury** under rule 3. |
| Weekly tax collection (Sundays 04:00 ET) | **Owner server only** | Assesses members once (one roster), using member balance snapshots from both servers' economies as shipped (average-balance law unchanged). A member taxed on one server is not taxed again on the other — there is one collection, because there is one roster and one treasury to receive it. |
| Wars lapse check (7 inactive days) | Owner server | Reads the authoritative war record (§3.2); activity (kills / contests) is recorded transactionally by whichever server saw it. |
| Director decision passes for the faction | Per-world for physical acts; faction-global acts by owner only | §10. |
| Reconciliation (§3.2 mirrors, §8 declined-pair display, tombstone cleanup) | Owner server | Idempotent; safe to run any number of times. |

**The both-servers-up double-run guard:** every beat writes a
**beat stamp** into the faction record under rule 3 before it
posts any money: `beats.<beat-name> = <yyyy-MM-dd>` (tax:
`<yyyy-Www>`). A beat instance that loads the record and finds
today's stamp already present **stands down silently** (logged
at debug). The stamp is claimed by revision-checked mutation,
so two servers racing the same beat serialize on the spine:
one wins the revision, the other reloads, sees the stamp, and
stands down. A crash after stamping but before posting is the
honest residue: the beat is marked run and the money did not
move — §14 names this, and the owner's reconciliation pass
re-posts a stamped-but-unposted upkeep line from the beat log
(the beat writes its intended postings to its own per-server
log *before* stamping; reconciliation compares log to treasury
history). No beat may ever post twice; a missed posting is
recoverable, a double posting is a mint.

**Upkeep grace / claim-drop** follows shipped law (warning,
24h grace, 12h Anarchist, oldest claims drop first) with one
physical clarification: drops happen **on the server whose
claims are oldest**, executed by that server when the owner
server's upkeep result (read load-fresh from the record's
upkeep status) says the grace has expired. The owner judges
the money; each server drops its own physical claims.

## 7. The merge — (a) folding two records into the one faction

### 7.1 Tyler's Argutus — the worked case, decided

- **Surviving UUID: the vanilla record's.** It holds the
  capital town and the citizens; the hybrid record holds
  neither. (Judgment call JC-1.)
- **Treasuries SUM into the one record:** 1,233.64 + 98.3 =
  **1,331.94** at merge time (the live figures at execution
  govern, not these design-time figures). Summing is the only
  honest fold: both treasuries are the same faction's money,
  earned under the same name by the same leader; nothing is
  taxed, capped, or skimmed by the merge. (JC-2.)
- **Government / leader:** both records agree — Fascist,
  leader Tyler — so no conflict rule fires (§9 exists for the
  general case).
- **Roster:** union of both member maps; where a player
  appears in both, the entry with the **higher rank** survives,
  and `joined-at` keeps the **earlier** date (tenure is a
  faction-global fact and the longer service is the truth).
  (JC-3.)
- **Physical holdings on hybrid:** any hybrid claims re-key
  to the surviving faction UUID in the hybrid local store
  (claims are local rows naming a faction id; re-keying is a
  local rewrite, no claim moves, no chunk changes hands in
  the world). Hybrid has no town, so no NPCs record is
  touched. If a future merge pair *does* have towns on both
  servers, both towns keep existing, per-world, and both
  towns' `factionId` re-point to the surviving UUID (§3.4);
  the capital is the surviving record's capital (§9).
- **Diplomacy / wars:** union; where both records hold a
  relation to the same third faction and they disagree, the
  **surviving record's relation stands** and the disagreement
  is written to the merge report (§7.3) — diplomacy is not
  averaged. Wars: a war either record is fighting becomes the
  one faction's war; if both records are somehow at war with
  the same enemy, the war records merge by the shipped
  pair-key convention, scores **sum**, types union. (JC-4.)
- **The hybrid record retires** per §7.3.

### 7.2 The general merge procedure — any proven-same pair

Run **once, offline, both servers stopped, backups first.**
This is an operator procedure executed by tooling the build
provides (`/f admin merge` in its offline / RCON form plus a
merge-report file), never a live in-game act:

1. **Stop both servers.** Verify stopped (process check, not
   assumption).
2. **Back up everything the merge can touch:** both local
   FactionStores, the shared directory (once it exists), and
   the NPCs stores on both servers (for `factionId` re-points).
   Backups are named with the merge timestamp and the pair of
   UUIDs; the merge refuses to start without a completed
   backup step in its own checklist.
3. **Prove sameness** (§8): the pair must carry a completed
   link proof, or be entered by an admin under the same proof
   standard — string-name equality alone is **never**
   sufficient input to this procedure (§8.1).
4. **Pick the survivor** by §9's tie-break order.
5. **Fold** per §7.1's rules generalized: treasuries sum;
   roster unions (higher rank, earlier join); government is
   the survivor's (§9); diplomacy unions with survivor-wins
   conflicts logged; wars merge by pair key; shared-state
   cooldowns / immunities take the **later** expiry (a merge
   never shortens a protection or a penalty); per-faction
   counters that are sums in truth (lifetime tax collected,
   etc.) sum.
6. **Re-key physical references:** the retiring faction's
   claims on its home server re-key to the survivor UUID;
   towns on either server pointing at the retiring UUID
   re-point; company tenancy, Crown, Justice, and Faith
   references resolve by faction UUID through their hooks —
   the build's merge tooling emits a **reference sweep list**
   (every store known to hold a faction id) and the operator
   confirms each was swept or holds no retiring id.
7. **Write the survivor** as a fresh shared record (revision
   starts at the sum of both revisions + 1, `writer` =
   `merge`), write the tombstone (§7.3), run reconciliation.
8. **Start the owner server first**, verify the faction loads,
   treasury reads the summed figure, roster and wars read
   whole; then start the other server and verify the same
   reads there. Only then is the merge declared done, in the
   merge report.

### 7.3 Retirement and the merge report

The retiring record is **not deleted**. It is replaced in its
local store (and, post-migration, in the shared directory) by
a **tombstone**: `{ id, link-state: MERGED-INTO:<survivorUuid>,
merged-at, merge-report-ref }` and nothing else — no treasury
figure, no roster (a tombstone carrying a copy of the money
would violate spine rule 5 the moment anyone read it as a
balance). Tombstones are kept indefinitely (they are tiny and
they are the audit trail); any read of a tombstoned id follows
the pointer or reports "merged into <name>", never resurrects
the record. Every merge writes a **merge report** (operator
file, one per merge): pair, survivor, tie-break step that
decided it, treasury figures before and after, roster conflicts
resolved, diplomacy conflicts logged, physical re-keys counted,
reference sweep results. The report is the merge's proof; an
unreported merge did not happen.

## 8. Name collisions and identity proof — (b)

### 8.1 The rule

Two unrelated factions sharing a name across the servers must
**not** be force-merged by string match. Name equality is not
evidence. Name equality **plus** same leader is a *candidate*,
not a conclusion: a leader can deliberately run two different
factions on two servers (a Fascist Argutus on vanilla and an
unrelated experiment of the same name on hybrid is a legitimate
way to play), and the design may not confiscate that choice.

**Same leader player UUID on both records is NECESSARY for a
player-faction merge. It is NOT sufficient.** (JC-5.)

### 8.2 The proof — a one-time link code, confirmed by the leader on the other server

The concrete mechanism (chosen over a passive login prompt —
§8.6):

1. **Initiate:** the leader (and only the leader — the player
   UUID both records name) stands on **Server A**, where their
   faction exists, and runs the link action. The system checks:
   a faction record exists on Server B with the **same name**
   (case-insensitive display match — the *only* place name is
   ever compared, and only to find the candidate) **and the
   same leader UUID**. If either fails, there is nothing to
   link and the action says so plainly.
2. **Code issued:** Server A generates a **one-time link code**
   — 8 characters, unambiguous alphabet (no 0/O/1/I), shown
   **only** to the leader, on Server A only. The initiating
   record enters `LINK-PENDING` carrying a **hash** of the code
   (never the code), the candidate's UUID, the initiating
   server, and an expiry (§8.3). The code itself is stored
   nowhere.
3. **Confirm:** the leader logs into **Server B**, where the
   candidate faction is theirs, and enters the code through
   the link-confirm surface (§8.4). Server B hashes the entry
   and checks it against the pending record (load-fresh from
   the shared directory — post-migration the pending state is
   itself a shared record write; pre-migration bootstrap is
   §14's named gap, handled by running the initial Argutus
   merge under §7.2's offline procedure with the code exchanged
   by the operator, i.e. Tyler, out of game).
4. **Proven:** on a hash match, the pair is *proven same* and
   becomes eligible for §7.2's merge. The proof is recorded on
   both records (`link-state: PROVEN:<otherUuid>`, timestamp,
   method `LINK-CODE`). Eligibility is not execution: the
   merge itself still runs offline under §7.2. (For pairs that
   arise *after* the unitary migration — a genuinely new
   duplicate created by the same leader on the other server —
   the same proof applies, and the merge likewise runs at the
   next offline window; until merged, the two records are two
   factions that happen to share a leader and a name, and
   §8.4's display rule applies to them.)
5. **Wrong code:** three failed entries void the pending link
   (hash and state cleared, event logged on both records).
   A voided link may be re-initiated immediately by the
   leader on Server A — the penalty is the void, not a
   lockout — but each initiation is logged, so code-fishing
   by anyone who is not the leader is visible in the log and
   impossible in fact (only the leader's session can initiate
   or confirm; the code is shown to no one else).

**Why a code, not account identity alone:** both servers share
the player's Minecraft UUID already — that is what makes
same-leader *necessary* checkable at all. The code adds the
one thing UUID equality cannot: a deliberate, present act by
that leader, on the second server, saying *these two are one*.
Intent is the missing evidence; the code is intent, carried
by hand across the exact gap (two servers, one person) that
defines the problem.

### 8.3 Expiry and refusal

- **Expiry: 24 hours** from initiation (`link.code-expiry-hours:
  24`). An expired pending link clears itself on next read;
  re-initiation is always available to the leader. 24h covers
  "I play hybrid on weekends" without leaving a live credential
  lying around indefinitely. (JC-6.)
- **Refusal path:** the leader on Server B may **decline**
  instead of entering a code — an explicit decline surface
  appears while a link is pending against their faction
  (§8.4). Declining writes `DECLINED-PAIR:<otherUuid>` on both
  records. **A declined pair stays separate forever unless
  re-initiated by the leader from the beginning** — and
  re-initiation after a decline requires the leader to clear
  the declined marker as a separate, explicit act first (the
  link surface shows "you declined this link on <date>" with a
  "reconsider" action), so a decline cannot be worn down by
  repeated prompts. No prompt is ever shown again for a
  declined pair unbidden. (JC-7.)

### 8.4 Surfaces — GUI + text parity, and the name-display problem

House interface law applies from birth: every surface below
exists in both legs, over one manager path, with identical
refusal sentences.

- **Initiate:** Factions hub → Diplomacy / faction panel gains
  a **"Link across servers"** entry (visible only to a leader
  whose name+leader candidate exists) ↔ `/f link` — shows
  the candidate (name, government, member count, treasury —
  read load-fresh; seeing your own other faction's standing
  is the point) and, on confirm, the code, large, with its
  expiry. Text leg prints the same code and the same words.
- **Confirm / decline:** on Server B, the leader's hub shows a
  pending-link banner entry while a link pends ↔
  `/f link enter <code>` and `/f link decline`. The confirm
  screen states, in both legs, exactly what proving means:
  *"These two factions will become ONE faction: one roster,
  one treasury (summed), one government (<survivor's, by the
  merge rule>), wars and diplomacy combined. Physical things
  — claims, towns, citizens — stay where they stand. This is
  done offline by an operator with backups; nothing changes
  until then."* No code entry without that disclosure shown.
- **Status:** `/f link status` + hub line: unlinked / pending
  (expiry) / proven (awaiting merge) / declined (date).

**The name-display problem, decided:** if a pair is declined
(or never linked), **both factions keep the name.** Name was
never a unique key — records are UUIDs — and forcing a rename
on the later record would punish a legitimate second faction
for an accident of naming, and would *still* not create
uniqueness (a third server, a disbanded-and-refounded name).
Instead, **display disambiguates**: in any cross-server list,
picker, diplomacy panel, or Bridge post where two live
factions share a display name, each is suffixed with its
**home-server tag** — `Argutus [vanilla]` / `Argutus [hybrid]`
— where home server = owner server (§4). On a single server's
ordinary surfaces (chat prefix, `/f info` for the local
faction) no tag shows: locally there is no ambiguity worth
taxing every message for. After a merge there is one faction
and the tag disappears everywhere. (JC-8.)

### 8.5 NPC / seeded factions — no leader to confirm, so a different standard

Phase 9 seeding (NPCs SPEC §25) is **config-defined starting
settlements**: `npc-faction.seed-count` (default 2), governments
from `npc-faction.seed-governments`, and a capital **searched**
on unclaimed land at a minimum distance from player homes and
other capitals, with founding population placed at the found
site. That search depends on each world's terrain, claims, and
player homes. **The seeding is therefore NOT deterministic-
identical across the two servers** — the same config produces
factions with the same *slot* identity (seed #1, seed #2) but
different ground, different neighbours, and potentially
different emergent histories from the first day. There is no
generation-seed identity to match on; the fact decides the
question the brief posed.

**Rule: seeded NPC factions do NOT auto-merge, ever.** Each
server's seeded factions are their own unitary records from
migration onward (each is one record in the shared directory,
owned by its server, with its `seed-key` recorded for
diagnostics). Two seeded factions sharing a name and a seed
slot across servers are two factions that share a name —
§8.4's display tag applies to them exactly as to declined
player pairs. An operator may merge a seeded pair only
through §7.2 with the proof standard replaced by an explicit
admin attestation recorded in the merge report (there is no
leader to run §8.2; the attestation names the operator and
the reason). Emergent NPC factions (migrant-pool / CEO
foundings, §25) are ordinary records with no seed-key; they
never merge across servers except by the same admin
attestation, and the expectation stated plainly is: **never
in v1.** NPC faction diplomacy and treasuries are unitary
*per faction record* like everyone else's — a seeded faction
on hybrid and its namesake on vanilla are simply different
factions, and may even, in law, war with each other. (JC-9.)

### 8.6 Rejected alternative — the passive login prompt

A confirm prompt shown when the leader logs into Server B
while a same-leader same-name record exists was considered
and rejected as the *primary* mechanism: it prompts without
the leader having chosen to start anything, it recurs at
every login until answered (decline-suppression then has to
be built anyway), and a misclicked "yes" on a login prompt is
a weaker proof of intent than carrying a code across servers
by hand. The code flow's initiation is itself the intent
signal. The login prompt survives only as a *pointer*: if a
link is already pending (initiated by the leader), the
Server B login notice may say "a cross-server link you
started is waiting — `/f link`" — it carries no confirm
action of its own.

## 9. Government / leader conflict — (c)

When two records are proven same and disagree:

1. **Government: the surviving record's government stands.**
   The survivor is picked by this tie-break order, first
   decisive step wins:
   1. **Holds a capital town** (a faction with a capital has
      a physical seat of government; the other is a camp
      claiming the same name);
   2. **Holds more members** (roster size at merge time);
   3. **Older `created-at`** (the original founding outranks
      the later echo).
   (JC-10.) Tyler's Argutus resolves at step 1: vanilla
   survives, Fascist stands — which is also what both records
   already say, so no government changes hands in the worked
   case.
2. **Doctrines, title style, tax rate, constitution,
   traditions:** the survivor's, whole. The retiring record's
   flavor and law are recorded in the merge report and are
   otherwise gone — a faction has one government, and a merge
   is not a coalition negotiation. Cooldowns: the survivor's
   government-change cooldown stands; if the retiring record
   was mid-transition (buffs off), that transition **dies
   with the record** — the merged faction is not punished for
   a government it no longer has. (JC-11.)
3. **Leader: the confirming player, by construction.** The
   §8.2 proof can only be completed by the player UUID both
   records name as leader, so a proven pair cannot disagree
   about who the leader *is* in the player sense. What can
   disagree is the leadership *structure* around them —
   deputy, officers, a Regency / Director-regent state on an
   NPC-graduated faction (§25.5), a Republic president whose
   term is running. Rule: **the survivor's structure stands**;
   the retiring record's deputy / officers join the roster at
   their member rank unless the survivor already seats them
   (no duplicate offices, no office created by merge). A
   running vote on the retiring record **voids** (its
   electorate just changed out from under it); a running vote
   on the survivor continues, with the merged roster voting
   from the merge onward if its window is still open.
   (JC-12.)
4. **After the merge**, a government change is one act on the
   one record under the existing government-change rules —
   cost 500 from the one treasury, 7-day cooldown, 24h
   transition, authorization by the (one) current government —
   initiated on either server, effective on both at execution.
   There is no per-server government change because there is
   no per-server government.

**Civil-war / rebel records** (`kind: REBEL`) never merge
under §7.2: a rebel faction is a temporary legal state of a
war already in progress on one server, and its settlement is
the civil-war peace, not a link code. If a civil war is live
on either record of a candidate pair, the merge is **blocked**
until the war settles — merging mid-civil-war would import a
second front into a settled legal shape. (JC-13.)

## 10. The Director under unitary factions — the seam, flagged not designed

Phase 9's Director (NPCs §25) acts per-world on physical
things — plots, claims queues, citizens, projects, stores —
and those acts stay per-world, on NPCs' side of the seam,
**unchanged by this brief**. What §U1 changes underneath it:

- The faction a Director serves is now one record. Its
  **diplomacy and treasury judgments are unitary**: a Director
  deciding whether the faction can afford a project, or
  whether a neighbour is an enemy, reads the one treasury /
  the one diplomacy, load-fresh (§5).
- **Two Directors, one faction:** a unitary faction with
  towns on both servers has a Director instance per server
  (NPCs runs per server). Physical acts do not collide (each
  works its own world's towns). **Faction-global acts must
  not double-fire:** anything the Director would do *as the
  faction* rather than *to a town* — treasury spends above
  NPCs' own caps, diplomacy proposals, mandate escalations —
  is gated by the §6 beat-stamp discipline (claim the act in
  the record under rule 3, or stand down). The detailed
  Director-side protocol is **NPCs' half of this seam and is
  NOT designed here**; this brief's binding contribution is
  the rule it must satisfy: *no faction-global Director act
  executes unless it was claimed in the shared record first.*
- NPC factions' standing limits hold verbatim under unitary
  law: **no Director-initiated offensive war or espionage
  against player factions** (§25, the Military addendum's
  NEVER list), on either server, regardless of which server's
  Director instance is deciding. §12.7 extends the same line
  to invasions.
- A graduated NPC faction (§25.4) is a player faction with a
  unitary record like any other; graduation on one server
  graduates the faction (its record), while its towns on the
  other server — if any ever exist — remain that server's
  Director's physical charge until a player leader directs
  otherwise. Flagged as a seam for the NPCs brief; no rule
  invented here beyond the record being one.

## 11. Seams per plugin — the reflective consumers keep resolving

Factions' hooks are consumed **reflectively** by Companies,
Crown, Justice, and NPCs. The unitary record must keep those
seams resolving — same hook class names, same method names,
same signatures, same return shapes. What changes is only
where the data comes from (§3.3's view). Per plugin:

- **Companies** (tenancy reads — a company's home faction,
  faction standing for tenancy / contract gates): reads resolve
  against the shared record. A company is per-world physical
  (its premises, its town); its faction reference is a unitary
  UUID exactly like a town's (§3.4). A faction treasury read
  by Companies judges money → load-fresh (§5). **No Companies
  signature changes; no company record moves.**
- **Crown** (charter / diplomacy reads — who leads, who is
  allied / at war, government for charter law): all unitary
  facts by §3.1, read through the existing hook. A Crown act
  that judges diplomacy on hybrid judges the same war a Crown
  act judges on vanilla, because there is one war.
- **Justice** (faction standing, war state, membership for
  jurisdiction / bounty / exile reads): same — existing reads,
  unitary answers. A bounty or exile grounded in membership
  is grounded in the one roster.
- **NPCs** (town → faction reads): §3.4 and §10. NPCs' hook
  surface (`createSystemFaction`, `claimForFaction`, faction
  info reads) keeps resolving; `createSystemFaction` post-
  migration creates a **shared record** owned by the creating
  server.
- **Faith** (religious-war reads — Factions war state, faction
  leader / government for rite gates, e.g. the vampire-church
  leader gate): reads the unitary record; a faction led by a
  vampire is led by a vampire on both servers, and its
  churches' standing follows on both — that is §1's law
  arriving through an existing seam, not a new Faith rule.
- **Core / Races** (membership-derived reads — homeland /
  composition inputs, job / XP faction bonuses "in own land"):
  "own land" is **this server's** claims of the unitary
  faction (physical, local); membership is the one roster.
  Composition status is computed from the one roster (§3.1)
  at the weekly beat (§6) — a faction is an Ethnostate or it
  is not; it is not an Ethnostate on vanilla and a Melting
  Pot on hybrid.

**Version discipline for seams:** every addition in §16 is
additive or internal. Any reflective consumer built against
1.6.11 resolves against 1.6.12 exactly as the house's optional-
seam pattern requires: absence of a *new* method degrades the
new feature, never the consumer.

## 12. Invasion — (d) cross-server war operations

### 12.1 What an invasion is

War is already faction-global (§1.3): if Argutus is at war
with X, it is at war with X on both servers, and ordinary war
machinery (PvP in enemy land, war score, settlement terms)
already applies wherever the two factions both hold ground.

An **invasion** is narrower and physical: an **operation
inside a war**, in which the invading faction's members travel
— their persons, not their inventories (§1.7) — to the
**other server** to raid the enemy's physical holdings **there**:
claims, a named town, a claim cluster that the invader may
hold little or no land near. Invasion exists because the
unitary model creates a target shape ordinary war cannot
reach: your enemy's capital is in a world where you have no
army. The operation is the army, visiting.

An invasion is **not** a war declaration, carries no separate
diplomacy, and cannot exist outside a live war (TERRITORIAL
type present — religious wars do not annex land under shipped
law, and §12.5 keeps invasion inside that limit).

### 12.2 Declaration — a scheduled operation against a named target

- **Who:** whoever the invader's government authorizes to
  declare war may declare an invasion operation (same
  authorization path — leader decree, vote, council — no new
  authority invented). The vote, where one is required, is a
  vote on the one record; members vote from either server.
- **What is declared:** attacker faction, defender faction,
  **target server**, and a **named target**: a town (by NPCs
  town id) or a claim cluster (by anchor chunk + radius in
  chunks, `invasion.target-radius-chunks: 3`). The operation
  record (§3.1 `invasions`) is written transactionally to the
  **attacker's** record; the defender's server reads it
  load-fresh by scanning the attacker's record when a member
  of the defender faction logs in / on window events — the
  defender carries no copy (spine rule 5; the operation's
  state is a fact about the attacker's war, mirrored nowhere).
- **Notice (declaration delay): `invasion.notice-hours: 24`.**
  The window cannot open until 24 hours after declaration.
  The defender faction is notified at declaration — faction
  chat on both servers, login notice for its officers, and a
  Bridge post (war-events channel, as for war declarations) —
  naming the target, the target server, and the window. There
  is no secret invasion; surprise is not a mechanic this
  design sells. (JC-14.)
- **Bond:** at declaration the attacker posts a **bond of 500**
  from the faction treasury (`invasion.bond: 500`), held in
  the operation record (a reserved figure *inside* the one
  treasury accounting — the treasury's spendable balance is
  reduced by the reservation in the same rule-3 mutation; no
  second account exists). Insufficient treasury = declaration
  denied, as with religious-war costs. §12.5 spends the bond.
  (JC-15.)
- **Window: `invasion.window-hours: 4`.** One continuous
  4-hour window, opening at the attacker-chosen start time
  (chosen at declaration, ≥ notice, ≤ 7 days out —
  `invasion.schedule-max-days: 7`), during which the rails
  of §12.3 can be live on the target server. (JC-16.)

### 12.3 The defender-presence rule — NO OFFLINE RAIDING (hard law)

Invasion rails — **overclaim against the target and any
invasion loot gate (§12.5)** — are live only while **both**:

1. the operation's window is open, **and**
2. **defenders are present**: at least
   **`invasion.defenders-required: 2`** members of the
   defending faction of rank **Member or above** are **online
   on the target server**. (Recruits do not count: a faction
   must be defended by its sworn members, and a recruit
   logging in must not be the tripwire that exposes the town.
   Officers are not required — requiring named ranks above
   Member would let one officer's schedule veto all war.)
   (JC-17.)

- **Checked at window open and continuously:** presence is
  re-evaluated on every join / quit on the target server and
  on a 60-second heartbeat (`invasion.presence-check-seconds:
  60`) for the window's duration. Rails flip with presence,
  announced to both factions' online members on the target
  server on every flip ("The invasion rails are LIVE — <N>
  defenders stand on <server>" / "The invasion rails have
  CLOSED — the defenders have left the field").
- **Mid-window log-off — grace, then rails close:** when
  presence drops below the requirement, a **grace of
  `invasion.presence-grace-minutes: 15`** runs. Rails stay
  live during grace (a defender relogging, a crash, a router
  blink must not end a battle). If presence is restored,
  grace cancels silently. If grace expires, **rails close**:
  overclaim and loot gates shut mid-window; PvP remains
  ordinary war PvP (the war is still real — players may fight
  — but nothing can be *taken*). The window clock keeps
  running; rails re-open if presence returns before the
  window ends. An overclaim already completed while rails
  were live **stands** — presence governs acts, it does not
  retroactively void them. (JC-18.)
- **Presence is presence on the target server only.**
  Defenders online on the *other* server do not count — they
  are not there to defend, and counting them would let a
  faction "defend" a town it cannot reach. The notice (§12.2)
  names the target server precisely so defenders know where
  to muster. Travel is their act; the design's job is to tell
  them where and when, 24 hours ahead.
- **Attacker presence is not gated.** If no invader shows up,
  the window passes, the operation lapses (§12.5), and the
  bond is spent — an invasion nobody rides to is a forfeited
  threat, priced as one.

### 12.4 What the rails are, while live

While rails are live, and only then, on the target server,
inside the named target (town bounds or cluster radius):

- **Overclaim** runs on the **existing** machinery verbatim:
  `OverclaimMath` / `PoliticsEngine.overclaim`, cost **100**
  per chunk from the invader's treasury (the one treasury),
  target not the enemy's home chunk, enemy keeps at least 1
  claim, overclaim cooldown as shipped, religious-annexation
  limit as shipped. The invasion adds exactly one gate in
  front of that machinery — *window open ∧ presence ∧ inside
  target* — and changes no number inside it.
- **PvP and war score** run as ordinary war everywhere on the
  target server during the war (not only in-window): kills
  score as shipped. In-window kills **inside the target**
  score double (`invasion.target-kill-score-multiplier: 2`) —
  the one scoring invention, flagged: it exists so the
  operation, not ambient skirmishing, decides the war's
  ledger while it runs. (JC-19.)
- **Nothing else opens.** Containers, doors, and block
  protection outside overclaim follow shipped war rules
  exactly. Invasion grants no griefing surface the war did
  not already grant; it grants *reach* (the other server) and
  *timing* (the window), under a presence lock.

### 12.5 Winning, losing, and what it costs

An operation **ends** when its window closes. It is scored
on facts, not vibes:

- **Winning (attacker):** the attacker overclaimed at least
  one chunk of the target during live rails, **or** holds a
  war-score lead *from this operation's in-window scoring*
  at window close. Winning's spoils are exactly what was
  taken: **overclaimed chunks stay claimed** (they are now
  the attacker's claims on that server — an enclave in enemy
  country, legal since the enclaves changelog), loot is
  whatever shipped war rules already dropped, and **tribute
  is not invented**: if the wider war later settles, its
  existing settlement terms (reparations etc.) apply as
  shipped. The **bond returns** to the attacker's spendable
  treasury at window close. (JC-20.)
- **Losing (attacker):** no chunk taken and no in-window
  score lead — including the no-show case. The **bond is
  forfeit: 500 transfers from the attacker's treasury to the
  defender's treasury** (one rule-3 mutation per record,
  sequenced as §3.2; the operation record carries the
  transfer state so a crash mid-transfer reconciles, §14).
  The defender is paid for having been threatened and having
  stood — or for the attacker having cried wolf. (JC-20.)
- **Draw (both scored, no chunk, level score):** bond returns;
  the operation is recorded as fought-and-held. Named so the
  outcome set is closed.
- Operation outcomes post to the Bridge war-events channel
  and both factions' chats, and are written to the war's
  record as operation history (id, target, window, outcome,
  chunks taken) — the war remembers its invasions.

### 12.6 Citizens — they stay home and defend

- **Citizens never invade.** No citizen crosses servers, no
  citizen joins an attacking force, no Director dispatches
  citizens offensively across worlds. There is no mechanism
  in this design by which an NPC leaves its world.
- **Citizens defend their town** on the target server under
  **existing NPCs rules** — guards guard, per NPCs' shipped
  guard / defense law, exactly as they do against any war
  threat in their own world. An invasion window does not
  change a guard's rules; it changes who is coming.
- A defending town's citizens are **not** "presence" under
  §12.3 for a player faction (presence is players — the law
  is NO OFFLINE RAIDING, and citizens are not the faction
  being online). §12.7 gives NPC factions their own rule.

### 12.7 NPC factions — the Phase 9 line holds, and its mirror

- **NPC factions do not initiate invasions against player
  factions.** Phase 9's no-offensive-war-against-players
  stance (§25; Military NEVER list) holds and is extended to
  operations: no Director declares an invasion operation
  against a player faction, on either server, ever, in v1.
  NPC-vs-NPC invasions are likewise **out of v1** — the
  Director's war life stays on its own server as shipped;
  unitary records do not create a cross-server NPC war
  nobody asked the Director to fight. (JC-21.)
- **Players MAY invade NPC faction towns cross-server** —
  with the presence rule translated, not waived: an NPC town
  has no players to be present, and its **citizens ARE its
  presence**. Rule: against an NPC defender, rails are live
  while the window is open **and the target town stands
  defended in fact** — at least
  `invasion.npc-defenders-required: 3` guard / soldier
  citizens of the town alive and embodied in the town at
  window open and on the §12.3 heartbeat. If the guard force
  falls below that (killed in the fighting counts — a town
  fought down to its last guards has been *defended and
  beaten*, which is war, not offline raiding), rails stay
  live to window close once they have opened on a defended
  town: the mid-window grace logic applies to the *opening*
  check for NPC targets, not to attrition during the fight.
  A town found **unguarded** at window open (guards dead from
  an earlier, unrelated cause and not yet replaced) does not
  open its rails — the attacker waits or loses the bond as
  §12.5 provides. This keeps the law's substance — *you may
  only take from the defended* — in the only form an NPC
  town can satisfy it. (JC-22.)

### 12.8 Anti-grief bounds

- **Windows per war per week: `invasion.max-windows-per-war-week: 2`**
  (rolling 7 days, per war pair, counted on the authoritative
  war record).
- **Minimum gap between operations against the same target:
  `invasion.same-target-gap-hours: 72`** — same attacker,
  same named target (town id or cluster anchor), regardless
  of outcome.
- **One live operation per attacker faction at a time**
  (declared-and-unresolved), and **one live operation against
  a defender faction at a time** — a faction cannot be
  invasion-scheduled by two enemies in overlapping windows;
  the second declaration queues nothing and is refused with
  the standing operation named.
- Notice (24h), bond (500), presence (2 Member+), and the
  weekly tax / upkeep economy are untouched by invasion
  income: overclaimed chunks enter the attacker's claim count
  for upkeep from the next daily beat, at the combined-sprawl
  bands (§6) — holding foreign ground costs like holding any
  ground.

## 13. Config — new keys, all with defaults

Existing keys are not renamed or re-defaulted. New:

```yaml
unitary:
  enabled: true                 # master switch; false = 1.6.11 per-server behaviour, shared dir unread
  shared-dir: "shared/factions" # bind-mounted shared directory (record files live here)
  server-id: "vanilla"          # per-server config: "vanilla" | "hybrid" — the spine 'writer' value
  lock-stale-seconds: 30        # spine rule 3: stale-lock steal threshold; steals are logged
  lock-wait-millis: 250         # spin before a mutation reports contention

link:
  code-expiry-hours: 24
  code-max-attempts: 3

invasion:
  notice-hours: 24
  window-hours: 4
  schedule-max-days: 7
  bond: 500
  defenders-required: 2
  defender-min-rank: "MEMBER"
  presence-check-seconds: 60
  presence-grace-minutes: 15
  target-radius-chunks: 3
  target-kill-score-multiplier: 2
  npc-defenders-required: 3
  max-windows-per-war-week: 2
  same-target-gap-hours: 72
```

## 14. Failure modes and honest gaps

**Spine failure modes, as they land on factions:**

- **Stale lock after a crash:** a lock dir older than
  `unitary.lock-stale-seconds` (30s) is stolen by the next
  mutation; the steal is logged with the dead lock's writer
  and age. A mutation is short (read-modify-rename, one small
  file); 30s is far beyond any live mutation, so a stolen lock
  is a crashed lock, not a slow one.
- **Both-claim race:** two servers founding / writing a record
  for the same new UUID in the same instant — UUIDs are random,
  so the race is theoretical for factions (unlike name-based
  systems); the revision check still governs: first rename
  wins, second mutation sees a revision it did not read and
  retries against the real record.
- **Clock skew:** correctness never reads a clock. Revisions
  are counters; locks age by file mtime *as observed by the
  stealing server*, and a skewed clock can at worst delay or
  hasten a steal of a lock that is, by the 30s margin, already
  dead. Expiries that are game law (link codes, invasion
  windows, graces) are wall-clock by design and are judged by
  the server running the action; the two servers share a host
  (the ThinkPad) and therefore a clock in fact.
- **Record loss / corruption:** a shared record that fails to
  parse loads as **unreadable, not empty** — the faction is
  reported broken in the log and to any reader, its claims
  (local, intact) keep protecting their ground (claim ownership
  is a local fact and fails safe toward protection), and no
  code path may "repair" it by writing a fresh empty faction
  over it. Recovery is from backup / merge report by an
  operator. Atomic rename means a crash mid-write leaves the
  old record or the new one, never a torn one; a torn record
  therefore means media / filesystem failure, and is treated
  as the serious event it is.
- **Same-record same-second contention:** serializes on the
  lock or retries once per spine rule 3, then the action
  **fails honestly** with a named message ("The faction's
  records are being changed on the other server — try again
  in a moment") — never both win silently, never a partial
  spend.
- **Half-written diplomacy (§3.2):** reconciliation repairs
  the mirror from the initiator's entry; until repaired, the
  two records disagree and the **initiator's entry governs**
  any judgment (it is the declared fact). Named, bounded,
  logged.
- **Beat stamped, money unposted (§6):** reconciliation
  re-posts from the beat log. The reverse error (posted,
  unstamped) is made impossible by ordering: stamp first,
  inside the same mutation discipline, post second.
- **Bond transfer crash (§12.5):** the operation record
  carries `bond-state: HELD | RETURNED | FORFEIT-PENDING |
  FORFEIT-PAID`; reconciliation completes a FORFEIT-PENDING
  transfer exactly once (idempotent by operation id).
- **Cross-server claim-count staleness (§6):** upkeep reads
  the other server's exported claim counts, which are as
  stale as the last export (export on every claim mutation +
  hourly). Worst case, one beat prices sprawl from counts an
  hour old. The treasury charge itself is exact; only the
  band arithmetic can be an hour behind. Named, accepted:
  the alternative (load-fresh of a full claim index across
  servers) is exactly the cold read §2 refuses to put on a
  daily — let alone a combat — path.

**Honest gaps:**

- **Bootstrap:** §8.2's code flow presumes the shared
  directory exists. The *first* pair (Tyler's Argutus) merges
  under §7.2's offline procedure before / as the shared
  directory is established, with sameness proven by Tyler
  himself as operator (he is the leader on both records; the
  attestation is his). The in-game code flow governs every
  pair after migration.
- **Player travel is out of scope:** nothing here moves a
  player between servers. Invasion assumes players log into
  the other server themselves, with that server's own
  inventory — because inventories never cross (§1.7), an
  invader fights with what that world gives them. Whether
  that makes cross-server invasion attractive enough is a
  play question this design does not hide: the bond, notice,
  and presence rules are priced for an invader who must
  *stage* on foreign ground, and §17 flags the staging
  question as a call (JC-23).
- **War activity for the lapse check** depends on both
  servers recording kills / contests transactionally; a kill
  on a server whose Factions jar is down is a kill the war
  record never hears of. Shipped behaviour had the same
  property per-server; unitary law does not worsen it.
- **The Director's half of §10** is flagged, not designed —
  by instruction. Until the NPCs brief lands its half, the
  binding rule here (claim faction-global acts in the record
  first) is the whole contract.

## 15. Test pins

Pure-logic tests (house pattern: math / decision classes
unit-tested ahead of runtime), each pinning one rule above:

- **T1.** Record codec round-trips every §3.1 field; a
  1.6.11-era record loads absent-safe and re-saves
  indistinguishable from a born-unitary record.
- **T2.** Revision discipline: a mutation against a stale
  revision aborts, reloads, retries once, then fails; two
  simulated writers can never both commit the same revision.
- **T3.** No shared field is persisted locally: the local
  store's serialized form contains no treasury, roster,
  diplomacy, or government field (a schema assertion, run
  against a populated faction).
- **T4.** Treasury is one figure: a deposit executed "on
  hybrid" is the balance a spend gate reads "on vanilla"
  (same record, both views), and no second balance exists
  anywhere in either store.
- **T5.** Beat guard: upkeep run twice for the same day (both
  server instances) posts exactly once; the second run stands
  down on the stamp. Same pin for weekly tax.
- **T6.** Upkeep bands price the **combined** claim count:
  15 chunks on A + 15 on B price as 30 chunks of sprawl, not
  two 15-chunk villages.
- **T7.** Merge arithmetic: treasuries sum; roster union
  keeps higher rank and earlier join; diplomacy conflict
  resolves to the survivor and is reported; war scores sum
  on a pair-key collision; cooldowns take the later expiry.
- **T8.** Survivor tie-break: capital beats roster size beats
  age; each step decisive in isolation.
- **T9.** Tombstone: a merged-away id reads as merged-into,
  carries no treasury figure, and cannot be spent against,
  joined, or resurrected by any action.
- **T10.** Link proof: same name + different leader = no
  candidate; same leader + no code = no proof; correct code
  within expiry = proof; expired code, fourth attempt, and
  post-decline initiation without clearing the decline all
  refuse. The code is stored nowhere (hash only — asserted
  against the persisted record).
- **T11.** Name display: two live same-name factions render
  with home-server tags in cross-server lists and without
  tags in local surfaces; after merge, no tag.
- **T12.** Seeded factions: two records with equal name and
  seed-key are **not** merged, not proof-eligible, and render
  disambiguated per T11.
- **T13.** Ownership: a structural write attempted by the
  non-owner server refuses; ownership follows capital
  designation across servers; a capital-less faction is owned
  by its creation server.
- **T14.** Diplomacy mirror: a relation written to the
  initiator's record and a forced failure on the mirror write
  reconciles to the initiator's entry, and judgments read the
  initiator's entry in the interim.
- **T15.** Invasion declaration: outside a live TERRITORIAL
  war, without the bond, inside the notice period, against an
  unnamed target, or while another operation stands against
  the defender — each refuses with its own sentence, GUI and
  text identical.
- **T16.** Presence: rails closed at 1 defender, open at 2
  Member+; a Recruit logging in does not open them; defenders
  on the *other* server do not open them.
- **T17.** Grace: presence lost mid-window starts the 15-min
  grace; restoration cancels it; expiry closes rails; an
  overclaim completed during live rails stands after closure;
  one attempted after closure refuses.
- **T18.** Overclaim under invasion runs shipped numbers:
  cost 100, home chunk immune, last claim immune, cooldown
  honoured — with the invasion gate as the only added term.
- **T19.** Bond lifecycle: held at declaration (spendable
  balance reduced, total accounted), returned on win / draw,
  transferred exactly once on loss, FORFEIT-PENDING reconciles
  to exactly one payment after a simulated crash.
- **T20.** Anti-grief caps: third window in a rolling week
  refuses; same target inside 72h refuses; second live
  operation by / against a faction refuses.
- **T21.** NPC target: rails open on a window with ≥3 guards
  embodied, refuse on an unguarded town; attrition below 3
  *during* the fight does not close rails that opened lawfully.
- **T22.** NPC attacker: no code path lets a Director declare
  an invasion operation (the NEVER list asserted at the
  decision class, as Phase 9 asserts its own).
- **T23.** Citizens never cross: no invasion action accepts,
  moves, or dispatches a citizen (interface-level assertion —
  the operation's force is player UUIDs only).
- **T24.** Seam resolution: every 1.6.11 reflective hook
  signature (Companies, Crown, Justice, NPCs, Faith) resolves
  against the unitary store and returns unitary answers
  (one roster, one treasury, one war) from both servers.
- **T25.** Government change executed on one server is the
  government read on the other at the next judging read, with
  cost / cooldown / transition applied once.

## 16. Version plan

- **Factions 1.6.12 / 1.6.12-hybrid1 — the unitary build.**
  The shared-record store + spine (§§2–6), the FactionStore
  view (§3.3), migration tooling + the offline merge procedure
  and merge report (§7), link proof (§8), conflict rule (§9),
  Director claim-first gate (§10, Factions half), and
  **invasion (§12)** — one build, because invasion on a
  non-unitary record would be a second diplomacy to tear out.
  SPEC §U1 written at build time from this brief.
- **Sibling seam bumps (additive / no-op-verified, named):**
  - **NPCs — patch bump (next in its line):** town `factionId`
    re-point sweep support for merges (§7.2 step 6) and the
    Director claim-first protocol (§10, NPCs half — its own
    brief). No NPCs rule changes in the Factions build itself.
  - **Companies, Crown, Justice, Faith — no version bump
    required** if T24 passes against 1.6.12 unchanged (the
    seams resolve; that is the design). If any consumer needs
    a recompile against the view, it takes a patch bump with
    **no behaviour change**, recorded as a seam-verification
    bump in its changelog.
  - **MC Bridge — patch bump only if** the invasion / merge
    event posts (§§8.4, 12.2, 12.5) are wired in the same wave;
    otherwise they ship with the Bridge's next scheduled bump
    and the in-game notices stand alone until then.
- **Deploy discipline (standing house law, restated):**
  migration and the Argutus merge run **offline, both servers
  stopped, backups first** (§7.2), in an empty-server window
  verified in the same command chain as any restart. The
  1.6.12 jars themselves deploy per the standing staged-jar
  rules; `unitary.enabled: false` is the rollback — it returns
  both servers to per-server records **only before** the first
  merge executes; after a merge, rollback is restore-from-
  backup, and the merge report says so.

## 17. JUDGMENT CALLS — every recommendation, each reversible

Each call below was decided by this brief under Tyler's
"Finish it all" order. Each reverses by Tyler's ruling without
disturbing the calls around it, unless a call says otherwise.

- **JC-1 — Surviving UUID for Argutus is VANILLA's**, because
  it holds the capital town and the citizens; the hybrid
  record retires. (§7.1)
- **JC-2 — Merged treasuries SUM** (Argutus: 1,233.64 + 98.3
  = 1,331.94 at design time; live figures govern). No tax,
  cap, or skim on a merge. (§7.1)
- **JC-3 — Roster conflicts in a merge:** higher rank
  survives, earlier `joined-at` survives. (§7.1)
- **JC-4 — Diplomacy conflicts in a merge:** the survivor's
  relation stands, disagreements logged in the merge report,
  never averaged; colliding wars merge with scores summed
  and types unioned. (§7.1)
- **JC-5 — Identity proof standard:** same leader player UUID
  is **necessary but not sufficient**; sameness additionally
  requires the leader's deliberate cross-server act (§8.2).
  Name equality alone is never evidence. (§8.1)
- **JC-6 — Link mechanism and expiry:** a one-time **8-char
  link code**, hash-stored, shown only to the initiating
  leader, entered on the other server, **24h** expiry, 3
  attempts before voiding. The passive login-prompt mechanism
  is rejected as primary (kept only as a pointer to a link
  the leader already started). (§§8.2, 8.3, 8.6)
- **JC-7 — Declined links:** a decline is permanent for that
  pair until the leader explicitly clears the declined marker
  and re-initiates from zero; no unbidden re-prompts, ever.
  (§8.3)
- **JC-8 — Same-name factions both keep the name.** Names are
  not unique keys and no forced rename exists; cross-server
  display disambiguates with a home-server tag
  (`Argutus [vanilla]`), local display shows no tag. (§8.4)
- **JC-9 — Seeded / NPC factions never auto-merge.** Phase 9
  seeding is config-defined but world-searched, **not**
  deterministic-identical across servers, so no seed identity
  exists to merge on; same-name seeded factions stay separate
  records (display-tagged), mergeable only by recorded admin
  attestation under §7.2 — expected never in v1. (§8.5)
- **JC-10 — Government conflict:** the **surviving record's
  government stands**, survivor picked by: holds a capital
  town → holds more members → older `created-at`. (§9)
- **JC-11 — Merge flavor and clocks:** survivor's doctrine /
  title / tax / constitution / traditions stand whole; the
  retiring record's government-change **transition dies with
  the record**; shared cooldowns / immunities take the later
  expiry. (§§7.2, 9)
- **JC-12 — Leadership structure in a merge:** leader is the
  confirming player by construction of the proof; survivor's
  deputy / officer structure stands, no duplicate offices;
  retiring record's running votes void, survivor's continue.
  (§9)
- **JC-13 — Civil war blocks merge:** a pair with a live civil
  war on either record cannot merge until it settles; rebel
  records never merge. (§9)
- **JC-14 — Invasion notice: 24 hours**, fully public to the
  defender (target, server, window) at declaration, Bridge
  post included. No secret invasions. (§12.2)
- **JC-15 — Invasion bond: 500** from the attacker's faction
  treasury, reserved inside the one treasury's accounting at
  declaration; no bond, no operation. (§12.2)
- **JC-16 — Invasion window: 4 hours**, single continuous
  window, scheduled at declaration, opening no earlier than
  the 24h notice and no later than 7 days out. (§12.2)
- **JC-17 — Defender presence: 2 members of rank Member or
  above, online on the TARGET server.** Recruits don't count;
  officers aren't required; presence on the other server
  doesn't count. (§12.3)
- **JC-18 — Mid-window defender log-off: 15-minute grace**,
  rails live through grace, then close (PvP continues as
  ordinary war; nothing can be taken); completed overclaims
  stand; rails re-open if presence returns in-window. (§12.3)
- **JC-19 — In-window target kills score double** — the one
  scoring invention in §12, flagged as such; all other war
  scoring is shipped law. (§12.4)
- **JC-20 — Win / loss settlement:** winning keeps overclaimed
  chunks and returns the bond, with **no invented tribute**
  (war settlement terms remain the war's, as shipped); losing
  — including a no-show — **forfeits the 500 bond to the
  defender's treasury**; a level, chunk-less operation is a
  draw and the bond returns. (§12.5)
- **JC-21 — NPC factions never initiate invasions in v1** —
  not against players (Phase 9's line, extended) and not
  against other NPC factions cross-server. (§12.7)
- **JC-22 — Players may invade NPC towns cross-server**, with
  citizens as the presence: rails open only on a town defended
  in fact (**≥3 guard / soldier citizens alive and embodied**
  at window open); attrition during the fight does not close
  rails that opened lawfully; an unguarded town's rails never
  open. (§12.7)
- **JC-23 — Inventories never cross, and invasion is priced
  for staging:** an invader fights with what the target world
  gives them (their per-server inventory there); no staging
  subsidy, cache, or kit is invented in v1. If play shows
  staging makes invasion stillborn, the reversible fix is a
  future staging mechanic — not inventory transfer, which
  §1.7 forbids outright. (§§12.1, 14)
- **JC-24 — Owner server is the capital-holding server**
  (fallback: creation server), and structural writes are
  owner-only while transactional writes are either-server
  under revision discipline. (§4)
- **JC-25 — Upkeep and tax run ONCE, on the owner server**,
  guarded by in-record beat stamps; sprawl bands price the
  **combined** cross-server claim count as one figure. (§6)
- **JC-26 — War records are authoritative in the first-sorted
  faction's record** (extending the shipped pair-key sort);
  the other belligerent carries an index pointer only, never
  a state copy. Diplomacy mirrors reconcile from the
  initiator's entry. (§3.2)
- **JC-27 — Anti-grief caps:** max **2 invasion windows per
  war per rolling week**, **72h** minimum gap against the
  same target, one live operation per attacker and per
  defender at a time. (§12.8)
- **JC-28 — Reserved section §U1:** the unitary chapter takes
  a new U-series number in the Factions SPEC rather than an
  NPCs-sequence integer, because the Factions SPEC owns no
  integer sequence and 68+ belongs to the NPCs wave. (§header)

*End of brief. Design only — no code, no SPEC edits.*
