package ch.swisscom.kafka.schemaregistry.yang;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import ch.swisscom.kafka.schemaregistry.yang.compatibility.YangCompatibilityChecker;
import org.junit.Test;

import java.util.List;
import java.util.Properties;

/**
 * With {@code yang.compatibility.allow.unknown=true} the changes which the comparator cannot judge (a {@code must} or
 * {@code when} which is replaced) are accepted, the ones which break clients still are not. A configuration of the
 * registry, so it needs a registry of its own.
 */
public class YangAllowUnknownRegistryTest extends YangRegistryTestSupport {

    @Override
    protected Properties providerProperties() {
        Properties props = new Properties();
        props.setProperty(YangCompatibilityChecker.ALLOW_UNKNOWN_CONFIG, "true");
        return props;
    }

    @Test
    public void changesWhichCannotBeJudgedAreAccepted() throws Exception {
        register("rfc-must-when", demo("old", "rfc-must-when"));
        assertEquals(List.of(), check("rfc-must-when", demo("new", "rfc-must-when"), List.of()));
        register("rfc-must-when", demo("new", "rfc-must-when"));
        assertEquals(List.of(1, 2), restApp.restClient.getAllVersions("rfc-must-when"));
    }

    @Test
    public void changesWhichBreakClientsAreStillRefused() throws Exception {
        // rfc-restrictions has an unknown change (pattern) and an NBC one (range), the unknown one is not reported
        register("rfc-restrictions", demo("old", "rfc-restrictions"));
        List<String> reasons = check("rfc-restrictions", demo("new", "rfc-restrictions"), List.of());
        assertFalse(reasons.isEmpty());
        String text = String.join("\n", reasons);
        assertTrue(text, text.contains("range-moved"));
        assertFalse(text, text.contains("pattern-replaced"));
    }
}
