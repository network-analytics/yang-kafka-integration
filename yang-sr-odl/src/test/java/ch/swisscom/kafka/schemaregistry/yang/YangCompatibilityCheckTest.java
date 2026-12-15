package ch.swisscom.kafka.schemaregistry.yang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.confluent.kafka.schemaregistry.ParsedSchema;
import io.confluent.kafka.schemaregistry.client.rest.entities.Schema;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

public class YangCompatibilityCheckTest {
  private static final String V1 = module("2024-01-01", "leaf a { type string; }");

  private final YangSchemaProvider provider = new YangSchemaProvider();

  private static String module(String revision, String body) {
    return """
                module example {
                  yang-version 1.1;
                  namespace "urn:example";
                  prefix ex;
                  revision %s;
                  container c {
                    %s
                  }
                }
                """
        .formatted(revision, body);
  }

  private ParsedSchema parse(String text) {
    Schema schema =
        new Schema("example", null, null, YangSchema.TYPE, Collections.emptyList(), text);
    return provider.parseSchemaOrElseThrow(schema, true, false);
  }

  @Test
  public void identicalModuleIsCompatible() {
    assertEquals(Collections.emptyList(), parse(V1).isBackwardCompatible(parse(V1)));
  }

  @Test
  public void addedOptionalLeafIsCompatible() {
    ParsedSchema next =
        parse(module("2024-02-01", "leaf a { type string; } leaf b { type string; }"));
    assertEquals(Collections.emptyList(), next.isBackwardCompatible(parse(V1)));
  }

  @Test
  public void removedLeafIsNotCompatible() {
    ParsedSchema next = parse(module("2024-02-01", "leaf b { type string; }"));
    List<String> messages = next.isBackwardCompatible(parse(V1));
    assertFalse(messages.isEmpty());
    assertTrue(
        messages.stream().anyMatch(m -> m.contains("DELETE") && m.contains("'leaf a'")),
        messages.toString());
  }

  @Test
  public void addedMandatoryLeafIsNotCompatible() {
    ParsedSchema next =
        parse(
            module(
                "2024-02-01", "leaf a { type string; } leaf b { type string; mandatory true; }"));
    assertFalse(next.isBackwardCompatible(parse(V1)).isEmpty());
  }

  // For FULL the registry adds the reasons of the second direction to the list of the first one
  @Test
  public void theReasonsCanBeExtended() {
    ParsedSchema compatible =
        parse(module("2024-02-01", "leaf a { type string; } leaf b { type string; }"));
    ParsedSchema incompatible = parse(module("2024-02-01", "leaf b { type string; }"));
    assertTrue(compatible.isBackwardCompatible(parse(V1)).add("another reason"));
    assertTrue(incompatible.isBackwardCompatible(parse(V1)).add("another reason"));
  }
}
