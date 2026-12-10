package cn.edu.zjut.backend.editable;

import cn.edu.zjut.backend.editable.service.UnifiedDiffApplier;
import cn.edu.zjut.backend.exception.BizException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UnifiedDiffApplierTest {

    private final UnifiedDiffApplier applier = new UnifiedDiffApplier();

    @Test
    void shouldApplyExactPatch() {
        String base = "{\n  \"a\": 1,\n  \"b\": 2\n}\n";
        String patch = """
                --- a/content.json
                +++ b/content.json
                @@ -1,4 +1,4 @@
                 {
                -  "a": 1,
                +  "a": 2,
                   "b": 2
                 }
                """;

        String result = applier.apply(base, patch);

        assertThat(result).contains("\"a\": 2");
        assertThat(result).contains("\"b\": 2");
    }

    @Test
    void shouldRejectContextMismatch() {
        String base = "{\n  \"a\": 9,\n  \"b\": 2\n}\n";
        String patch = """
                --- a/content.json
                +++ b/content.json
                @@ -1,4 +1,4 @@
                 {
                -  "a": 1,
                +  "a": 2,
                   "b": 2
                 }
                """;

        assertThatThrownBy(() -> applier.apply(base, patch))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不匹配");
    }

    @Test
    void shouldRejectNonContentJsonFile() {
        String base = "{}\n";
        String patch = """
                --- a/other.json
                +++ b/other.json
                @@ -1,1 +1,1 @@
                -{}
                +{"a":1}
                """;

        assertThatThrownBy(() -> applier.apply(base, patch))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("content.json");
    }

    @Test
    void shouldRejectNonUniqueContext() {
        String base = "x\nx\n";
        String patch = """
                --- a/content.json
                +++ b/content.json
                @@ -1,1 +1,1 @@
                -x
                +y
                """;

        assertThatThrownBy(() -> applier.apply(base, patch))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("不唯一");
    }
}
