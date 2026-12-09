package cn.edu.zjut.backend.extract.mapper;

import cn.edu.zjut.backend.extract.dto.ExtractEvidenceRow;
import cn.edu.zjut.backend.extract.entity.ExtractResult;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ExtractResultMapper extends BaseMapper<ExtractResult> {

    @Delete("DELETE FROM extract_result WHERE task_id = #{taskId} AND is_modified = 0")
    int deleteUnmodifiedByTask(@Param("taskId") Long taskId);

    @Insert("""
            INSERT INTO extract_result
                (task_id, document_id, schema_path, instance_path, value_json, status, confidence, is_modified)
            VALUES
                (#{taskId}, #{documentId}, #{schemaPath}, #{instancePath},
                 CAST(#{valueJson} AS jsonb), #{status}, #{confidence}, 0)
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertResult(ExtractResult result);

    @Update("""
            UPDATE extract_result
            SET value_json = CAST(#{valueJson} AS jsonb),
                status = #{status},
                is_modified = 1
            WHERE id = #{resultId}
              AND task_id = #{taskId}
            """)
    int updateManualValue(@Param("taskId") Long taskId,
                          @Param("resultId") Long resultId,
                          @Param("valueJson") String valueJson,
                          @Param("status") String status);

    @Select("""
            SELECT id,
                   task_id AS "taskId",
                   document_id AS "documentId",
                   schema_path AS "schemaPath",
                   instance_path AS "instancePath",
                   value_json::text AS "valueJson",
                   status,
                   confidence,
                   is_modified AS "isModified",
                   created_at AS "createdAt"
            FROM extract_result
            WHERE task_id = #{taskId}
            ORDER BY schema_path, instance_path, id
            """)
    List<ExtractResult> selectByTask(@Param("taskId") Long taskId);

    @Select("""
            SELECT e.result_id AS "resultId",
                   b.id AS "blockId",
                   dv.document_id AS "documentId",
                   dv.id AS "documentVersionId",
                   d.file_name AS "fileName",
                   b.block_index AS "blockIndex",
                   b.block_type AS "blockType",
                   b.content AS "content",
                   b.source_location::text AS "sourceLocationJson"
            FROM extract_result_evidence e
            JOIN extract_result r ON r.id = e.result_id
            JOIN document_block b ON b.id = e.evidence_block_id
            JOIN document_version dv ON dv.id = b.document_version_id
            JOIN document d ON d.id = dv.document_id
            WHERE r.task_id = #{taskId}
            ORDER BY e.result_id, e.ordinal, b.id
            """)
    List<ExtractEvidenceRow> selectEvidenceByTask(@Param("taskId") Long taskId);
}
