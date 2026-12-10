package com.rag.learning.db.verify;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;

/**
 * Header of a {@code pg_dump -Fc} (custom format) archive (REV-B1-02: backup artifact association).
 *
 * <p>The header records the name of the database that was dumped, the server version and pg_dump's
 * own version ({@code WriteHead} in PostgreSQL's {@code pg_backup_archiver.c}). Restore verification and
 * adoption require that the backup file is such an archive and that it was taken from the source
 * database, so a manifest cannot be paired with a file of another database or a non-backup file.
 */
public record PgDumpArchive(String archiveVersion, String database, String serverVersion, String pgDumpVersion,
                            LocalDateTime created) {

    private static final int FORMAT_CUSTOM = 1;

    /** Reads and validates the header; throws {@link IllegalArgumentException} for anything else. */
    public static PgDumpArchive read(Path file) throws IOException {
        try (InputStream raw = Files.newInputStream(file); DataInputStream in = new DataInputStream(raw)) {
            byte[] magic = new byte[5];
            in.readFully(magic);
            if (!"PGDMP".equals(new String(magic, StandardCharsets.US_ASCII))) {
                throw new IllegalArgumentException("not a pg_dump archive (magic PGDMP missing): " + file.getFileName());
            }
            int major = in.readUnsignedByte();
            int minor = in.readUnsignedByte();
            int rev = in.readUnsignedByte();
            int intSize = in.readUnsignedByte();
            in.readUnsignedByte(); // offSize
            int format = in.readUnsignedByte();
            if (format != FORMAT_CUSTOM) {
                throw new IllegalArgumentException("pg_dump archive is not in custom format (-Fc), format code " + format);
            }
            if (major != 1 || minor < 12 || intSize < 1 || intSize > 8) {
                throw new IllegalArgumentException("unsupported pg_dump archive version " + major + "." + minor + "." + rev);
            }
            if (minor >= 15) {
                in.readUnsignedByte(); // compression algorithm
            } else {
                readInt(in, intSize); // compression level
            }
            int sec = readInt(in, intSize);
            int min = readInt(in, intSize);
            int hour = readInt(in, intSize);
            int mday = readInt(in, intSize);
            int mon = readInt(in, intSize);
            int year = readInt(in, intSize);
            readInt(in, intSize); // isdst
            String database = readString(in, intSize);
            String server = readString(in, intSize);
            String dump = readString(in, intSize);
            if (database == null || database.isEmpty()) {
                throw new IllegalArgumentException("pg_dump archive header names no database");
            }
            LocalDateTime created = LocalDateTime.of(year + 1900, mon + 1, mday, hour, min, Math.min(sec, 59));
            return new PgDumpArchive(major + "." + minor + "." + rev, database, server, dump, created);
        } catch (EOFException e) {
            throw new IllegalArgumentException("truncated pg_dump archive header: " + file.getFileName(), e);
        }
    }

    private static int readInt(DataInputStream in, int intSize) throws IOException {
        int sign = in.readUnsignedByte();
        long value = 0;
        for (int i = 0; i < intSize; i++) {
            value |= ((long) in.readUnsignedByte()) << (8 * i);
        }
        return (int) (sign == 0 ? value : -value);
    }

    private static String readString(DataInputStream in, int intSize) throws IOException {
        int length = readInt(in, intSize);
        if (length < 0) {
            return null;
        }
        if (length > 4096) {
            throw new IllegalArgumentException("implausible string length in pg_dump archive header: " + length);
        }
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
