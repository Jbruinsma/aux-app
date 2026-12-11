package com.aux_app.services;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.aux_app.error.AuxException;

class UploadServiceTest {

    @Test
    void largeJpegBecomes1024SquareWebp() throws IOException {
        BufferedImage out = webp(UploadService.toWebp(encode(solid(2000, 1500, Color.RED, false), "jpg")));
        assertEquals(1024, out.getWidth());
        assertEquals(1024, out.getHeight());
    }

    @Test
    void smallPngIsCroppedNotUpscaledAndKeepsAlpha() throws IOException {
        BufferedImage out = webp(UploadService.toWebp(encode(solid(400, 300, new Color(0, 0, 255, 128), true), "png")));
        assertEquals(300, out.getWidth());
        assertEquals(300, out.getHeight());
        assertTrue(out.getColorModel().hasAlpha());
    }

    @Test
    void thumbnailIs256SquareAndNeverUpscales() throws IOException {
        byte[] full = UploadService.toWebp(encode(solid(2000, 1500, Color.RED, false), "jpg"));
        BufferedImage thumb = webp(UploadService.thumbnailOf(full));
        assertEquals(256, thumb.getWidth());
        assertEquals(256, thumb.getHeight());
        assertTrue(UploadService.thumbnailOf(full).length < full.length / 4, "thumbnail should be much smaller");

        // A stored image under 256 px stays as it is
        BufferedImage keptSize = webp(UploadService.thumbnailOf(webpOfSide(200)));
        assertEquals(200, keptSize.getWidth());
    }

    @Test
    void thumbnailKeysSitNextToTheImageAndOnlySquareImagesHaveOne() {
        assertEquals("album-cover/abc_256.webp", UploadService.thumbnailKey("album-cover/abc.webp"));
        for (String prefix : new String[] {"pfp", "artist-pfp", "playlist-cover", "music-piece-cover", "album-cover"}) {
            assertTrue(UploadService.hasThumbnail(prefix + "/x.webp"), prefix);
        }
        assertTrue(!UploadService.hasThumbnail("banner/x.webp"));
        assertTrue(!UploadService.hasThumbnail("artist-banner/x.webp"));
        // A thumbnail doesn't get a thumbnail of its own
        assertTrue(!UploadService.hasThumbnail("pfp/x_256.webp"));
        assertTrue(!UploadService.hasThumbnail("pfp/x.png"));
    }

    @Test
    void exifOrientationIsApplied() throws IOException {
        // Left half red, right half blue. Orientation 6 = rotate 90° clockwise, so red ends up on top
        BufferedImage image = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 200, 300);
        g.setColor(Color.BLUE);
        g.fillRect(200, 0, 200, 300);
        g.dispose();

