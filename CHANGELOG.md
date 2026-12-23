# Changelog

Notable changes to jxlactose. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).
jxlactose is a fork of [jxlatte](https://github.com/Traneptora/jxlatte); only changes since the fork are listed.

## [Unreleased]

### Added

- Maven multi-module build (`jxlactose-lib`, `jxlactose-cli`) instead of Meson: Java 8 bytecode, plus a Multi-Release `module-info` when built on JDK 21 or later.
- `jxlactose-imageio`: an ImageIO `ImageReader` plugin with interleaved 8/16-bit and grayscale output, which keeps usable embedded ICC profiles.
- `jxlactose-imageio`: refuse oversized images before decode using a header size estimate (`width × height × channels × 4`), with a configurable maximum (`com.inanna.jxlactose.imageio.maxDecodedBytes` or `JXLImageReader.setMaxDecodedBytes`).
- API to read the image header without decoding the image.
- HLG transfer function.
- Pluggable logging (`Loggers`, `LogLevel`), which uses SLF4J when it is on the classpath.
- CLI: NPY output and djxl-compatible conformance options (`--icc_out`, `--metadata_out`, `--orig_icc_out`, `--preview_out`, `--norender_spotcolors`). ICC profiles are synthesized for enum color spaces in NPY and PFM output.
- License file in the JARs.
- CI on Java 8, 21 and 25, a libjxl conformance workflow with an allowlist gate, unit and golden-PNG integration tests, and a semgrep scan.

### Changed

- Renamed from jxlatte to jxlactose: groupId `com.inanna`, packages `com.inanna.jxlactose`.
- Decoder options (`JXLOptions`) are separate from CLI options (`CliOptions`).
- Frame sections are read without extra copies.

### Fixed

- Ported later upstream jxlatte fixes (weighted predictor, float casting, reader-thread I/O errors).
- PQ transfer function is round-trip safe and aligned with libjxl; BT.709 uses libjxl's constants.
- Modular float samples, and the bit depth of extra channels in grayscale VarDCT/XYB frames.
- Blending: each frame is blended onto its reference frame, Mul blending reads its clamp bit, and decoded frames no longer share buffers with the canvas.
- Gaborish/EPF mirror at the frame edge, adaptive LF smoothing covers the whole frame, and the AFV dequantization weights and upsampling clamp and edges are fixed.
- Container boxes with size 0 and empty boxes.
- Untrusted lengths (extensions, TOC entries, ICC profiles) no longer allocate up to 2 GiB on corrupt or truncated files.
- A truncated TOC entry's `EOFException` keeps its cause; a failed ICC decode is not cached.
