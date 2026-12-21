package in.udyamnavigator.core.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IdentifierMaskerTest {
    @Test
    void masksIdentifiersToLastFourChars() {
        assertEquals("******234F", IdentifierMasker.mask("ABCDE1234F"));
        assertEquals("******3210", IdentifierMasker.mask("9876543210"));
        assertEquals("****", IdentifierMasker.mask("1234"));
        assertEquals("", IdentifierMasker.mask("   "));
        assertNull(IdentifierMasker.mask(null));
    }

    @Test
    void scrubsPanAndLongDigitsInLogs() {
        String scrubbed = IdentifierMasker.scrub("Synthetic PAN ABCDE1234F phone 9876543210");
        assertFalse(scrubbed.contains("ABCDE"));
        assertFalse(scrubbed.contains("987654"));
        assertTrue(scrubbed.contains("234F"));
        assertTrue(scrubbed.contains("3210"));
    }
}
