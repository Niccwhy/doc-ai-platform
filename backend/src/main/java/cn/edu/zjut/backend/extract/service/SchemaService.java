package cn.edu.zjut.backend.extract.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.extract.dto.SchemaDetailResponse;
import cn.edu.zjut.backend.extract.dto.SchemaRequest;
import cn.edu.zjut.backend.extract.dto.SchemaSummaryResponse;
import cn.edu.zjut.backend.extract.entity.ExtractSchema;
import cn.edu.zjut.backend.extract.mapper.ExtractSchemaMapper;
import cn.edu.zjut.backend.extract.model.SchemaModel;
import cn.edu.zjut.backend.security.TenantAccessChecker;
import cn.edu.zjut.backend.security.UserContext;
import cn.edu.zjut.backend.security.UserContextHolder;
import cn.edu.zjut.backend.task.entity.Task;
import cn.edu.zjut.backend.task.mapper.TaskMapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 部门内抽取 Schema 的最小管理能力。
 */
@Service
@RequiredArgsConstructor
public class SchemaService {

    private static final int MAX_NAME_LENGTH = 128;
    private static final int MAX_PROMPT_LENGTH = 4000;

    private final ExtractSchemaMapper schemaMapper;
    private final TaskMapper taskMapper;
    private final SchemaValidator schemaValidator;
    private final TenantAccessChecker tenantAccessChecker;
    private final ObjectMapper objectMapper;

    public List<SchemaSummaryResponse> listSchemas() {
        UserContext user = UserContextHolder.getRequired();
        return schemaMapper.selectList(new LambdaQueryWrapper<ExtractSchema>()
                        .eq(ExtractSchema::getDeptId, user.deptId())
                        .orderByAsc(ExtractSchema::getName)
                        .orderByAsc(ExtractSchema::getId))
                .stream()
                .map(SchemaService::toSummary)
                .toList();
    }

    public SchemaDetailResponse getSchema(Long schemaId) {
        UserContext user = UserContextHolder.getRequired();
        return toDetail(findSchema(schemaId, user.deptId()));
    }

    @Transactional
    public SchemaDetailResponse createSchema(SchemaRequest request) {
        UserContext user = requireEditor();
        String name = normalizeName(request.name());
        String promptText = normalizePromptText(request.promptText());
        SchemaModel model = schemaValidator.validateAndNormalize(request.schemaJson());

        ExtractSchema schema = new ExtractSchema();
        schema.setDeptId(user.deptId());
        schema.setCreatorId(user.userId());
        schema.setName(name);
        schema.setPromptText(promptText);
        schema.setSchemaJson(model.normalizedJson());
        try {
            schemaMapper.insertSchema(schema);
        } catch (DataIntegrityViolationException exception) {
            throw new BizException(409, "当前部门已存在同名 Schema", exception);
        }
        return toDetail(findSchema(schema.getId(), user.deptId()));
    }

    @Transactional
    public SchemaDetailResponse updateSchema(Long schemaId, SchemaRequest request) {
        UserContext user = requireEditor();
        ExtractSchema schema = findSchema(schemaId, user.deptId());
        if (countReferencingTasks(user.deptId(), schemaId) > 0) {
            throw new BizException(409, "Schema 已被任务引用，请新建 Schema 而不是原地修改");
        }

        String name = normalizeName(request.name());
        String promptText = normalizePromptText(request.promptText());
        SchemaModel model = schemaValidator.validateAndNormalize(request.schemaJson());

        schema.setName(name);
        schema.setPromptText(promptText);
        schema.setSchemaJson(model.normalizedJson());
        try {
            if (schemaMapper.updateSchema(schema) == 0) {
                throw new BizException(404, "Schema 不存在");
            }
        } catch (DataIntegrityViolationException exception) {
            throw new BizException(409, "当前部门已存在同名 Schema", exception);
        }
        return toDetail(findSchema(schemaId, user.deptId()));
    }

    @Transactional
    public void deleteSchema(Long schemaId) {
        UserContext user = requireEditor();
        findSchema(schemaId, user.deptId());
        if (countReferencingTasks(user.deptId(), schemaId) > 0) {
            throw new BizException(409, "Schema 已被任务引用，不能删除");
        }
        schemaMapper.deleteById(schemaId);
    }

    private UserContext requireEditor() {
        UserContext user = UserContextHolder.getRequired();
        tenantAccessChecker.requireAnyRole("ADMIN", "DISPATCHER");
        tenantAccessChecker.requireSameDepartment(user.deptId());
        return user;
    }

    private ExtractSchema findSchema(Long schemaId, Long deptId) {
        if (schemaId == null || schemaId <= 0) {
            throw new BizException(400, "schemaId 无效");
        }
        ExtractSchema schema = schemaMapper.selectOne(new LambdaQueryWrapper<ExtractSchema>()
                .eq(ExtractSchema::getId, schemaId)
                .eq(ExtractSchema::getDeptId, deptId));
        if (schema == null) {
            throw new BizException(404, "Schema 不存在或不属于当前部门");
        }
        return schema;
    }

    private long countReferencingTasks(Long deptId, Long schemaId) {
        return taskMapper.selectCount(new LambdaQueryWrapper<Task>()
                .eq(Task::getDeptId, deptId)
                .eq(Task::getSchemaId, schemaId));
    }

    private SchemaDetailResponse toDetail(ExtractSchema schema) {
        return new SchemaDetailResponse(
                schema.getId(),
                schema.getName(),
                schema.getPromptText(),
                readSchemaJson(schema),
                schema.getCreatorId(),
                schema.getCreatedAt());
    }

    private JsonNode readSchemaJson(ExtractSchema schema) {
        if (!StringUtils.hasText(schema.getSchemaJson())) {
            throw new BizException(500, "Schema 数据损坏");
        }
        try {
            return objectMapper.readTree(schema.getSchemaJson());
        } catch (JsonProcessingException exception) {
            throw new BizException(500, "Schema 数据损坏", exception);
        }
    }

    private static SchemaSummaryResponse toSummary(ExtractSchema schema) {
        return new SchemaSummaryResponse(
                schema.getId(), schema.getName(), schema.getPromptText(), schema.getCreatedAt());
    }

    private static String normalizeName(String name) {
        if (!StringUtils.hasText(name)) {
            throw new BizException(400, "Schema 名称不能为空");
        }
        String normalized = name.strip();
        if (normalized.length() > MAX_NAME_LENGTH) {
            throw new BizException(400, "Schema 名称不能超过 " + MAX_NAME_LENGTH + " 个字符");
        }
        return normalized;
    }

    private static String normalizePromptText(String promptText) {
        if (!StringUtils.hasText(promptText)) {
            return null;
        }
        String normalized = promptText.strip();
        if (normalized.length() > MAX_PROMPT_LENGTH) {
            throw new BizException(400, "抽取说明不能超过 " + MAX_PROMPT_LENGTH + " 个字符");
        }
        return normalized;
    }
}
