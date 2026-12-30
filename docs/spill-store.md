# Temporary object storage

The D1 owner amendment adds a local, worker-side store in `org.egothor.savrita.data`. Use a single store for objects that share a budget. Keep it open for the operation and close it in a try-with-resources block. An object handle is its opaque identity. There is no catalog, reopening by pathname or persistent database.

```java
import java.nio.file.Path;
import org.egothor.savrita.data.SpillableObjectStore;

try (var store = new SpillableObjectStore(Path.of("/tmp"),
        SpillableObjectStore.Limits.defaults(), () -> false);
     var blob = store.createBlob()) {
    blob.output().write(new byte[]{1, 2, 3});
    try (var prefix = blob.open()) {
        blob.output().write(4);
        blob.output().close();
        byte[] firstThree = prefix.readNBytes(3);
    }
    try (var all = blob.open()) {
        byte[] complete = all.readNBytes(4);
    }
}
```

The example assumes the caller has granted the local temporary directory. In production, pass an absolute, normalized, stable directory controlled by the application. For RAM only, supply `null` and set `diskBytes` to zero. A spill request then fails with `QuotaExceeded` and makes no filesystem request.

## Typed records and byte streams

A `SpillableObjectStore.Codec<T>` supplies `byte[] encode(T)` and `T decode(byte[])`, both throwing `IOException`. The codec owns its allocation bounds and must preserve every field and identity. The store copies encoded bytes into a framed block before returning. A decoder receives a fresh array. The store retains neither the original domain value nor a decoded page. Avoid Java serialization.

`create(Codec<T>)` returns a `Handle<T>`. Its `add(T)` returns a zero-based long ordinal. `get(long)` addresses the current prefix, including the active tail. `size()` counts records. `seal()` finishes the final block and ends writes. `open()` returns an independent `Reader<T>` whose `size()` stays fixed. `get(long)` has no effect on `next()`, which advances one record at a time and throws at the end. `spilled()` reports the storage medium. `state()` reports the lifecycle.

A `Blob` from `createBlob()` exposes one `OutputStream` through `output()`. Closing this writer seals the object. `open()` returns an independent `InputStream`. `size()` counts payload bytes. Bulk output is split at the record limit. If a later chunk fails, earlier accepted chunks remain in the object.

Each reader owns its codec, a bounded cache and, while necessary, one copy of the active disk-backed tail. Opening a resident object with a partial block seals that block. Later writes cannot change an older prefix. Run storage operations on a worker. The store serializes access and checks cancellation at operation boundaries and between migration writes. Explicit close releases ownership even after cancellation.

## Private scratch storage

The first spill checks the directory chain for symbolic links and creates a private directory with POSIX mode `0700` (`rwx------`). Data and index files, including those for external sorting, use `0600` (`rw-------`). The store requests these modes atomically at creation and checks the resulting permissions without following links before writing data.

Disk spilling requires a provider that can establish and verify owner-only access. The current implementation requires POSIX support. Unsupported storage or a mode mismatch fails the spill with `IOException`. The store never falls back to default permissions. For a provider without this support, choose RAM-only storage before creating the store.

Use a trusted directory whose namespace stays stable for the store's lifetime. The store removes only its own files. GZIP offers no encryption or secure erasure. An abrupt process or system failure can leave scratch files behind.

## Limits and accounting

`Limits(int memoryBytes, int objectBytes, int residentObjects, int residentRecords, int blockBytes, int recordBytes, long diskBytes, int objects, int streams)` applies across the store. `limits()` reports this immutable policy. The default allows 16 MiB charged RAM, 2 MiB framed logical bytes per resident object, eight resident objects, 4,096 resident records per object, 64 KiB blocks, 32 KiB records, 1 GiB disk, 32 objects and 16 streams.

| Charge | Policy |
| --- | --- |
| Store workspace | 512 KiB plus four block sizes and one maximum record. Includes GZIP workspace, scratch buffers and a shared direct-read cache. |
| Live object | 512 bytes, plus one block for an active tail when present. |
| Resident block | Compressed bytes plus 128 bytes for its index and metadata. |
| Reader | 256 bytes plus one raw block and any captured disk tail. |
| Byte input | One maximum record plus reservation overhead. |
| Caller workspace | `reserve(int)` charges the requested bytes plus 128. Close the returned `Reservation` to release them. |
| Disk | Actual GZIP bytes plus a 32-byte descriptor per block. A pending disk tail reserves its framed length plus one eighth, 128 bytes and one descriptor. |

