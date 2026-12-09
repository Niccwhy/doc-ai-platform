package cn.edu.zjut.backend.task.service;

import cn.edu.zjut.backend.exception.BizException;
import cn.edu.zjut.backend.task.entity.TaskLog;
import cn.edu.zjut.backend.task.mapper.TaskLogMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * 统一写入 task_log，detail 以 JSONB 保存。
 */
@Service
@RequiredArgsConstructor
public class TaskLogWriter {

    private final TaskLogMapper taskLogMapper;
    private final ObjectMapper objectMapper;

    public void write(Long taskId, Long operatorId, String action, Map<String, Object> detail) {
        TaskLog log = new TaskLog();
        log.setTaskId(taskId);
        log.setOperatorId(operatorId);
        log.setAction(action);
        if (detail != null && !detail.isEmpty()) {
            try {
                log.setDetail(objectMapper.writeValueAsString(detail));
            } catch (JsonProcessingException exception) {
                throw new BizException(500, "任务日志序列化失败", exception);
            }
        }
        taskLogMapper.insertLog(log);
    }
}
