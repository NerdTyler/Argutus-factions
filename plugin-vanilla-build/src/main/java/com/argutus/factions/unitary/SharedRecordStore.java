package com.argutus.factions.unitary;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * SPEC §U1 §2 — the Shard-and-Refresh spine for faction records: ONE FILE PER
 * RECORD named by immutable faction UUID in the shared directory; load-fresh
 * on every judging read; atomic temp+rename writes; revision-checked mutation
 * under a per-record lock dir with a 30s stale-steal (logged); revision
 * mismatch = abort, reload, retry ONCE, then fail honestly.
 *
 * A record that fails to parse loads as UNREADABLE, never as empty (§14):
 * {@link UnreadableRecordException} is thrown and no write path may "repair"
 * it by overwriting with a fresh faction.
 */
public final class SharedRecordStore {

    public static final class ContentionException extends RuntimeException {
        public ContentionException(String msg) { super(msg); }
    }

    public static final class UnreadableRecordException extends RuntimeException {
        public UnreadableRecordException(String msg, Throwable cause) { super(msg, cause); }
    }

    public static final long DEFAULT_STALE_LOCK_SECONDS = 30;
    public static final long DEFAULT_LOCK_WAIT_MILLIS = 250;

    private final Path dir;
    private final String serverId;
    private final String writerStamp;
    private final long staleLockMillis;
    private final long lockWaitMillis;
    private final Consumer<String> log;

    public SharedRecordStore(Path dir, String serverId, String pluginVersion, Consumer<String> log) {
        this(dir, serverId, pluginVersion, DEFAULT_STALE_LOCK_SECONDS * 1000L, DEFAULT_LOCK_WAIT_MILLIS, log);
    }

    public SharedRecordStore(Path dir, String serverId, String pluginVersion,
                             long staleLockMillis, long lockWaitMillis, Consumer<String> log) {
        this.dir = dir;
        this.serverId = serverId;
        this.writerStamp = serverId + "/" + pluginVersion;
        this.staleLockMillis = staleLockMillis;
        this.lockWaitMillis = lockWaitMillis;
        this.log = log == null ? s -> { } : log;
    }

    public Path dir() { return dir; }
    public String serverId() { return serverId; }

    public Path fileFor(UUID id) { return dir.resolve(id + ".yml"); }
    private Path lockFor(UUID id) { return dir.resolve(id + ".lock"); }

