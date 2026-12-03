package cn.edu.zjut.backend.task.mapper;

import cn.edu.zjut.backend.task.entity.TaskLog;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface TaskLogMapper extends BaseMapper<TaskLog> {

    /**
     * detail 为 PostgreSQL jsonb，显式转换避免字符串参数类型不匹配。
     */
    @Insert("""
            INSERT INTO task_log (task_id, operator_id, action, detail)
            VALUES (#{log.taskId}, #{log.operatorId}, #{log.action}, CAST(#{log.detail} AS jsonb))
            """)
    int insertLog(@Param("log") TaskLog log);
}