        BufferedImage out = webp(UploadService.toWebp(withExifOrientation(encode(image, "jpg"), 6)));
        Color top = new Color(out.getRGB(out.getWidth() / 2, 10));
        assertTrue(top.getRed() > 200 && top.getBlue() < 60, "expected red on top, got " + top);
    }

    @Test
    void decompressionBombIsRejectedBeforeDecoding() throws IOException {
        byte[] png = encode(solid(300, 300, Color.RED, false), "png");
        // Rewrite the IHDR to claim 20000x20000, with a valid CRC so only the size check can stop it
        ByteBuffer.wrap(png, 16, 8).putInt(20000).putInt(20000);
        CRC32 crc = new CRC32();
        crc.update(png, 12, 17);
        ByteBuffer.wrap(png, 29, 4).putInt((int) crc.getValue());
        assertRejected(png, HttpStatus.CONTENT_TOO_LARGE, "IMAGE_TOO_LARGE");
    }

    @Test
    void htmlNamedPngIsRejected() {
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        assertRejected(html, HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_IMAGE_TYPE");
    }

    @Test
    void gifIsRejected() throws IOException {
        assertRejected(encode(solid(300, 300, Color.RED, false), "gif"), HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_IMAGE_TYPE");
    }

    @Test
    void truncatedJpegIsRejected() throws IOException {
        byte[] jpeg = encode(solid(1000, 1000, Color.RED, false), "jpg");
        assertRejected(Arrays.copyOf(jpeg, jpeg.length / 2), HttpStatus.BAD_REQUEST, "INVALID_IMAGE");
    }

    @Test
    void tinyImageIsRejected() throws IOException {
        assertRejected(encode(solid(100, 100, Color.RED, false), "png"), HttpStatus.BAD_REQUEST, "IMAGE_TOO_SMALL");
    }

    @Test
    void bannerIsCroppedAndDownscaledTo1500x500() throws IOException {
        // Left half red, right half blue; crop the right 3000x1000 area only
        BufferedImage image = solid(4000, 1500, Color.RED, false);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(1000, 0, 3000, 1500);
        g.dispose();

        BufferedImage out = webp(UploadService.bannerToWebp(encode(image, "png"), 1000, 200, 3000, 1000));
        assertEquals(1500, out.getWidth());
        assertEquals(500, out.getHeight());
        Color c = new Color(out.getRGB(10, 10));
        assertTrue(c.getBlue() > 200 && c.getRed() < 60, "expected blue, got " + c);
    }

    @Test
    void unscaledBannerCropWithOffsetKeepsItsPixels() throws IOException {
        // Top 100 rows red, the rest blue; the crop starts below the red, so no red may appear in the output
        BufferedImage image = solid(900, 400, Color.BLUE, false);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 900, 100);
        g.dispose();

        BufferedImage out = webp(UploadService.bannerToWebp(encode(image, "png"), 0, 100, 900, 300));
        for (int y : new int[] {0, 150, 299}) {
            Color c = new Color(out.getRGB(450, y));
            assertTrue(c.getBlue() > 200 && c.getRed() < 60, "row " + y + " expected blue, got " + c);
        }
    }

    @Test
    void smallBannerCropIsNotUpscaled() throws IOException {
        BufferedImage out = webp(UploadService.bannerToWebp(encode(solid(900, 400, Color.RED, false), "png"), 0, 0, 900, 300));
        assertEquals(900, out.getWidth());
        assertEquals(300, out.getHeight());
    }

    @Test
    void badBannerCropIsRejected() throws IOException {
        byte[] png = encode(solid(900, 400, Color.RED, false), "png");
        int[][] crops = {{0, 0, 900, 400}, {100, 0, 900, 300}, {-1, 0, 900, 300}, {0, 0, 0, 0}};
        for (int[] c : crops) {
            AuxException e = assertThrows(AuxException.class, () -> UploadService.bannerToWebp(png, c[0], c[1], c[2], c[3]));
            assertEquals("INVALID_CROP", e.getDetails().code());
        }
    }

    @Test
    void bannerBelowMinimumSizeIsRejected() throws IOException {
        byte[] png = encode(solid(500, 300, Color.RED, false), "png");
        AuxException e = assertThrows(AuxException.class, () -> UploadService.bannerToWebp(png, 0, 0, 500, 166));
        assertEquals("IMAGE_TOO_SMALL", e.getDetails().code());
    }

    private static void assertRejected(byte[] bytes, HttpStatus status, String code) {
        AuxException e = assertThrows(AuxException.class, () -> UploadService.toWebp(bytes));
        assertEquals(status, e.getStatus());
        assertEquals(code, e.getDetails().code());
    }

    private static BufferedImage solid(int width, int height, Color color, boolean alpha) {
        BufferedImage image = new BufferedImage(width, height, alpha ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    @Test
    void mp3TrackTagsAreRead() {
        // ID3v2.4: TRCK "3/12" in ISO-8859-1, TPOS "2/2" in UTF-16 with a BOM, then padding
        byte[] v24 = tag(4, concat(frame(4, "TRCK", 0, "3/12".getBytes(StandardCharsets.ISO_8859_1)),
                frame(4, "TPOS", 1, "2/2".getBytes(StandardCharsets.UTF_16)), new byte[20]));
        UploadService.Mp3 mp3 = UploadService.parseMp3(concat(v24, mp3Frames(MPEG1_128K, 31)));
        assertEquals(2, mp3.discNumber());
        assertEquals(3, mp3.trackNumber());

        // ID3v2.3, track only: the disc is left for setTrack to make 1
        Integer[] v23 = UploadService.readTrackTags(tag(3, frame(3, "TRCK", 3, "7".getBytes(StandardCharsets.UTF_8))));
        assertArrayEquals(new Integer[] {null, 7}, v23);
        // Out of range, not a number, and no tag at all
        assertArrayEquals(new Integer[] {null, null},
                UploadService.readTrackTags(tag(3, frame(3, "TRCK", 0, "100".getBytes(StandardCharsets.ISO_8859_1)))));
        assertArrayEquals(new Integer[] {null, null},
                UploadService.readTrackTags(tag(3, frame(3, "TRCK", 0, "A1".getBytes(StandardCharsets.ISO_8859_1)))));
        assertArrayEquals(new Integer[] {null, null}, UploadService.readTrackTags(mp3Frames(MPEG1_128K, 31)));
    }

    // An ID3v2 tag around `body`; the size is syncsafe
    private static byte[] tag(int version, byte[] body) {
        int n = body.length;
        return concat(new byte[] {'I', 'D', '3', (byte) version, 0, 0,
                (byte) (n >> 21 & 0x7F), (byte) (n >> 14 & 0x7F), (byte) (n >> 7 & 0x7F), (byte) (n & 0x7F)}, body);
    }

    // A text frame: encoding byte then text. 2.4 sizes are syncsafe, 2.3 sizes plain (the same below 128)
    private static byte[] frame(int version, String id, int encoding, byte[] text) {
        int n = text.length + 1;
        byte[] size = version == 4
                ? new byte[] {(byte) (n >> 21 & 0x7F), (byte) (n >> 14 & 0x7F), (byte) (n >> 7 & 0x7F), (byte) (n & 0x7F)}
                : ByteBuffer.allocate(4).putInt(n).array();
        return concat(id.getBytes(StandardCharsets.ISO_8859_1), size, new byte[] {0, 0, (byte) encoding}, text);
    }

    @Test
    void mp3KeepsOnlyFramesAndMeasuresDuration() {
        byte[] frames = mp3Frames(MPEG1_128K, 31);
        byte[] id3v2 = new byte[110];
        System.arraycopy(new byte[] {'I', 'D', '3', 4, 0, 0, 0, 0, 0, 100}, 0, id3v2, 0, 10);
        byte[] halfFrame = Arrays.copyOf(mp3Frames(MPEG1_128K, 1), 200);
        byte[] id3v1 = Arrays.copyOf("TAG".getBytes(StandardCharsets.US_ASCII), 128);

        UploadService.Mp3 mp3 = UploadService.parseMp3(concat(id3v2, frames, halfFrame, id3v1));
        assertArrayEquals(frames, mp3.frames());
        assertEquals(31, mp3.durationSeconds());
    }

    @Test
    void mp3DurationLimitsAreEnforced() {
        assertEquals(780, UploadService.parseMp3(mp3Frames(MPEG1_128K, 780)).durationSeconds());
        assertMp3Rejected(mp3Frames(MPEG1_128K, 781), HttpStatus.BAD_REQUEST, "AUDIO_TOO_LONG");
        assertMp3Rejected(mp3Frames(MPEG1_128K, 4), HttpStatus.BAD_REQUEST, "AUDIO_TOO_SHORT");
    }

    @Test
    void nonMp3IsRejected() {
        assertMp3Rejected("<html></html>".getBytes(StandardCharsets.UTF_8), HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_AUDIO_TYPE");
        assertMp3Rejected(new byte[0], HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_AUDIO_TYPE");
        // MPEG-1 Layer II (.mp2): valid MPEG audio, but not an MP3
        assertMp3Rejected(mp3Frames(0xFFFD9000, 30), HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_AUDIO_TYPE");
    }

    @Test
    void mp3WithBrokenFrameChainIsRejected() {
        byte[] frames = mp3Frames(MPEG1_128K, 30);
        assertMp3Rejected(concat(frames, new byte[300], frames), HttpStatus.BAD_REQUEST, "INVALID_AUDIO");
    }

    // MPEG-1 Layer III, 128kbps, 44.1kHz, no CRC, no padding: 417-byte frames of 1152 samples
    private static final int MPEG1_128K = 0xFFFB9000;

    // Frames with silent (zeroed) bodies; the parser only reads headers
    private static byte[] mp3Frames(int header, int seconds) {
        int count = seconds * 44100 / 1152;
        ByteBuffer out = ByteBuffer.allocate(count * 417);
        for (int i = 0; i < count; i++) {
            out.putInt(i * 417, header);
        }
        return out.array();
    }

    private static byte[] concat(byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }

    private static void assertMp3Rejected(byte[] bytes, HttpStatus status, String code) {
        AuxException e = assertThrows(AuxException.class, () -> UploadService.parseMp3(bytes));
        assertEquals(status, e.getStatus());
        assertEquals(code, e.getDetails().code());
    }

    private static byte[] encode(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    private static BufferedImage webp(byte[] bytes) throws IOException {
        assertTrue(bytes.length > 12 && new String(bytes, 8, 4, StandardCharsets.US_ASCII).equals("WEBP"));
        return ImageIO.read(new ByteArrayInputStream(bytes));
    }

    // Inserts a minimal big-endian EXIF APP1 segment holding only the Orientation tag, after the JFIF APP0
    private static byte[] withExifOrientation(byte[] jpeg, int orientation) {
        ByteBuffer app1 = ByteBuffer.allocate(2 + 2 + 6 + 8 + 2 + 12 + 4);
        app1.putShort((short) 0xFFE1).putShort((short) (app1.capacity() - 2));
        app1.put("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
        app1.put(new byte[] {'M', 'M', 0, 42}).putInt(8);          // TIFF header, IFD0 at offset 8
        app1.putShort((short) 1);                                  // one entry
        app1.putShort((short) 0x0112).putShort((short) 3).putInt(1) // Orientation, SHORT, count 1
                .putShort((short) orientation).putShort((short) 0);
        app1.putInt(0);                                            // no next IFD

        int at = 4 + ((jpeg[4] & 0xFF) << 8 | (jpeg[5] & 0xFF)); // SOI + APP0 marker + APP0 length
        byte[] out = new byte[jpeg.length + app1.capacity()];
        System.arraycopy(jpeg, 0, out, 0, at);
        System.arraycopy(app1.array(), 0, out, at, app1.capacity());
        System.arraycopy(jpeg, at, out, at + app1.capacity(), jpeg.length - at);
        return out;
    }

    // A WebP of the given size, to stand in for a stored image that's already under 256 px
    private static byte[] webpOfSide(int side) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(solid(side, side, Color.GREEN, false), "webp", out);
        return out.toByteArray();
    }
}
