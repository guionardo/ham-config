# UV-5R test fixture

`uv5r-bfb291.img` is a synthetic complete UV-5R image (0x1948 bytes) used by
JVM tests. It contains:

- an `AA "BFB291" DD` ident prefix,
- deterministic main-memory bytes,
- deterministic auxiliary-memory bytes with the firmware tag `  Ver  BFB291 ` at
  image offset 0x1838.

It is not a capture from a physical radio and contains no user configuration.
