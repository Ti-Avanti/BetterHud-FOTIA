package kr.toxicity.hud.pack;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** 黑白字形使用一位灰度通道，透明键保留原图的透明黑色。 */
public final class MonochromeFontPng {
    private MonochromeFontPng() {}

    public static byte[] encode(BufferedImage image, byte[] original) {
        int width = image.getWidth(), height = image.getHeight();
        if ((long) width * height > 8L * 1024 * 1024 || original.length < 80) return original;

        int[] row = new int[width];
        int stride = 1 + (width + 7) / 8;
        byte[] scanlines = new byte[stride * height];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int x = 0; x < width; x++) {
                int rgba = row[x];
                if (rgba == 0) continue;
                if (rgba != 0xffffffff) return original;
                scanlines[y * stride + 1 + (x >>> 3)] |= (byte) (0x80 >>> (x & 7));
            }
        }
        var compressed = new ByteArrayOutputStream();
        var deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try {
            try (var stream = new DeflaterOutputStream(compressed, deflater)) {
                stream.write(scanlines);
            }
            var out = new ByteArrayOutputStream();
            var png = new DataOutputStream(out);
            png.writeLong(0x89504e470d0a1a0aL);
            chunk(png, 0x49484452, ByteBuffer.allocate(13).putInt(width).putInt(height).put((byte) 1).array());
            chunk(png, 0x74524e53, new byte[]{0, 0});
            chunk(png, 0x49444154, compressed.toByteArray());
            chunk(png, 0x49454e44, new byte[0]);
            return out.size() < original.length ? out.toByteArray() : original;
        } catch (IOException ignored) {
            return original;
        } finally {
            deflater.end();
        }
    }

    private static void chunk(DataOutputStream out, int type, byte[] data) throws IOException {
        byte[] name = ByteBuffer.allocate(4).putInt(type).array();
        var crc = new CRC32();
        crc.update(name);
        crc.update(data);
        out.writeInt(data.length);
        out.write(name);
        out.write(data);
        out.writeInt((int) crc.getValue());
    }
}
