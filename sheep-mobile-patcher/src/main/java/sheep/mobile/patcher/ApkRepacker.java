package sheep.mobile.patcher;

import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Streaming APK repacker: preserves untouched STORED entries byte-for-byte,
 * replaces selected entries and adds new ones, aligning STORED data (4 bytes,
 * 4096 for .so) and writing a standard zip (no zip64 needed for game APKs).
 */
final class ApkRepacker {
    private ApkRepacker() {
    }

    static void repack(File inputApk, File outputApk, Map<String, byte[]> replacements, Map<String, byte[]> additions) throws IOException {
        File parent = outputApk.getAbsoluteFile().getParentFile();
        if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
            throw new IOException("unable to create output directory " + parent);
        }
        try (ZipFile zip = new ZipFile(inputApk); ZipWriter writer = new ZipWriter(new FileOutputStream(outputApk))) {
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String name = e.getName();
                if (e.isDirectory()) {
                    continue;
                }
                byte[] replacement = replacements.get(name);
                if (replacement != null) {
                    writer.writeBytes(name, replacement, 8, e.getTime() > 0 ? e.getTime() : System.currentTimeMillis());
                    continue;
                }
                if (additions.containsKey(name)) {
                    continue;
                }
                int method = e.getMethod();
                if (method == ZipEntry.STORED) {
                    try (InputStream in = zip.getInputStream(e)) {
                        writer.writeStreamStored(name, in, e.getSize(), e.getCrc(), e.getTime() > 0 ? e.getTime() : System.currentTimeMillis());
                    }
                } else {
                    byte[] data = readAll(zip.getInputStream(e));
                    writer.writeBytes(name, data, 8, e.getTime() > 0 ? e.getTime() : System.currentTimeMillis());
                }
            }
            for (Map.Entry<String, byte[]> add : additions.entrySet()) {
                if (zip.getEntry(add.getKey()) != null) {
                    continue;
                }
                writer.writeBytes(add.getKey(), add.getValue(), 8, System.currentTimeMillis());
            }
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        try (InputStream src = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = src.read(buf)) != -1) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    private static final class Cdr {
        String name;
        int method;
        int time;
        int date;
        long crc;
        long compSize;
        long size;
        long localOffset;
    }

    private static final class ZipWriter implements AutoCloseable {
        private final OutputStream out;
        private long offset;
        private final List<Cdr> records = new ArrayList<Cdr>();

        ZipWriter(OutputStream out) {
            this.out = new BufferedOutputStream(out, 1 << 16);
        }

        void writeBytes(String name, byte[] data, int method, long timeMillis) throws IOException {
            CRC32 crc = new CRC32();
            crc.update(data);
            byte[] stored = data;
            int useMethod = method;
            if (method == 0) {
                // stored: data must be raw
            } else {
                useMethod = 8;
                Deflater def = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
                def.setInput(data);
                def.finish();
                ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(64, data.length / 2));
                byte[] buf = new byte[65536];
                while (!def.finished()) {
                    int n = def.deflate(buf);
                    if (n > 0) {
                        bos.write(buf, 0, n);
                    }
                }
                def.end();
                stored = bos.toByteArray();
            }
            long localOffset = writeLocal(name, useMethod, timeMillis, crc.getValue(), stored.length, data.length);
            out.write(stored);
            offset += stored.length;
            addCdr(name, useMethod, timeMillis, crc.getValue(), stored.length, data.length, localOffset);
        }

        void writeStreamStored(String name, InputStream in, long size, long crc, long timeMillis) throws IOException {
            long localOffset = writeLocal(name, 0, timeMillis, crc, size, size);
            byte[] buf = new byte[65536];
            long written = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                written += n;
                offset += n;
            }
            if (written != size) {
                throw new IOException("unexpected size for stored entry " + name + ": expected " + size + ", got " + written);
            }
            addCdr(name, 0, timeMillis, crc, size, size, localOffset);
        }

        private long writeLocal(String name, int method, long timeMillis, long crc, long compSize, long size) throws IOException {
            byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
            long localOffset = offset;
            int[] dt = dosTime(timeMillis);
            byte[] extra = new byte[0];
            if (method == 0) {
                long align = name.endsWith(".so") ? 4096L : 4L;
                long base = offset + 30 + nameBytes.length;
                long pad = (align - ((base + 6) % align)) % align;
                int extraLen = (int) (6 + pad);
                extra = new byte[extraLen];
                // Android ZIP alignment extra field: id 0xD935, data size = 2 + padding, first 2 bytes = alignment
                putShort(extra, 0, 0xD935);
                putShort(extra, 2, (int) (extraLen - 4));
                putShort(extra, 4, (int) align);
            }
            writeInt(0x04034b50);
            writeShort(20);
            writeShort(0x0800); // UTF-8 names
            writeShort(method);
            writeShort(dt[0]);
            writeShort(dt[1]);
            writeInt((int) crc);
            writeInt((int) compSize);
            writeInt((int) size);
            writeShort(nameBytes.length);
            writeShort(extra.length);
            out.write(nameBytes);
            if (extra.length > 0) {
                out.write(extra);
            }
            offset += 30 + nameBytes.length + extra.length;
            return localOffset;
        }

        private void addCdr(String name, int method, long timeMillis, long crc, long compSize, long size, long localOffset) {
            Cdr c = new Cdr();
            c.name = name;
            c.method = method;
            int[] dt = dosTime(timeMillis);
            c.time = dt[0];
            c.date = dt[1];
            c.crc = crc;
            c.compSize = compSize;
            c.size = size;
            c.localOffset = localOffset;
            records.add(c);
        }

        private void finish() throws IOException {
            long cdOffset = offset;
            for (Cdr c : records) {
                byte[] nameBytes = c.name.getBytes(StandardCharsets.UTF_8);
                writeInt(0x02014b50);
                writeShort(20); // version made by
                writeShort(20); // version needed
                writeShort(0x0800);
                writeShort(c.method);
                writeShort(c.time);
                writeShort(c.date);
                writeInt((int) c.crc);
                writeInt((int) c.compSize);
                writeInt((int) c.size);
                writeShort(nameBytes.length);
                writeShort(0);
                writeShort(0);
                writeShort(0);
                writeShort(0);
                writeInt(0);
                writeInt((int) c.localOffset);
                out.write(nameBytes);
                offset += 46 + nameBytes.length;
            }
            long cdSize = offset - cdOffset;
            writeInt(0x06054b50);
            writeShort(0);
            writeShort(0);
            writeShort(records.size());
            writeShort(records.size());
            writeInt((int) cdSize);
            writeInt((int) cdOffset);
            writeShort(0);
            out.flush();
        }

        @Override
        public void close() throws IOException {
            try {
                finish();
            } finally {
                out.close();
            }
        }

        private void writeShort(int v) throws IOException {
            out.write(v & 0xFF);
            out.write((v >>> 8) & 0xFF);
        }

        private void writeInt(int v) throws IOException {
            out.write(v & 0xFF);
            out.write((v >>> 8) & 0xFF);
            out.write((v >>> 16) & 0xFF);
            out.write((v >>> 24) & 0xFF);
        }

        private static void putShort(byte[] b, int off, int v) {
            b[off] = (byte) (v & 0xFF);
            b[off + 1] = (byte) ((v >>> 8) & 0xFF);
        }

        private static int[] dosTime(long millis) {
            Calendar c = Calendar.getInstance();
            if (millis <= 0) {
                millis = System.currentTimeMillis();
            }
            c.setTimeInMillis(millis);
            int year = c.get(Calendar.YEAR);
            if (year < 1980) {
                year = 1980;
            }
            int time = ((c.get(Calendar.HOUR_OF_DAY) & 0x1F) << 11)
                    | ((c.get(Calendar.MINUTE) & 0x3F) << 5)
                    | ((c.get(Calendar.SECOND) / 2) & 0x1F);
            int date = (((year - 1980) & 0x7F) << 9)
                    | (((c.get(Calendar.MONTH) + 1) & 0x0F) << 5)
                    | (c.get(Calendar.DAY_OF_MONTH) & 0x1F);
            return new int[]{time, date};
        }
    }
}
