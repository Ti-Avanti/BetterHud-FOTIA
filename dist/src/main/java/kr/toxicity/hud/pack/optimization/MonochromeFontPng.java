package kr.toxicity.hud.pack.optimization;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** 将透明黑与不透明白组成的字形页无损写成 1 位灰度 PNG。 */
final class MonochromeFontPng {
    private static final long PNG_SIGNATURE = 0x89504e470d0a1a0aL;
    private static final int MAX_PIXELS = 8 * 1024 * 1024;

    private MonochromeFontPng() {}

    static byte[] compact(byte[] original) {
        if (original.length < 80) return original;
        ByteBuffer header = ByteBuffer.wrap(original);
        if (header.getLong() != PNG_SIGNATURE || header.getInt() != 13 || header.getInt() != 0x49484452)
            return original;
        int width = header.getInt();
        int height = header.getInt();
        if (width <= 0 || height <= 0 || (long) width * height > MAX_PIXELS) return original;

        try {
            byte[] packed = encode(readPng(original));
            return packed != null && packed.length < original.length ? packed : original;
        } catch (IOException e) {
            return original;
        }
    }

    /** 直接编码已渲染的字形页，彩色和半透明内容交给常规 PNG 编码器。 */
    static byte[] encode(BufferedImage image) throws IOException {
        int width = image.getWidth(), height = image.getHeight();
        if ((long) width * height > MAX_PIXELS) return null;
        byte[] rows = monochromeRows(image);
        if (rows == null) return null;

        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try (var deflate = new DeflaterOutputStream(compressed, deflater)) {
            deflate.write(rows);
        } finally {
            deflater.end();
        }
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        DataOutputStream png = new DataOutputStream(buffer);
        png.writeLong(PNG_SIGNATURE);
        byte[] ihdr = ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte) 1).array();
        writeChunk(png, 0x49484452, ihdr);
        writeChunk(png, 0x74524e53, new byte[]{0, 0});
        writeChunk(png, 0x49444154, compressed.toByteArray());
        writeChunk(png, 0x49454e44, new byte[0]);
        return buffer.toByteArray();
    }

    private static BufferedImage readPng(byte[] bytes) throws IOException {
        var reader = ImageIO.getImageReadersByFormatName("png").next();
        try (var input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(input, true, true);
            return reader.read(0);
        } finally {
            reader.dispose();
        }
    }

    private static byte[] monochromeRows(BufferedImage image) {
        int width = image.getWidth();
        int stride = 1 + (width + 7) / 8;
        int[] row = new int[width];
        byte[] rows = new byte[stride * image.getHeight()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            int offset = y * stride + 1;
            for (int x = 0; x < width; x++) {
                if (row[x] == 0) continue;
                if (row[x] != 0xffffffff) return null;
                rows[offset + (x >>> 3)] |= (byte) (0x80 >>> (x & 7));
            }
        }
        return rows;
    }

    private static void writeChunk(DataOutputStream out, int type, byte[] data) throws IOException {
        byte[] name = ByteBuffer.allocate(4).putInt(type).array();
        CRC32 crc = new CRC32();
        crc.update(name);
        crc.update(data);
        out.writeInt(data.length);
        out.write(name);
        out.write(data);
        out.writeInt((int) crc.getValue());
    }
}
