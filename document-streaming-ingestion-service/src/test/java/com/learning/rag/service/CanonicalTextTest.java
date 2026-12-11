package com.learning.rag.service;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.SplittableRandom;

import static org.assertj.core.api.Assertions.assertThat;

/** Canonical extracted text (Batch 2B: HD-05/DEF-010 identity input, DEF-009 empty text, DEF-020 BOM). */
class CanonicalTextTest {

    @Test
    void removesBomAndNulAndNormalizesLineEndings() {
        assertThat(CanonicalText.of("\uFEFFline one\r\nline two\rline three\n")).isEqualTo("line one\nline two\nline three");
        assertThat(CanonicalText.of("a\u0000b\uFEFFc")).isEqualTo("abc");
        assertThat(CanonicalText.of("a\r\r\nb")).isEqualTo("a\n\nb");
    }

    @Test
    void trimsTheTextAndCapsWhitespaceRunsButKeepsInnerWhitespace() {
        assertThat(CanonicalText.of("  \n\t text \n with  inner\tspace \n\n ")).isEqualTo("text \n with  inner\tspace");
        String run = " ".repeat(500);
        assertThat(CanonicalText.of("a" + run + "b")).isEqualTo("a" + " ".repeat(CanonicalText.MAX_WHITESPACE_RUN) + "b");
    }

    @Test
    void emptyWhitespaceOnlyAndBomOnlyTextsAreEmpty() throws IOException {
        for (String s : new String[] {"", " ", "\n\r\n\t", "\uFEFF", "\uFEFF\u0000 \u3000 \u00A0"}) {
            assertThat(CanonicalText.of(s)).isEmpty();
            assertThat(CanonicalText.digest(new StringReader(s)).empty()).isTrue();
        }
    }

    @Test
    void replacesUnpairedSurrogatesAndKeepsPairs() {
        assertThat(CanonicalText.of("a\uD83Db")).isEqualTo("a\uFFFDb");
        assertThat(CanonicalText.of("a\uDE00b")).isEqualTo("a\uFFFDb");
        assertThat(CanonicalText.of("a\uD83D\uDE00b")).isEqualTo("a\uD83D\uDE00b");
        assertThat(CanonicalText.of("\uD83D")).isEqualTo("\uFFFD");
    }

    @Test
    void theDigestIsTheSha256OfTheUtf8CanonicalTextWhateverTheReadSizes() throws Exception {
        SplittableRandom r = new SplittableRandom(42);
        for (int i = 0; i < 500; i++) {
            String raw = (r.nextBoolean() ? "\uFEFF" : "") + StreamingChunkingPropertyTest.randomText(r, 3000)
                    .replace("\n", r.nextBoolean() ? "\r\n" : "\n");
            String canonical = CanonicalText.of(raw);
            String expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8)));
            CanonicalText.Digest whole = CanonicalText.digest(new StringReader(raw));
            CanonicalText.Digest jitter = CanonicalText.digest(StreamingChunkingPropertyTest.jittery(raw, r.split(), 7));
            assertThat(whole.sha256()).as("case %d", i).isEqualTo(expected).isEqualTo(jitter.sha256());
            assertThat(whole.length()).isEqualTo(canonical.length());
            assertThat(CanonicalText.of(canonical)).as("idempotent").isEqualTo(canonical);
        }
    }
    @Test
    void theDigestingReaderHashesExactlyWhatItReturnsAndEqualsTheDigest() throws Exception {
        SplittableRandom r = new SplittableRandom(7);
        for (int i = 0; i < 300; i++) {
            String raw = (r.nextBoolean() ? "\uFEFF" : "") + StreamingChunkingPropertyTest.randomText(r, 3000);
            CanonicalText.Digest expected = CanonicalText.digest(new StringReader(raw));
            StringBuilder seen = new StringBuilder();
            try (CanonicalText.DigestingReader in = CanonicalText.digesting(
                    StreamingChunkingPropertyTest.jittery(raw, r.split(), 5))) {
                char[] buffer = new char[1 + r.nextInt(64)];
                int n;
                while ((n = in.read(buffer, 0, buffer.length)) >= 0) {
                    seen.append(buffer, 0, n);
                }
                assertThat(in.endReached()).isTrue();
                assertThat(in.digest()).as("case %d", i).isEqualTo(expected);
            }
            assertThat(seen.toString()).isEqualTo(CanonicalText.of(raw));
        }
    }

    @Test
    void theDigestIsRefusedBeforeTheEndAndDrainCompletesIt() throws Exception {
        String raw = "alpha beta gamma ".repeat(1000);
        CanonicalText.DigestingReader in = CanonicalText.digesting(new StringReader(raw));
        char[] buffer = new char[100];
        assertThat(in.read(buffer)).isEqualTo(100);
        org.assertj.core.api.Assertions.assertThatThrownBy(in::digest).isInstanceOf(IllegalStateException.class);
        in.drain();
        assertThat(in.digest()).isEqualTo(CanonicalText.digest(new StringReader(raw)));
        assertThat(in.read(buffer)).isEqualTo(-1);
    }
}
