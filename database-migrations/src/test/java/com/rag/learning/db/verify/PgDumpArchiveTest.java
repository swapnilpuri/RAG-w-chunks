package com.rag.learning.db.verify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** REV-B1-02: the pg_dump custom-format header names the dumped database; anything else is rejected. */
class PgDumpArchiveTest {

    @TempDir
    Path dir;

    /** A header as PostgreSQL 17's pg_dump writes it (WriteHead, archive version 1.16, intSize 4). */
    private static byte[] header(int minor, int format, String database) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.writeBytes("PGDMP".getBytes(StandardCharsets.US_ASCII));
        out.write(1);
        out.write(minor);
        out.write(0);
        out.write(4); // intSize
        out.write(8); // offSize
        out.write(format);
        if (minor >= 15) {
            out.write(0); // compression algorithm
        } else {
            writeInt(out, -1); // compression level
        }
        for (int v : new int[]{5, 4, 3, 2, 0, 126, 0}) { // 2026-01-02 03:04:05, isdst 0
            writeInt(out, v);
        }
        writeString(out, database);
        writeString(out, "17.12 (Debian 17.12-1.pgdg13+1)");
        writeString(out, "17.12 (Debian 17.12-1.pgdg13+1)");
        out.writeBytes(new byte[64]); // the table of contents follows
        return out.toByteArray();
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write(value < 0 ? 1 : 0);
        int v = Math.abs(value);
        for (int i = 0; i < 4; i++) {
            out.write(v & 0xFF);
            v >>>= 8;
        }
    }

    private static void writeString(ByteArrayOutputStream out, String s) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        writeInt(out, bytes.length);
        out.writeBytes(bytes);
    }

    @Test
    void readsTheDatabaseNameAndCreationTimeOfACustomFormatArchive() throws Exception {
        for (int minor : new int[]{14, 15, 16}) {
            Path file = Files.write(dir.resolve("v" + minor + ".dump"), header(minor, 1, "it_v0b_abc"));
            PgDumpArchive archive = PgDumpArchive.read(file);
            assertThat(archive.database()).isEqualTo("it_v0b_abc");
            assertThat(archive.archiveVersion()).isEqualTo("1." + minor + ".0");
            assertThat(archive.created()).isEqualTo(LocalDateTime.of(2026, 1, 2, 3, 4, 5));
            assertThat(archive.serverVersion()).startsWith("17.12");
        }
    }

    @Test
    void rejectsFilesThatAreNotCustomFormatArchives() throws Exception {
        Path plain = Files.writeString(dir.resolve("plain.sql"), "-- PostgreSQL database dump\nSELECT 1;\n");
        assertThatThrownBy(() -> PgDumpArchive.read(plain)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("magic PGDMP missing");
        Path tar = Files.write(dir.resolve("tar.dump"), header(16, 3, "db"));
        assertThatThrownBy(() -> PgDumpArchive.read(tar)).hasMessageContaining("not in custom format");
        Path old = Files.write(dir.resolve("old.dump"), header(11, 1, "db"));
        assertThatThrownBy(() -> PgDumpArchive.read(old)).hasMessageContaining("unsupported pg_dump archive version");
        byte[] full = header(16, 1, "db");
        Path truncated = Files.write(dir.resolve("truncated.dump"), Arrays.copyOf(full, 20));
        assertThatThrownBy(() -> PgDumpArchive.read(truncated)).hasMessageContaining("truncated");
        Path empty = Files.write(dir.resolve("noname.dump"), header(16, 1, ""));
        assertThatThrownBy(() -> PgDumpArchive.read(empty)).hasMessageContaining("names no database");
    }
}
