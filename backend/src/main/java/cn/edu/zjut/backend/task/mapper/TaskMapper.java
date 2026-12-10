package cn.edu.zjut.backend.task.mapper;

import cn.edu.zjut.backend.task.dto.ProcessorWorkload;
import cn.edu.zjut.backend.task.entity.Task;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface TaskMapper extends BaseMapper<Task> {

    /**
     * 原子领取 EXTRACT_FILL 任务，避免重复点击并发执行。
     */
    @Update("""
            UPDATE task
            SET status = 'PROCESSING',
                completed_at = NULL
            WHERE id = #{taskId}
              AND dept_id = #{deptId}
              AND task_type = 'EXTRACT_FILL'
              AND status IN ('PENDING', 'FAILED', 'NEEDS_RERUN')
            """)
    int claimForExtraction(@Param("taskId") Long taskId, @Param("deptId") Long deptId);

    @Update("""
            UPDATE task
            SET status = #{status},
                completed_at = #{completedAt}
            WHERE id = #{taskId}
              AND status = 'PROCESSING'
            """)
    int finishExtraction(@Param("taskId") Long taskId,
                         @Param("status") String status,
                         @Param("completedAt") LocalDateTime completedAt);

    /**
     * 原子领取 EDIT_DOC 任务，首次生成、失败重试或 RERUN 前调用。
     */
    @Update("""
            UPDATE task
            SET status = 'PROCESSING',
                completed_at = NULL
            WHERE id = #{taskId}
              AND dept_id = #{deptId}
              AND task_type = 'EDIT_DOC'
              AND status IN ('PENDING', 'FAILED', 'NEEDS_RERUN')
            """)
    int claimForEditable(@Param("taskId") Long taskId, @Param("deptId") Long deptId);

    @Update("""
            UPDATE task
            SET result_editable_doc_id = #{editableDocId}
            WHERE id = #{taskId}
              AND dept_id = #{deptId}
              AND result_editable_doc_id IS NULL
            """)
    int updateResultEditableDoc(@Param("taskId") Long taskId,
                                @Param("deptId") Long deptId,
                                @Param("editableDocId") Long editableDocId);

    @Update("""
            UPDATE task
            SET status = #{status},
                completed_at = #{completedAt}
            WHERE id = #{taskId}
              AND dept_id = #{deptId}
              AND task_type = 'EDIT_DOC'
              AND status = 'PROCESSING'
            """)
    int finishEditable(@Param("taskId") Long taskId,
                       @Param("deptId") Long deptId,
                       @Param("status") String status,
                       @Param("completedAt") LocalDateTime completedAt);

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
