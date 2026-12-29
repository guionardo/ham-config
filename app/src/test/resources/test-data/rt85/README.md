# Retevis RT-85 test fixture

`rt85-uv88.img` is a synthetic complete Retevis RT-85 / TYT UV88 image
(0x22A0 = 8864 bytes) used by JVM tests. Every byte is a deterministic pattern
of the form `(index * 37 + 11) & 0xFF`.

It is not a capture from a physical radio and contains no user configuration.
