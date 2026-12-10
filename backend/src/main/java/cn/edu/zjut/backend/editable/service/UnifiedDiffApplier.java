package cn.edu.zjut.backend.editable.service;

import cn.edu.zjut.backend.exception.BizException;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 自研严格 unified diff 应用器：只接受单文件 content.json，按原始行号精确匹配，
 * 上下文必须唯一，禁止模糊匹配和自动偏移。
 */
@Component
public class UnifiedDiffApplier {

    private static final Pattern HUNK_HEADER =
            Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@.*$");
    private static final int MAX_PATCH_LENGTH = 1024 * 1024;
    private static final int MAX_HUNKS = 500;

    public String apply(String baseText, String patchText) {
        if (patchText == null || patchText.isBlank()) {
            throw new BizException(502, "AI 返回的补丁为空");
        }
        if (patchText.length() > MAX_PATCH_LENGTH) {
            throw new BizException(502, "补丁超过大小限制");
        }

        List<String> baseLines = splitLines(baseText);
        List<Hunk> hunks = parse(patchText);
        hunks.sort(Comparator.comparingInt(Hunk::oldStart).reversed());

        int laterStart = Integer.MAX_VALUE;
        for (Hunk hunk : hunks) {
            int start = hunk.oldStart - 1;
            if (start < 0 || start + hunk.oldLines.size() > baseLines.size()) {
                throw new BizException(502, "补丁行号超出基线范围");
            }
            if (start + hunk.oldLines.size() > laterStart) {
                throw new BizException(502, "补丁 hunk 互相重叠");
            }
            if (hunk.oldLines.isEmpty()) {
                throw new BizException(502, "补丁缺少基线上下文");
            }
            List<String> actual = baseLines.subList(start, start + hunk.oldLines.size());
            if (!actual.equals(hunk.oldLines)) {
                throw new BizException(502, "补丁上下文与基线不匹配");
            }
            if (countOccurrences(baseLines, hunk.oldLines) != 1) {
                throw new BizException(502, "补丁上下文在基线中不唯一");
            }
            baseLines.subList(start, start + hunk.oldLines.size()).clear();
            baseLines.addAll(start, hunk.newLines);
            laterStart = start;
        }

        String result = String.join("\n", baseLines);
        return baseText.endsWith("\n") ? result + "\n" : result;
    }

    private List<Hunk> parse(String patchText) {
        String normalized = patchText.replace("\r\n", "\n").replace('\r', '\n');
        String[] lines = normalized.split("\n", -1);
        List<Hunk> hunks = new ArrayList<>();
        int fileHeaders = 0;
        int index = 0;
        while (index < lines.length) {
            String line = lines[index];
            if (line.startsWith("--- ") || line.startsWith("+++ ")) {
                validateFileHeader(line);
                fileHeaders++;
                index++;
                continue;
            }
            Matcher matcher = HUNK_HEADER.matcher(line);
            if (!matcher.matches()) {
                if (line.isBlank()) {
                    index++;
                    continue;
                }
                throw new BizException(502, "无法解析补丁行: " + line);
            }
            int oldStart = Integer.parseInt(matcher.group(1));
            int oldCount = matcher.group(2) == null ? 1 : Integer.parseInt(matcher.group(2));
            int newCount = matcher.group(4) == null ? 1 : Integer.parseInt(matcher.group(4));

            List<String> oldLines = new ArrayList<>();
            List<String> newLines = new ArrayList<>();
            index++;
            while (index < lines.length
                    && !lines[index].startsWith("@@")
                    && !lines[index].startsWith("--- ")
                    && !lines[index].startsWith("+++ ")) {
                String body = lines[index];
                if (body.isEmpty()) {
                    break;
                }
                if (body.startsWith("\\ No newline")) {
                    index++;
                    continue;
                }
                char prefix = body.isEmpty() ? ' ' : body.charAt(0);
                String content = body.isEmpty() ? "" : body.substring(1);
                switch (prefix) {
                    case ' ' -> {
                        oldLines.add(content);
                        newLines.add(content);
                    }
                    case '-' -> oldLines.add(content);
                    case '+' -> newLines.add(content);
                    default -> throw new BizException(502, "不支持的补丁行前缀: " + body);
                }
                index++;
            }
            if (oldLines.size() != oldCount || newLines.size() != newCount) {
                throw new BizException(502, "补丁 hunk 行数与头部不一致");
            }
            hunks.add(new Hunk(oldStart, oldLines, newLines));
            if (hunks.size() > MAX_HUNKS) {
                throw new BizException(502, "补丁 hunk 数量超过限制");
            }
        }

        if (fileHeaders != 0 && fileHeaders != 2) {
            throw new BizException(502, "补丁必须且只能包含一个文件头");
        }
        if (hunks.isEmpty()) {
            throw new BizException(502, "补丁不包含有效 hunk");
        }
        return hunks;
    }

    private static void validateFileHeader(String line) {
        String path = line.substring(4).trim();
        if (!path.endsWith("content.json")) {
            throw new BizException(502, "补丁只允许修改 content.json");
        }
    }

    private static List<String> splitLines(String text) {
        String value = text.endsWith("\n") ? text.substring(0, text.length() - 1) : text;
        List<String> lines = new ArrayList<>();
        int start = 0;
        for (int index = 0; index < value.length(); index++) {
            if (value.charAt(index) == '\n') {
                lines.add(value.substring(start, index));
                start = index + 1;
            }
        }
        lines.add(value.substring(start));
        return lines;
    }

    private static int countOccurrences(List<String> lines, List<String> block) {
        int count = 0;
        for (int start = 0; start + block.size() <= lines.size(); start++) {
            if (lines.subList(start, start + block.size()).equals(block)) {
                count++;
                if (count > 1) {
                    return count;
                }
            }
        }
        return count;
    }

    private record Hunk(int oldStart, List<String> oldLines, List<String> newLines) {
    }
}
