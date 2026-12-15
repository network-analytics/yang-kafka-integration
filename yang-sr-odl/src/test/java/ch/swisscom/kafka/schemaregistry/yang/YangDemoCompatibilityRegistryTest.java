package ch.swisscom.kafka.schemaregistry.yang;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.confluent.kafka.schemaregistry.CompatibilityLevel;
import io.confluent.kafka.schemaregistry.client.rest.entities.SchemaReference;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;
import io.confluent.kafka.schemaregistry.rest.exceptions.Errors;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The demo modules of the yang-comparator-yangtools ({@code src/test/resources/demo}) through a
 * real schema registry. Each {@code old/<module>.yang} is registered, then the registry is asked
 * about {@code new/<module>.yang}. The verdicts are the ones of the comparator, which are justified
 * statement by statement in the {@code new} files (RFC 7950 section 11, the {@code // BC} and
 * {@code // NBC} comments), so this also proves that the plugin hands the right schemas and
 * references to the comparator and gives the answer back to the client.
 *
 * <p>Every test method starts a Kafka and a registry, so the modules are checked in loops, with all
 * the wrong results reported at the end. The modules are independent subjects.
 *
 * <p>Not covered: {@code old/rfc-gone} and {@code new/rfc-added} are a module which is renamed. A
 * registry has the subjects side by side and cannot see a rename, {@code rfc-added} is just a new
 * module.
 */
public class YangDemoCompatibilityRegistryTest extends YangRegistryTestSupport {
  private static final List<SchemaReference> NONE = List.of();

  /**
   * @param module the module, also the subject
   * @param compatible whether the registry accepts {@code new/<module>} after {@code old/<module>}
   * @param oldReferences the modules which {@code old/<module>} includes or imports
   * @param newReferences the modules which {@code new/<module>} includes or imports
   * @param mentions what the reasons of a rejection have to point at: the nodes and statements of
   *     the demo file which are NBC (or UNKNOWN) there
   * @param withouts what the reasons must not point at: the changes which are BC there
   */
  private record Case(
      String module,
      boolean compatible,
      List<SchemaReference> oldReferences,
      List<SchemaReference> newReferences,
      List<String> mentions,
      List<String> withouts) {

    static Case ok(String module) {
      return new Case(module, true, NONE, NONE, List.of(), List.of());
    }

    static Case ok(
        String module, List<SchemaReference> oldReferences, List<SchemaReference> newReferences) {
      return new Case(module, true, oldReferences, newReferences, List.of(), List.of());
    }

    static Case breaks(String module, String... mentions) {
      return new Case(module, false, NONE, NONE, List.of(mentions), List.of());
    }

    static Case breaks(String module, List<SchemaReference> references, String... mentions) {
      return new Case(module, false, references, references, List.of(mentions), List.of());
    }

    Case without(String... withouts) {
      return new Case(
          module, compatible, oldReferences, newReferences, mentions, List.of(withouts));
    }
  }

  private static final List<Case> CASES =
      List.of(
          // the new module has a change which is NBC
          Case.breaks("demo-a", "demo-a:mtu", "demo-a:legacy"),
          Case.breaks("demo-b", List.of(reference("demo-types")), "demo-b:role"),
          Case.breaks("rfc-cardinality", "optional-to-mandatory"),
          Case.breaks("rfc-config", "config-to-state", "mandatory-state-to-config"),
          Case.breaks(
              "rfc-deleted-defs",
              "typedef t",
              "grouping g",
              "extension e",
              "feature f",
              "identity i",
              "rpc r",
              "notification n",
              "action act"),
          Case.breaks(
                  "rfc-enum-bits",
                  "enum-front",
                  "enum-reordered",
                  "enum-value-changed",
                  "bits-reordered",
                  "bit-position-changed",
                  "bits-front")
              .without("enum-append", "enum-front-explicit", "bits-append", "bits-front-explicit"),
          Case.breaks("rfc-identityref", "base rfc-identityref:a", "base-replaced")
              .without("two-bases-to-one", "base-added"),
          Case.breaks(
              "rfc-if-feature",
              "removed-from-mandatory",
              "rfc-if-feature:added",
              "container-added"),
          Case.breaks("rfc-namespace", "namespace urn:demo:rfc:namespace:v2"),
          Case.breaks(
                  "rfc-new-nodes",
                  "mandatory-in-existing-list",
                  "mandatory-leaf",
                  "mandatory-choice",
                  "min-list",
                  "plain-container",
                  "mandatory-of-old-feature",
                  "mandatory-top-level")
              .without(
                  "optional-leaf",
                  "with-default",
                  "presence-container",
                  "mandatory-of-new-feature",
                  "new-top-level"),
          Case.breaks(
              "rfc-obsolete", "typedef old-type", "identity old-id", "gone-leaf", "gone-container"),
          Case.breaks("rfc-order", "leafs-reordered", "cases-reordered"),
          Case.breaks("rfc-refactor", "node-renamed"),
          Case.breaks("rfc-restrictions", "range-moved", "pattern-replaced"),
          Case.breaks(
              "rfc-statements", "default-changed", "default-over-typedef-default", "units-changed"),
          Case.breaks("rfc-status", "obsolete-to-current"),
          Case.breaks(
              "rfc-type-replace",
              "int8-to-int16",
              "int32-to-uint32",
              "string-to-int32",
              "boolean-to-string",
              "enum-to-string",
              "decimal-digits"),
          // only changes which cannot be judged (must, when): rejected unless it is configured
          // otherwise
          Case.breaks("rfc-must-when", "must-replaced", "when-replaced"),
          // BC: the header, new definitions, new identities
          Case.ok("rfc-header"),
          Case.ok("rfc-identity"),
          Case.ok("rfc-new-defs"),
          // BC: a submodule is removed, its definitions are moved to the module
          Case.ok("rfc-merge", List.of(reference("rfc-merge-sub")), NONE),
          // BC: a submodule is added, the definitions are moved to it
          Case.ok("rfc-split", NONE, List.of(reference("rfc-split-sub"))));

  private static Case demoCase(String module) {
    return CASES.stream().filter(c -> c.module().equals(module)).findFirst().orElseThrow();
  }

  /** What a module imports or includes has to be in the registry before the module. */
  private void registerLibraries() throws Exception {
    register("demo-types", demo("deps", "demo-types"));
    register("rfc-merge-sub", demo("old", "rfc-merge-sub"));
    register("rfc-split-sub", demo("new", "rfc-split-sub"));
  }

  private void registerOld(Case c) throws Exception {
    register(c.module(), demo("old", c.module()), c.oldReferences());
  }

  private List<Integer> versions(String subject) throws Exception {
    return restApp.restClient.getAllVersions(subject);
  }

  @Test
  public void everyDemoModuleGetsTheVerdictOfTheComparator() throws Exception {
    registerLibraries();
    List<String> wrong = new ArrayList<>();
    for (Case c : CASES) {
      registerOld(c);
      List<String> reasons;
      try {
        reasons = check(c.module(), demo("new", c.module()), c.newReferences());
      } catch (RestClientException e) {
        wrong.add(
            c.module() + ": the registry failed with " + e.getStatus() + " " + e.getMessage());
        continue;
      }
      if (c.compatible() != reasons.isEmpty()) {
        wrong.add(
            c.module()
                + ": expected "
                + (c.compatible() ? "compatible" : "incompatible")
                + ", got "
                + reasons);
        continue;
      }
      String text = String.join("\n", reasons);
      for (String mention : c.mentions()) {
        if (!text.contains(mention)) {
          wrong.add(c.module() + ": the reasons do not mention '" + mention + "': " + reasons);
        }
      }
      for (String without : c.withouts()) {
        if (text.contains(without)) {
          wrong.add(
              c.module() + ": the reasons mention the compatible '" + without + "': " + reasons);
        }
      }
    }
    assertTrue(wrong.isEmpty(), "wrong verdicts:\n" + String.join("\n", wrong));
  }

  @Test
  public void aCompatibleVersionIsStoredAndAnIncompatibleOneIsRefused() throws Exception {
    registerLibraries();
    // a module on its own, and one which gets a submodule
    for (String module : List.of("rfc-new-defs", "rfc-split")) {
      Case c = demoCase(module);
      registerOld(c);
      register(module, demo("new", module), c.newReferences());
      assertEquals(List.of(1, 2), versions(module), module);
    }

    // a module on its own, and one with an import
    for (String module : List.of("rfc-cardinality", "demo-b")) {
      Case c = demoCase(module);
      registerOld(c);
      try {
        register(module, demo("new", module), c.newReferences());
        fail(module + " is not backward compatible and must not be registered");
      } catch (RestClientException e) {
        assertEquals(Errors.INCOMPATIBLE_SCHEMA_ERROR_CODE, e.getErrorCode(), module);
        assertEquals(409, e.getStatus(), module);
        assertTrue(e.getMessage().contains("non-backward-compatible"), e.getMessage());
      }
      assertEquals(List.of(1), versions(module), module + " keeps its version");
    }

    // a module which is new in the registry is not compared
    register("rfc-added", demo("new", "rfc-added"));
    assertEquals(List.of(1), versions("rfc-added"));
  }

  @Test
  public void theCompatibilityLevelDecidesWhichWayTheModulesAreCompared() throws Exception {
    registerLibraries();
    Case additive = demoCase("rfc-new-defs");
    Case removing = demoCase("rfc-deleted-defs");
    registerOld(additive);
    registerOld(removing);

    // BACKWARD: the new module has to accept what the old one accepted, so definitions can be added
    // not removed
    assertEquals(List.of(), check("rfc-new-defs", demo("new", "rfc-new-defs"), NONE));
    assertFalse(check("rfc-deleted-defs", demo("new", "rfc-deleted-defs"), NONE).isEmpty());

    // FORWARD: the old module has to accept what the new one produces, which is the other way round
    restApp.restClient.updateCompatibility(CompatibilityLevel.FORWARD.name, "rfc-new-defs");
    restApp.restClient.updateCompatibility(CompatibilityLevel.FORWARD.name, "rfc-deleted-defs");
    assertFalse(check("rfc-new-defs", demo("new", "rfc-new-defs"), NONE).isEmpty());
    assertEquals(List.of(), check("rfc-deleted-defs", demo("new", "rfc-deleted-defs"), NONE));

    // FULL: both, so neither adding nor removing definitions
    restApp.restClient.updateCompatibility(CompatibilityLevel.FULL.name, "rfc-new-defs");
    restApp.restClient.updateCompatibility(CompatibilityLevel.FULL.name, "rfc-deleted-defs");
    assertFalse(check("rfc-new-defs", demo("new", "rfc-new-defs"), NONE).isEmpty());
    assertFalse(check("rfc-deleted-defs", demo("new", "rfc-deleted-defs"), NONE).isEmpty());

    // NONE: the registry does not ask the plugin
    restApp.restClient.updateCompatibility(CompatibilityLevel.NONE.name, "rfc-deleted-defs");
    assertEquals(List.of(), check("rfc-deleted-defs", demo("new", "rfc-deleted-defs"), NONE));
  }

  @Test
  public void aNewVersionWithoutRevisionIsRefusedBeforeTheComparison() throws Exception {
    // it is compatible, only the revision is missing
    Case c = demoCase("rfc-new-defs");
    registerOld(c);
    String withoutRevision =
        demo("new", c.module()).replaceAll("(?m)^\\s*revision [^;]*;\\s*$", "");
    assertFalse(withoutRevision.contains("revision"));

    // asked about, the registry says why it is not acceptable
    List<String> reasons = check(c.module(), withoutRevision, NONE);
    assertEquals(1, reasons.size());
    assertTrue(reasons.get(0).contains("no revision statement"), reasons.toString());

    // asked to store it, the registry refuses the module as invalid (HTTP 422), not as incompatible
    try {
      register(c.module(), withoutRevision);
      fail("a module without revision must not be registered");
    } catch (RestClientException e) {
      assertEquals(Errors.INVALID_SCHEMA_ERROR_CODE, e.getErrorCode());
      assertTrue(e.getMessage().contains("no revision statement"), e.getMessage());
    }
    assertEquals(List.of(1), versions(c.module()));
  }
}
