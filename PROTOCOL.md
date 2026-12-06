# Local camera protocol notes

These observations describe the tested camera; they are not a manufacturer
specification. The app communicates locally, using a socket bound to the
connected Wi-Fi network whose gateway is `192.168.10.1`.

## Video session

- Camera destination: `192.168.10.1`, UDP port **7080**.
- Start video: two bytes `20 46` (hex).
- Stop video: two bytes `20 37` (hex).
- The viewer receives replies on the same client socket used for commands.
- When no frame has arrived for three seconds, the viewer retries the start
  command and clears partial frame state.
- Replies from another IP address are ignored.

## Received datagrams

| Offset | Size | Observed meaning |
| --- | --- | --- |
| 0 | 2 | Magic `55 AA` |
| 2 | 1 | Frame identifier, wrapping at 256 |
| 3 | 1 | `1` marks the final fragment |
| 4 | 1 | Expected fragment count, checked on the final fragment |
| 5–7 | 3 | Unused by this viewer |
| 8 | 4 | Total datagram length, little-endian |
| 12–27 | 16 | Metadata, unused by this viewer |
| 28 onward | Variable | Fragment payload |

Payloads are concatenated in arrival order for one frame identifier. Assembly
begins at a payload starting with JPEG SOI (`FF D8`). A frame must finish with
the expected fragment count and a valid five-byte trailer after the JPEG:
one metadata byte followed by the little-endian 32-bit JPEG byte length.
JPEG EOI (`FF D9`) is checked at the claimed boundary. The trailer is removed
before decoding or saving.

The viewer bounds datagrams, assembled frames (2 MiB), fragment count (255)
and decoded image dimensions. It discards incomplete or inconsistent frames
and resumes on a later JPEG start.

## Limits

The format does not yet provide this implementation with a confirmed fragment
index or checksum. Arrival-order assembly and fragment-count validation cannot
detect every possible reorder, duplicate or corruption pattern. Hardware
reliability under heavy packet loss remains uncharacterized. Header metadata
and the separate device-information/control interface are not implemented.

The demo reproduces this inferred packet format over localhost. Parser and
UDP integration tests establish consistency with the implementation; the
original hardware smoke test establishes compatibility with the tested camera.
