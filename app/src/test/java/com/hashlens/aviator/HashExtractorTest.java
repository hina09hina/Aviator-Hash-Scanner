package com.hashlens.aviator;

import org.junit.Test;
import java.util.Set;
import static org.junit.Assert.*;

public class HashExtractorTest {
    private static final String HASH =
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824";

    @Test public void detectsPlainSha256() {
        assertTrue(HashExtractor.extract("SHA-256: " + HASH).contains(HASH));
    }

    @Test public void detectsHashWithSpacesAndHyphens() {
        String spaced = HASH.substring(0, 16) + " " + HASH.substring(16, 32)
                + "-" + HASH.substring(32, 48) + " " + HASH.substring(48);
        assertTrue(HashExtractor.extract(spaced).contains(HASH));
    }

    @Test public void detectsHashWrappedAcrossLines() {
        String wrapped = HASH.substring(0, 32) + "\n" + HASH.substring(32);
        assertTrue(HashExtractor.extract(wrapped).contains(HASH));
    }

    @Test public void correctsCommonOcrConfusionsButReturnsHexOnly() {
        String confused = HASH.replace('0', 'O').replace('1', 'l');
        assertTrue(HashExtractor.extract(confused).contains(HASH));
    }


    @Test public void detectsTwoHashesOnOneLine() {
        String second = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";
        Set<String> values = HashExtractor.extract(HASH + " " + second);
        assertTrue(values.contains(HASH));
        assertTrue(values.contains(second));
    }

    @Test public void rejectsOtherLengthsAndNonHexText() {
        Set<String> values = HashExtractor.extract(HASH.substring(0, 32),
                HASH.substring(0, 40), "not-a-hash", "g" + HASH.substring(1));
        assertFalse(values.contains(HASH.substring(0, 32)));
        assertTrue(values.isEmpty());
    }
}
