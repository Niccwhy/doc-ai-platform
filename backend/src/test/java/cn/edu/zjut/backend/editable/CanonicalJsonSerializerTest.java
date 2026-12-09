package cn.edu.zjut.backend.editable;

import cn.edu.zjut.backend.editable.service.CanonicalJsonSerializer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CanonicalJsonSerializerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CanonicalJsonSerializer serializer = new CanonicalJsonSerializer(objectMapper);

    @Test
    void shouldSortObjectKeysAndUseLf() {
        ObjectNode node = objectMapper.createObjectNode();
        node.put("b", 2);
        node.put("a", 1);

        String json = serializer.serialize(node);

        assertThat(json).doesNotContain("\r");
        assertThat(json.indexOf("\"a\"")).isLessThan(json.indexOf("\"b\""));
        assertThat(json).contains("\n  \"a\"");
    }

    @Test
    void shouldWrapAndUnwrapEnvelope() {
        ObjectNode content = objectMapper.createObjectNode();
        content.put("type", "doc");
        content.putArray("content");

        ObjectNode envelope = serializer.wrapEnvelope(content);
        JsonNode unwrapped = serializer.unwrapContent(envelope);

        assertThat(envelope.get("schemaVersion").asInt()).isEqualTo(1);
        assertThat(envelope.get("editor").asText()).isEqualTo("tiptap");
        assertThat(unwrapped.get("type").asText()).isEqualTo("doc");
    }
}
