# SCRECBIN 0.1 file format

**English** | [한국어](sc-recorder-format.ko.md)

SCRECBIN is the file format of the frame recorder `sc-recorder`: the observed state of a StarCraft: Remastered game, frame by frame, as typed samples.

- [Conventions](#conventions)
- [File structure](#file-structure)
- [Fixed header](#fixed-header)
- [Metadata](#metadata)
- [Chunk header](#chunk-header)
- [FRAME payload](#frame-payload)
- [Samples](#samples)
- [DIGEST payload](#digest-payload)
- [END payload](#end-payload)
- [Bounds and validation](#bounds-and-validation)
- [Capture](#capture)
- [Commands](#commands)

## Conventions

| Item | Rule |
|---|---|
| Version | only 0.1 is read and written |
| Byte order | little-endian |
| All ones | a u64 with every bit set (`-1`) means none or unknown |
| Schema | the format version defines every sample payload; the file holds no field list, class names, schema or per-sample version |
| Module offset | an address relative to the base of the StarCraft: Remastered executable module |
| Field offset | `unit +X` or `+X`: an offset in a unit or in a table row |
| Context offset | `context +X`: an offset in the game context |
| File names | complete recordings end in `.screc` |

## File structure

```text
Fixed header
Selected sample identifiers
Metadata
FRAME chunk, sequence 0
FRAME chunk, sequence 1
...
END chunk, next sequence
End of file
```

Selected identifiers are positive, unique and increasing. Every frame holds one observation per selected identifier, in that order.

## Fixed header

32 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 8 | ASCII `SCRECBIN` |
| 8 | 2 | major = 0 |
| 10 | 2 | minor = 1 |
| 12 | 4 | totalHeaderBytes |
| 16 | 4 | featureFlags = 0 |
| 20 | 4 | selectedSampleCount |
| 24 | 4 | metadataBytes |
| 28 | 4 | header CRC32C |

Then selectedSampleCount u32 identifiers and metadataBytes of metadata, without padding:

```text
totalHeaderBytes = 32 + 4 * selectedSampleCount + metadataBytes
```

The header CRC32C covers the whole header with bytes 28..31 set to zero.

## Metadata

A sequence of entries until metadataBytes end. Entry: tag u16, flags u16 (bit 0 REQUIRED), payloadBytes u32, payload.

| Tag | Payload |
|---|---|
| 1 | producer version, strict UTF-8, at most 4096 bytes |
| 2 | executable SHA-256, 32 bytes |
| 3 | requested replay SHA-256, 32 bytes |
| 4 | loaded replay evidence, u8: 0 unavailable, 1 loaded header matched, 2 mismatched |
| 5 | sampling method, u16: 0 caller-provided values, 1 read-only external marker polling |
| 6 | polling interval in nanoseconds, u64 |
| 7 | coverage requirements, u32 flags (table below) |
| 8 | permitted digest algorithm, u16: 1 = SHA-256 |
| 9 | expected first and last frame, two u64 values; all ones means unknown |

| Coverage flag | Requires |
|---|---|
| 1 | no gaps between observed frames, within the observed or expected boundaries |
| 2 | every sample observation available |
| 4 | every frame marker-stable |
| 8 | known expected first and last frames, both observed |

Unknown flags, a duplicate known tag, an unknown REQUIRED tag or a payload of the wrong size fail; an unknown optional tag is skipped. Without tag 8 the file holds no DIGEST observations. The writer always writes tags 7 and 9 and marks every entry REQUIRED.

## Chunk header

24 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 2 | kind: 1 FRAME, 2 END |
| 2 | 2 | chunkFlags = 0 |
| 4 | 4 | payloadBytes |
| 8 | 8 | sequence, starting at 0 |
| 16 | 4 | chunk CRC32C |
| 20 | 4 | reserved = 0 |

The chunk CRC32C covers bytes 0..15, bytes 20..23 and the payload, in that order.

## FRAME payload

Prefix, 24 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 8 | observedFrame |
| 8 | 8 | elapsedNanoseconds since the capture start, taken before the frame's samples are read |
| 16 | 4 | sampleCount, equal to selectedSampleCount |
| 20 | 4 | consistency: 0 UNVERIFIED, 1 MARKER_STABLE, 2 TORN |

Frame numbers increase strictly and may have gaps; elapsed times do not decrease.

Then one observation per selected sample, without padding. Observation header, 18 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 4 | sampleIdentifier |
| 4 | 1 | storageMode: 0 VALUES, 1 DIGEST, 2 NONE |
| 5 | 1 | status: 0 AVAILABLE, 1 READ_FAILED, 2 TORN, 3 NOT_ATTEMPTED |
| 6 | 8 | sampledFrame; all ones when unavailable |
| 14 | 4 | payloadBytes |

| Status | Storage mode | Payload | sampledFrame |
|---|---|---|---|
| AVAILABLE | VALUES | the sample values | at most observedFrame |
| AVAILABLE | DIGEST | 32 bytes | at most observedFrame |
| any other | NONE | none | all ones |

## Samples

Each `SampleDefinition` has a bounded `SampleReader` and a canonical `SampleWriter`. They define field order, integer widths, optional-value flags and collection bounds, and consume exactly the payload.

| Identifier | Name | Model | Comparison |
|---|---|---|---|
| 1 | players | PlayersSample | yes |
| 2 | units | UnitsSample | yes |
| 3 | random | RandomSample | yes |
| 4 | frame | FrameStateSample | yes |
| 5 | random-counters | RandomCountersSample | yes |
| 6 | locations | LocationsSample | yes |
| 7 | lists | UnitListsSample | yes |
| 8 | context | ContextSample | no |
| 9 | triggers | TriggersSample | yes |
| 10 | eud | EudSample | yes |
| 11 | eud-hosts | EudHostsSample | yes |
| 12 | ai | AiSample | no |
| 13 | camera | CameraSample | no |
| 14 | sync | SyncSample | no |
| 15 | tiles | TilesSample | no |
| 16 | runtime-random | RuntimeRandomSample | no |

Comparison samples are those of `SampleDefinitions.getComparisonDefinitions`. The others are for diagnosis: context, ai, camera and sync hold client, render or process state; tiles and runtime-random hold state that each machine's C runtime random generator decides (creep tile variants).

Players, units and locations are ordered by identifier, EUD regions by virtual key. A unit identifier is its pool slot index plus one; 0 means no unit. Visible and hidden unit lists keep the game's traversal order.

Process addresses are normalized, so equal game states give equal payloads:

| Sample | Normalization |
|---|---|
| units | The union at unit +0x128 becomes a kind byte and a u64. SCV, Drone, Probe, Nuclear Silo and Nydus Canal: the unit pointer as unit identifier (kind 1; all ones when it addresses no pool slot). Ghost, Sarah Kerrigan, Samir Duran, Alexei Stukov, Infested Duran and Pylon: pointer presence 0 or 1 (kind 2). Other types: the four raw words (kind 0). The order target pointer becomes a unit identifier. |
| context | The map or replay path (context +0xC4C, 260 bytes) and the screen tile (context +0xE0, 4 bytes) are zero. |
| ai | The region table pointer becomes presence 0 or 1. Region row pointers at +32, +40 and +56 become offsets from the unit pool; those at +64 and +72 and the unit AI record address become module offsets. |
| sync | The draw-order bucket table at module offset 0xE76B70 (256 bytes) is left out. The sprite vector block starts at module offset 0xE76C70; its first QWORD becomes an offset from the unit pool. |
| tiles | Map width and height (u16 each, context +0xE4 and +0xE6), then width * height tile WORDs in row-major order from the tile array that module offset 0xE7E478 addresses. |
| runtime-random | A u32 row count, then per row the thread order u16 and the C runtime `rand` state u32 (runtime thread data +0x28). |
| eud, eud-hosts | Emulator, virtual table and host pointers, and pointer-valued words of object, node and host-head bytes, become 2^62 plus their module offset (inside the executable image) or 2^61 (any other pointer). Zero stays zero. |

runtime-random details:

- The thread order is the thread's rank by creation time in the latest thread listing; the initial thread is 0.
- Thread data is found through the fiber local storage slot whose index is at module offset 0xE09508 (TEB +0x17C8, then the slot chunk table). It is used only while its first pointer addresses the exception action table at module offset 0xC38280.
- A thread whose block is unreadable or no longer addressed by its slot is left out, and the threads are listed again for the next sample.
- The sample fails when no listed thread has readable data, or when a block its slot still addresses fails the table check.

eud and eud-hosts details:

- Without an EUD emulator the observation is empty.
- A nonzero unreadable pointer fails the capture.
- Served values and type-2 heads are recorded only for the region kinds that define them.

## DIGEST payload

32 bytes: the raw SHA-256 of

```text
ASCII SCREC-STATE (11 bytes)
formatMajor u16 = 0
formatMinor u16 = 1
sampleIdentifier u32
canonical VALUES payload
```

`SampleDigester` computes the digest from sample values. `Frame.getSample` fails on a digest-only observation; its `SampleObservation` gives the digest.

## END payload

Prefix, 64 bytes:

| Offset | Width | Field |
|---|---|---|
| 0 | 8 | committed frameCount |
| 8 | 8 | first observed frame; all ones when none |
| 16 | 8 | last observed frame; all ones when none |
| 24 | 4 | termination: 0 NORMAL, 1 CANCELLED, 2 TIMEOUT, 3 FAILED |
| 28 | 4 | quality flags: bit 0 requirements satisfied |
| 32 | 8 | missing frame count |
| 40 | 8 | unavailable sample count |
| 48 | 8 | torn frame count |
| 56 | 4 | missing range count |
| 60 | 4 | reserved = 0 |

Then the missing ranges as first and last u64 pairs: inclusive, ordered, disjoint, coalesced and matching the declared counts. Counts, times and frame numbers lie in `0..Long.MAX_VALUE`.

END is the last chunk. `RecordReader.readNextFrame` returns null only after a valid END and the end of the file. A file without END is truncated; closing a `RecordWriter` before `finish` writes no END.

## Bounds and validation

- Header at most 1 MiB; chunk payload at most 64 MiB, checked before allocation; 1..4096 selected samples.
- Each sample has a fixed maximum payload size.
- Counts, pointer ranges and arithmetic are checked before allocating or traversing.
- CRCs, reserved values, sequence, identifiers and exact payload consumption are validated; unknown identifiers and versions fail.
- After an I/O failure the writer stays faulted and the output is partial.

## Capture

The recorder only reads the game's memory. It runs on Windows.

1. Before the first frame, it runs every sampler `--warm-up N` times (default 3) and discards the results.
2. It polls the frame counter (context +0x14C) in a busy loop, or every N microseconds with `--poll-us N`.
3. When the counter changes to a selected frame, it waits at most 8 ms until the trigger cycle changes, which ends the frame's trigger pass.
4. It samples every selected sample between two reads of the frame counter and of the random block (state, total, gate and counters).

The game increments the frame counter at module offset 0x319F38, before the frame phase at module offset 0x31C610 enables the random generator and runs the simulation; the gate is set while that phase runs.

A pass is consistent when both counter reads are equal and the random block is unchanged with its gate clear. A pass whose counter changed loses the frame. An inconsistent pass is repeated, up to 40 passes in all; a frame that stays inconsistent is written as TORN (strict coverage) or dropped (tolerant coverage). Frames not recorded appear in the END missing ranges.

| Option | Effect |
|---|---|
| `--coverage strict` (default) | requires available samples, marker-stable frames and no gaps, and in replay mode the expected boundaries (flags 1, 2, 4, 8) |
| `--coverage tolerant` | requires available samples and marker-stable frames (flags 2, 4); missed and dropped frames are absent |
| `--dense-frames N --stride K` | every frame of the first N, then the first observed frame at or after each multiple of K, and every frame from the expected last frame |
| `--frames A..B` | records only frames A to B |
| `--preset test` | comparison samples, DIGEST storage, tolerant coverage, `--dense-frames 2400 --stride 24`, `--playback-speed X4`; explicit options override it |
| `--playback-speed X1`, `X2`, `X4`, `X8`, `MAX` | passes `--playbackSpeed=...` to a launched game |
| `--sound on` | launches the game with `--launch` instead of `--launch --noSound` |

## Commands

Run the recorder with `.\gradlew.bat :sc-recorder:run --args="<command> <options>"`.

| Command | Effect |
|---|---|
| `record --replay FILE.rep --executable StarCraft.exe` | launches the game on a copy of the replay and records it |
| `record --replay FILE.rep --process-id N` | records a replay in a running game |
| `record [--process-id N] [--mode replay\|game]` | records the running game (`--process-id`, or the only running `StarCraft.exe`) |
| `validate FILE` | checks a recording; exits 0 (valid and complete), 3 (valid, partial) or 1 (invalid) |
| `inspect FILE` | prints the metadata, samples, frame counts and missing ranges |
| `list` | lists the sample names and their models |
| `show NAME` | prints a sample's identifier and data class |
| `check --file StarCraft.exe` | checks that the executable is the supported build |

| Record option | Effect |
|---|---|
| `--sample NAME` | selects a sample; repeatable; required unless `--preset test` is given |
| `--storage values\|digest` | storage mode of available samples (default `values`) |
| `--mode replay\|game` | records a replay or a game (default `replay`) |
| `--out DIR` | output folder (default `recordings`) |
| `--timeout-seconds N` | startup and capture deadline (default 7200, at most 86400) |

`record` writes `sc-record-<time>.partial` in the output folder and renames it to `.screc` when the recording is complete: termination NORMAL and requirements satisfied. With `--replay` the output is a folder `session-<time>-<replay hash prefix>` that also holds the replay copy `input.rep` and `game-launch.log`. Next to the recording, `record` writes `<recording file>.json` with the build, the options and the capture statistics. `record` exits 0 when complete, 3 when the requirements are not met, 2 on an abnormal termination and 1 on a failure.