The configured charge is an allocation model. JVM headers, caller-held decoded values, codec expansion and filesystem allocation units vary. The codec and application must separately bound their own objects. `stats()` returns current and peak charges, owned objects and streams, cumulative GZIP blocks, compressed and framed bytes, and inflation count. Disk counters record data and index charges. Pending reservations also reduce available quota. An open writer and an open reader each consume one stream slot.

Each block is an independent GZIP member. A four-byte length precedes each encoded record. A fixed-size descriptor records the first ordinal, compressed offset, record count, raw length and compressed length. Resident descriptors are held with their blocks. Disk descriptors use positional access. Binary search takes logarithmic work in block count. A cache miss inflates one block and scans at most that block. Sequential reads reuse the current block and its cursor. Appending takes linear work in the record bytes plus compression when a block fills. Migration writes the already compressed blocks and descriptors once. It never inflates them for transfer.

Crossing an individual threshold migrates the object. Additional objects start on disk when all resident slots are occupied. Aggregate pressure migrates a resident object with compressed blocks when one is available. If no eligible migration can free enough space, admission fails. A spilled object stays on disk. A configured quota, unavailable storage or a failed write produces an explicit exception. No implicit retry or memory-only fallback occurs.

## Object lifetime

```mermaid
stateDiagram-v2
    [*] --> Resident: create with resident slot / APPENDING
    [*] --> Disk: create above resident count / APPENDING
    [*] --> Refused: invalid policy or unavailable admission / exception
    Refused --> [*]: no object admitted
    Resident --> Resident: append within limits / ordinal
    Resident --> Disk: threshold or aggregate pressure / migrate compressed prefix
    Resident --> Resident: refused migration / prior prefix retained
    Disk --> Disk: append under quota / ordinal
    Resident --> Resident: snapshot or positional read / fixed prefix
    Disk --> Disk: snapshot or positional read / fixed prefix
    Resident --> Sealed: seal succeeds / SEALED
    Disk --> Sealed: seal succeeds / SEALED
    Sealed --> Sealed: read or repeat seal / no additional write
    Sealed --> Sealed: append rejected / exception
    Sealed --> Sealed: aggregate pressure / migrate resident blocks
    Disk --> Failed: write fails / FAILED
    Resident --> Deleting: close with readers / DELETING
    Disk --> Deleting: close with readers / DELETING
    Sealed --> Deleting: close with readers / DELETING
    Failed --> Deleting: close with readers / DELETING
    Deleting --> Deleting: reader retains prefix / no new writes
    Deleting --> Deleted: last reader released or retry succeeds / DELETED
    Deleting --> Deleting: file removal fails / IOException
    Resident --> Deleted: close without readers / DELETED
    Disk --> Deleted: close without readers / DELETED
    Sealed --> Deleted: close without readers / DELETED
    Failed --> Deleted: close or last reader releases / DELETED
    Deleted --> Deleted: repeat close / silent
    Deleted --> [*]: release identity
```

A closed handle rejects new operations. Existing snapshots remain valid until released. Closing the store revokes all readers and writers and removes its owned files. If removal fails, the store reports `IOException` and keeps the object in `DELETING` with its remaining charges. Explicit close or a later admission can retry removal. Cancellation prevents new work while still allowing cleanup. The storage layer has no UI observer. The calling operation owns progress and failure reporting.

### Abandoned ownership

Use try-with-resources for deterministic release. Keep the handle or stream reachable for the duration of a worker operation. A live reader keeps its prefix available even when the writer is gone. The store retains the required data blocks and cleanup metadata independently of the public handles and caller codecs.

The store tracks owners with weak references and a per-store reference queue. It drains queued references before `create`, `reserve`, `add`, `open` and `seal` under the same lock as explicit release. The queue is bounded by the admitted objects, readers and reservations. There is no polling thread. Calling `stats()` only samples the counters.

```mermaid
stateDiagram-v2
    [*] --> Owned: admit owner / charge quota
    Owned --> Queued: owner unreachable and reference enqueued / silent
    Owned --> Released: owner or store closes / release ownership
    Queued --> Released: worker drains reference / release ownership
    Queued --> Released: owner or store closes first / release ownership
    Released --> Released: duplicate release / silent
    Released --> [*]: retire tracking / silent
```

The diagram tracks ownership. Physical deletion follows the object lifetime above. Each owner releases its charge at most once. Object storage stays charged while a reader needs it or removal remains pending. Reference-based reclamation is best effort. A reference can remain queued while the store is idle, and the JVM sets no deadline for discovering an abandoned owner. Close the store explicitly to finish cleanup.

