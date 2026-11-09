package ch.swisscom.kafka.schemaregistry.yang;

import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.client.rest.entities.Schema;
import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class YangSchemaProviderRevisionTest {
    private static final String WITHOUT_REVISION = """
            module example {
              yang-version 1.1;
              namespace "urn:example";
              prefix ex;
              leaf a { type string; }
            }
            """;

    private static final String WITH_REVISION = """
            module example {
              yang-version 1.1;
              namespace "urn:example";
              prefix ex;
              revision 2026-01-31;
              leaf a { type string; }
            }
            """;

    private static final String SUBMODULE_WITHOUT_REVISION = """
            submodule example-sub {
              yang-version 1.1;
              belongs-to example { prefix ex; }
              leaf b { type string; }
            }
            """;

    private final YangSchemaProvider provider = new YangSchemaProvider();

    private static Schema schema(String subject, String text) {
        return new Schema(subject, null, null, YangSchema.TYPE, Collections.emptyList(), text);
    }

    @Test
    public void newModuleWithRevisionIsAccepted() {
        ParsedSchema parsed = provider.parseSchemaOrElseThrow(schema("example", WITH_REVISION), true, false);
        assertNotNull(parsed);
        assertEquals("example", parsed.name());
    }

    @Test
    public void newModuleWithoutRevisionIsRejected() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> provider.parseSchemaOrElseThrow(schema("example", WITHOUT_REVISION), true, false));
        assertTrue(e.getMessage(), e.getMessage().contains("example has no revision statement"));
    }

    @Test
    public void newSubmoduleWithoutRevisionIsRejected() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> provider.parseSchemaOrElseThrow(schema("example-sub", SUBMODULE_WITHOUT_REVISION), true, false));
        assertTrue(e.getMessage(), e.getMessage().contains("example-sub has no revision statement"));
    }

    @Test
    public void registeredModuleWithoutRevisionIsStillParsed() {
        ParsedSchema parsed = provider.parseSchemaOrElseThrow(schema("example", WITHOUT_REVISION), false, false);
        assertNotNull(parsed);
    }

    @Test
    public void syntaxErrorIsReportedByTheParser() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> provider.parseSchemaOrElseThrow(schema("example", "module example {"), true, false));
        assertFalse(e.getMessage(), e.getMessage().contains("no revision statement"));
    }

    @Test
    public void invalidRevisionDateIsRejected() {
        String invalid = WITH_REVISION.replace("2026-01-31", "2026-13-45");
        assertThrows(RuntimeException.class,
                () -> provider.parseSchemaOrElseThrow(schema("example", invalid), true, false));
    }
}
