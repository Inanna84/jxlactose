# jxlactose-imageio

ImageIO plugin for reading [JPEG XL](https://jpeg.org/jpegxl/) (JXL) images. It wraps
`jxlactose-lib`, the pure Java JPEG XL decoder in this repository.

**Status:** Work in progress, read only. There is no writer.

This file tracks what the plugin supports, its limits, and known gaps. Keep it up to date when the plugin changes.
See also GitHub issues [#28](https://github.com/Inanna84/jxlactose/issues/28), [#34](https://github.com/Inanna84/jxlactose/issues/34) and [#37](https://github.com/Inanna84/jxlactose/issues/37).

## Attribution

The ImageIO SPI / `ImageReader` layout was adapted from earlier pure-Java JXL ImageIO work:

- [Ali-RS/jxlatte](https://github.com/Ali-RS/jxlatte) `imageio` package (MIT; same decoder lineage as this project)
- [Yttr / Lib39 Avant](https://git.sleeping.town/exa.mods/Yttr) `JXLImageReader` (unascribed)

## Requirements

| Requirement | Notes |
|-------------|-------|
| Java 8+ at runtime | Same bytecode target as the rest of the project. |
| `jxlactose-lib` on the class path | Declared as a Maven dependency of this module. |

```xml
<dependency>
  <groupId>com.inanna</groupId>
  <artifactId>jxlactose-imageio</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>
```

## Format registration

| Property | Value |
|----------|-------|
| Format names | `jxl`, `JXL`, `jpeg-xl`, `JPEG-XL` |
| Suffixes | `jxl` |
| MIME types | `image/jxl` |
| Input types | `ImageInputStream` |
| Detection | Raw codestream (`FF 0A`) and ISO BMFF container (`00 00 00 0C 'JXL ' 0D 0A 87 0A`) |

## Capabilities

✔ supported, ◐ partial, ✘ not supported, ☐ planned

| Feature | Status | Notes |
|---------|:------:|-------|
| Raw codestream and container files | ✔ | Both magic values are detected. |
| Lossless (Modular) / lossy (VarDCT) | ✔ | Via `jxlactose-lib`. |
| Size and image types without full decode | ✔ | Uses `JXLDecoder.readHeader()`. |
| Alpha channel | ✔ | Premultiplied alpha is converted to straight alpha before packing. |
| Output as sRGB / embedded ICC interleaved | ✔ | ≤8 bit → `TYPE_BYTE` interleaved (BGR/ABGR); gray → `CS_GRAY`. A usable embedded ICC profile is preserved as `ICC_ColorSpace`. |
| Grayscale | ✔ | `CS_GRAY` / gray+alpha with sRGB transfer, or matching embedded ICC; not expanded to RGB. |
| Embedded ICC profile | ✔ | Kept when the profile decodes and its component count matches the color channels; otherwise falls back to sRGB/gray conversion. XYB samples are always converted to sRGB. |
| 9–16 bit / float samples | ✔ | Packed as `TYPE_USHORT` (all bands 16-bit) when any channel needs &gt;8 bits. |
| HDR (PQ, HLG) | ◐ | Tone-mapped to SDR sRGB by the lib transform, then 16-bit packed. |
| Source region / subsampling / bands | ✘ | `ImageReadParam` is ignored for now. |
| Progress listener / abort | ◐ | Decode is one step; progress only around the final pack. |
| Image / stream metadata | ✘ | `getImageMetadata` / `getStreamMetadata` return `null`. |
| Exif / XMP container boxes | ✘ | Skipped by the decoder; not read by the plugin. |
| Animation / multiple images | ✘ | `getNumImages` always returns 1. |
| Progressive / ROI decode | ✘ | Full image decode only. |
| `readRaster` | ✘ | |
| Writing | ✘ | |

## Limits

- **Input is fully buffered** into a `byte[]` before header read or decode. Large files use memory proportional to the compressed size plus decoded buffers.
- **`read` always decodes the whole image.** The decoder cannot decode only a region.
- **Pre-decode size limit.** After reading the header, `read` estimates decoder buffers as `width × height × channels × 4` and refuses the image with `IIOException` when that exceeds the maximum. `getWidth` / `getHeight` still report the declared size. Default maximum is half the JVM heap, capped at 2 GiB. Override with system property `com.inanna.jxlactose.imageio.maxDecodedBytes` (positive bytes) or `JXLImageReader.setMaxDecodedBytes(long)`. `OutOfMemoryError` during decode is still mapped to `IIOException`.
- **Decoder logging** uses SLF4J when present (`Loggers.preferSlf4j`), otherwise stays silent (`Loggers.noop()`). Invalid bitstreams and other decoder failures are reported as `IIOException`.
- **One image index** (`0`) only.

## Planned follow-ups (#28)

- Honor `ImageReadParam` (region, subsampling, destination) on a cached decode
- Stream adapter instead of full `byte[]` buffering
- Standard metadata; Exif/XMP from container boxes
