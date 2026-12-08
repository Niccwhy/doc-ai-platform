package cn.edu.zjut.backend.rag.mapper;

import cn.edu.zjut.backend.rag.dto.RetrievedEvidence;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface RagSearchMapper {

    @Select("""
            SELECT b.id AS "blockId",
                   tdr.document_id AS "documentId",
                   dv.id AS "documentVersionId",
                   d.file_name AS "fileName",
                   b.block_index AS "blockIndex",
                   b.block_type AS "blockType",
                   b.content AS "content",
                   b.source_location::text AS "sourceLocationJson",
                   1 - (b.embedding <=> CAST(#{embedding} AS vector)) AS "similarity"
            FROM task_document_rel tdr
            JOIN task t ON t.id = tdr.task_id
            JOIN document d ON d.id = tdr.document_id
            JOIN document_version dv
              ON dv.id = tdr.document_version_id
             AND dv.document_id = d.id
            JOIN document_block b ON b.document_version_id = dv.id
            WHERE t.id = #{taskId}
              AND t.dept_id = d.dept_id
              AND d.deleted_at IS NULL
              AND d.file_category = 'SOURCE'
              AND dv.parse_status = 'PARSED'
              AND b.embedding IS NOT NULL
            ORDER BY b.embedding <=> CAST(#{embedding} AS vector), b.id
            LIMIT #{topK}
            """)
    List<RetrievedEvidence> searchTaskSources(@Param("taskId") Long taskId,
                                               @Param("embedding") String embedding,
                                               @Param("topK") int topK);
}