    public List<UUID> listIds() {
        List<UUID> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        try (var stream = Files.list(dir)) {
            stream.filter(p -> p.getFileName().toString().endsWith(".yml")).forEach(p -> {
                String n = p.getFileName().toString();
                try { out.add(UUID.fromString(n.substring(0, n.length() - 4))); }
                catch (IllegalArgumentException ignored) { }
            });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        out.sort(null);
        return out;
    }

    /** Load-fresh: reads the record from disk NOW. No caching anywhere (§3.3 hard rule, T3/T4). */
    public Optional<SharedRecord> loadFresh(UUID id) {
        Path f = fileFor(id);
        if (!Files.exists(f)) return Optional.empty();
        try {
            var props = new java.util.Properties();
            try (var in = Files.newInputStream(f)) { props.load(in); }
            java.util.Map<String, String> map = new java.util.TreeMap<>();
            for (String k : props.stringPropertyNames()) map.put(k, props.getProperty(k));
            return Optional.of(SharedRecord.decode(map));
        } catch (IOException | RuntimeException e) {
            throw new UnreadableRecordException("Shared faction record " + id + " is unreadable — reported broken, never overwritten", e);
        }
    }

    /** Write a brand-new record (revision must be 0 on entry; stored as 1). Refuses to overwrite. */
    public SharedRecord writeNew(SharedRecord rec) {
        acquireLock(rec.id);
        try {
            if (Files.exists(fileFor(rec.id))) {
                throw new ContentionException("Record " + rec.id + " already exists — founding race lost honestly");
            }
            rec.revision = 1;
            rec.writer = writerStamp;
            writeAtomic(rec);
            return rec;
        } finally {
            releaseLock(rec.id);
        }
    }

    /**
     * Revision-checked mutation (spine rule 3): read-fresh under the lock,
     * apply, write only if the on-disk revision still equals the revision the
     * mutation read. A concurrent commit between read and write aborts,
     * reloads and retries ONCE; a second mismatch fails honestly.
     */
    public SharedRecord mutate(UUID id, UnaryOperator<SharedRecord> mutation) {
        for (int attempt = 0; attempt < 2; attempt++) {
            acquireLock(id);
            try {
                SharedRecord fresh = loadFresh(id)
                        .orElseThrow(() -> new ContentionException("No shared record for " + id));
                long readRevision = fresh.revision;
                SharedRecord changed = mutation.apply(fresh);
                if (changed == null) return fresh; // mutation declined to write
                // Re-check the file has not moved under us (defensive: lock should prevent it,
                // but a stolen stale lock after a crash must never silently double-commit — T2).
                SharedRecord onDisk = loadFresh(id).orElseThrow(() -> new ContentionException("Record vanished mid-mutation: " + id));
                if (onDisk.revision != readRevision) {
                    if (attempt == 0) continue; // abort, reload, retry once
                    throw new ContentionException("The faction's records are being changed on the other server — try again in a moment");
                }
                changed.revision = readRevision + 1;
                changed.writer = writerStamp;
                writeAtomic(changed);
                return changed;
            } finally {
                releaseLock(id);
            }
        }
        throw new ContentionException("The faction's records are being changed on the other server — try again in a moment");
    }

    /** Direct write used ONLY by the offline merge tooling (both servers stopped, §7.2). */
    public void writeOffline(SharedRecord rec) {
        try {
            Files.createDirectories(dir);
            writeAtomic(rec);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void writeAtomic(SharedRecord rec) {
        try {
            Files.createDirectories(dir);
            var props = new java.util.Properties();
            rec.encode().forEach(props::setProperty);
            Path tmp = dir.resolve(rec.id + ".yml.tmp");
            try (var out = Files.newOutputStream(tmp)) {
                props.store(out, "ArgutusFactions unitary record — SPEC U1");
            }
            try {
                Files.move(tmp, fileFor(rec.id), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, fileFor(rec.id), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ------------------------------------------------------------- lock dir

    private void acquireLock(UUID id) {
        Path lock = lockFor(id);
        long deadline = System.currentTimeMillis() + Math.max(lockWaitMillis, 1) * 40L;
        while (true) {
            try {
                Files.createDirectories(dir);
                Files.createDirectory(lock);
                Files.writeString(lock.resolve("owner"), serverId + " " + System.currentTimeMillis(), StandardCharsets.UTF_8);
                return;
            } catch (IOException exists) {
                // Lock held: steal only when stale (§14), and log the steal.
                try {
                    long mtime = Files.getLastModifiedTime(lock).toMillis();
                    long age = System.currentTimeMillis() - mtime;
                    if (age > staleLockMillis) {
                        String dead = "";
                        try { dead = Files.readString(lock.resolve("owner"), StandardCharsets.UTF_8); } catch (IOException ignored) { }
                        log.accept("Stole stale faction-record lock for " + id + " (age " + age + "ms, dead owner: " + dead.trim() + ")");
                        deleteLock(lock);
                        continue;
                    }
                } catch (IOException ignored) { }
                if (System.currentTimeMillis() > deadline) {
                    throw new ContentionException("The faction's records are being changed on the other server — try again in a moment");
                }
                try { Thread.sleep(Math.min(lockWaitMillis, 50)); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new ContentionException("Interrupted waiting for record lock"); }
            }
        }
    }

    private void releaseLock(UUID id) {
        try { deleteLock(lockFor(id)); } catch (IOException ignored) { }
    }

    private void deleteLock(Path lock) throws IOException {
        Files.deleteIfExists(lock.resolve("owner"));
        Files.deleteIfExists(lock);
    }
}
