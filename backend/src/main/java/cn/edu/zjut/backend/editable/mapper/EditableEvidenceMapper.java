package cn.edu.zjut.backend.editable.mapper;

import cn.edu.zjut.backend.editable.dto.EvidenceRefRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface EditableEvidenceMapper {

    @Select("""
            <script>
            SELECT b.id AS "blockId",
                   dv.id AS "documentVersionId",
                   dv.document_id AS "documentId"
            FROM document_block b
            JOIN document_version dv ON dv.id = b.document_version_id
            JOIN task_document_rel tdr
              ON tdr.document_version_id = dv.id
             AND tdr.document_id = dv.document_id
            JOIN task t ON t.id = tdr.task_id
            WHERE tdr.task_id = #{taskId}
              AND t.dept_id = #{deptId}
              AND b.id IN
              <foreach collection="blockIds" item="id" open="(" separator="," close=")">
                #{id}
              </foreach>
            </script>
            """)
    List<EvidenceRefRow> selectAuthorizedRefs(@Param("taskId") Long taskId,
                                              @Param("deptId") Long deptId,
                                              @Param("blockIds") List<Long> blockIds);
}
