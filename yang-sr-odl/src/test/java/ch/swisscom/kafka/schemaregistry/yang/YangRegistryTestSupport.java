package ch.swisscom.kafka.schemaregistry.yang;

import io.confluent.kafka.schemaregistry.ClusterTestHarness;
import io.confluent.kafka.schemaregistry.CompatibilityLevel;
import io.confluent.kafka.schemaregistry.client.rest.entities.SchemaReference;
import io.confluent.kafka.schemaregistry.client.rest.entities.requests.RegisterSchemaRequest;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;

/**
 * An embedded Kafka and schema registry which runs the {@link YangSchemaProvider}, and the calls of a client against
 * it. The registry decides over its REST API, so the tests see what a producer or an operator sees.
 */
public abstract class YangRegistryTestSupport extends ClusterTestHarness {
    /** The demo modules of the comparator: {@code old}, {@code new} and the {@code deps} which both import. */
    static final String DEMO = "/demo/";

    /** Backward is what the registry of a producer of data models runs with, the harness itself has none. */
    protected YangRegistryTestSupport() {
        super(DEFAULT_NUM_BROKERS, true, CompatibilityLevel.BACKWARD.name);
    }

    @Override
    protected Properties getSchemaRegistryProperties() {
        Properties props = new Properties();
        props.setProperty("schema.providers", YangSchemaProvider.class.getName());
        props.putAll(providerProperties());
        return props;
    }

    /** What a test adds to the configuration of the registry, and so of the provider. */
    protected Properties providerProperties() {
        return new Properties();
    }

    static String demo(String directory, String module) {
        String path = DEMO + directory + "/" + module + ".yang";
        try (InputStream in = YangRegistryTestSupport.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalArgumentException("no test resource " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(path, e);
        }
    }

    static RegisterSchemaRequest request(String yang, List<SchemaReference> references) {
        RegisterSchemaRequest request = new RegisterSchemaRequest();
        request.setSchema(yang);
        request.setSchemaType(YangSchema.TYPE);
        request.setReferences(references);
        return request;
    }

    /** The reference to version 1 of a module which is registered under its own name. */
    static SchemaReference reference(String subject) {
        return new SchemaReference(subject, subject, 1);
    }

    protected int register(String subject, String yang, List<SchemaReference> references) throws Exception {
        return restApp.restClient.registerSchema(request(yang, references), subject, false).getId();
    }

    protected int register(String subject, String yang) throws Exception {
        return register(subject, yang, List.of());
    }

    /** What the registry says to the question "may this be the next version", empty if it may. */
    protected List<String> check(String subject, String yang, List<SchemaReference> references)
            throws IOException, RestClientException {
        return restApp.restClient.testCompatibility(request(yang, references), subject, "latest", false, true);
    }
}
