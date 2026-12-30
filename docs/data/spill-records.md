# Temporary records and external sorting

The owner-approved 0.9.2 amendment adds local temporary storage for captured records. A shared `SpillableObjectStore` owns the memory and disk budget. A `SpillableRecordStore<T>` owns one typed sequence. Use these synchronous operations on a worker or during application startup before entering the session.

## Capture and read

Choose a trusted, absolute local scratch directory. The [temporary store](../spill-store.md#private-scratch-storage) requires POSIX mode `0700` for its directory and `0600` for every data and index file, including intermediate sort passes. A spill fails if the provider cannot establish and verify these modes. A disk quota of zero selects RAM-only storage. Compression provides no confidentiality or secure erasure. Close the store to release its files. The store offers no recovery after a crash.

The codec must round-trip each record exactly, including its identity and typed sort attributes. This compact example preserves a signed 64-bit identifier and a signed 32-bit measurement in twelve bytes.

```java
record Row(long id, int units) {}
SpillableObjectStore.Codec<Row> codec = new SpillableObjectStore.Codec<>() {
    public byte[] encode(Row row) {
        return ByteBuffer.allocate(12).putLong(row.id()).putInt(row.units()).array();
    }

    public Row decode(byte[] bytes) {
        ByteBuffer data = ByteBuffer.wrap(bytes);
        return new Row(data.getLong(), data.getInt());
    }
};
```

Use explicit length prefixes for variable-length fields. Validate lengths and encoding at both boundaries. Keep decoded values immutable and bound the work and allocation of codec operations. A caller that retains returned pages owns their memory.

`append(T)` returns a zero-based ordinal. `get(long)` can read an admitted record during capture. `page(long offset, int limit)` returns an immutable list of up to 256 decoded records at a time. The page can be short. At the end it is empty. A nonempty page acquires a reader snapshot and releases it before returning. Opening a reader seals a resident partial block or copies a spilled object’s pending tail. Later appends preserve the snapshot. `seal()` ends appends.

Blocks are independent GZIP members with an ordinal index. A random seek locates the containing block without decompressing preceding blocks. A reader retains one decompressed block. Subsequent reads in that block reuse it. A page spanning blocks opens only the blocks it touches.

## Sort a captured sequence

```java
try (var store = new SpillableObjectStore(scratch, SpillableObjectStore.Limits.defaults(), () -> false);
     var rows = new SpillableRecordStore<>(store, codec)) {
    rows.append(new Row(12, 150));
    rows.append(new Row(19, 9));
    rows.seal();
    try (var ordered = rows.sorted(Comparator.comparingInt(Row::units), () -> false, ignored -> {})) {
        List<Row> page = ordered.page(0, 16);
    }
}
```

Use `sorted(Predicate<? super T>, Comparator<? super T>, SortLimits, BooleanSupplier, LongConsumer)` to filter and set explicit bounds. The predicate runs once per input. The comparator sees decoded values. Equal keys retain encounter order, including for descending order. An independently owned result remains valid after its source closes. No original provider is consulted.

`SortLimits(int runRecords, int fanIn)` accepts 1–65,536 records per initial run and a merge width of 2–64. The convenience overload chooses a run of at most 4,096 records using a quarter of the configured memory budget and a merge width of at most eight. Each merge group needs a writer and up to one reader per input lane. Insufficient workspace or stream capacity can reject the operation.

The progress callback receives cumulative input and merged record counts every 1,024 visits and at completion. It runs synchronously on the sorting thread. Cancellation raises `CancellationException`. A storage or codec failure raises `IOException`. A failed operation closes intermediate objects and leaves the source available. Keep the source and shared store open until the worker finishes. Close the returned snapshot when the consumer finishes. [Reclamation of abandoned owners](../spill-store.md#abandoned-ownership) has no completion deadline.

```mermaid
stateDiagram-v2
    [*] --> Capturing : create / empty sequence
    Capturing --> Capturing : append / ordinal assigned
    Capturing --> Sealed : seal / final block
    Sealed --> Sealed : page or get / no mutation
    Sealed --> Runs : sort / reserve workspace
    Runs --> Merging : multiple runs / open bounded group
    Merging --> Merging : more runs than fan in / next pass
    Runs --> Complete : zero or one run / sealed result
    Merging --> Complete : one run remains / sealed result
    Runs --> Cancelled : cancellation / release temporary objects
    Merging --> Cancelled : cancellation / release temporary objects
    Runs --> Failed : quota or codec failure / cleanup
    Merging --> Failed : storage or comparison failure / cleanup
    Complete --> Sealed : return independent result
    Cancelled --> Sealed : source remains available
    Failed --> Sealed : source remains available
    Capturing --> Closed : close / release
    Sealed --> Closed : close / release
    Closed --> [*]
```

## Limits and work

For N captured records, M retained records, run size R and fan-in F, initial generation reads N records and sorts at most R at once. There are ⌈M/R⌉ runs and at most ⌈log_F(⌈M/R⌉)⌉ merge passes for M greater than zero. Each pass reads and writes M records. Comparison work is O(M log R + M log F per pass). Each pass stores consecutive runs in one indexed object. Arithmetic run boundaries replace a per-run metadata list.

The sort reserves 1,024 bytes plus 128 + 4 × the configured maximum record bytes per decoded slot. The codec must fit this expansion allowance. Initial generation charges at most R slots and merging charges F. Page construction uses the same formula for the requested records and releases the reservation on return. The shared store separately accounts for its block buffers, writer tails, reader caches and indexes. Peak storage can include the source, a previous pass and its output. The previous pass closes before the next merge pass begins.

`sortStats()` on the result reports input, output, runs, passes, processed records and logical bytes read and written. The object store's `stats()` reports cumulative raw framed bytes, compressed bytes, inflated blocks, current and peak memory charges and disk bytes. Divide raw bytes by compressed bytes for the compression ratio when the latter is positive. These charges describe the configured accounting model, with returned application values outside the store.

## Virtual table

The compiled `org.egothor.savrita.example.SpillRecords.run(Screen.Timed, Path)` example builds a 10,000-record report before entering the session. Its table uses the same [indexed page contract](collections.md) as other virtual collections.

```java
PageSource source = ordered.source(row -> new PageSource.Entry(Long.toString(row.id()),
        List.of(Long.toString(row.id()), Integer.toString(row.units()))));
Virtual table = new Virtual(data, source, "", new Virtual.Selection(data), Virtual.Mode.TABLE, 12, 8);
```

The mapper supplies a stable unique key and bounded cells. A request returns at most 16 rows and the exact total. Use a fresh adapter for a new snapshot. The table owns page leases. Close the application and its resources before closing the records and their shared store. The widget and session own observation. The codec and storage perform no UI callbacks.
