package cn.edu.zjut.backend.task.mapper;

import cn.edu.zjut.backend.task.dto.ProcessorWorkload;
import cn.edu.zjut.backend.task.entity.Task;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface TaskMapper extends BaseMapper<Task> {

    /**
     * 查询部门内启用处理员的当前任务负载及历史任务总量。
     */
    @Select("""
            SELECT u.id AS user_id,
                   u.username,
                   u.real_name,
                   COALESCE(t.active_task_count, 0) AS active_task_count,
                   COALESCE(t.total_task_count, 0) AS total_task_count
            FROM sys_user u
            LEFT JOIN (
                SELECT assignee_id,
                       COUNT(*) FILTER (WHERE status IN ('PENDING', 'PROCESSING')) AS active_task_count,
                       COUNT(*) AS total_task_count
                FROM task
                WHERE dept_id = #{deptId}
                  AND assignee_id IS NOT NULL
                GROUP BY assignee_id
            ) t ON t.assignee_id = u.id
            WHERE u.dept_id = #{deptId}
              AND u.role = 'PROCESSOR'
              AND u.status = 1
              AND u.deleted_at IS NULL
            ORDER BY u.id
            """)
    List<ProcessorWorkload> selectProcessorWorkload(@Param("deptId") Long deptId);
}
