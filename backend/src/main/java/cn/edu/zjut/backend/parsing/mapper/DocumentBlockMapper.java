package cn.edu.zjut.backend.parsing.mapper;

import cn.edu.zjut.backend.parsing.entity.DocumentBlock;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DocumentBlockMapper extends BaseMapper<DocumentBlock> {

    @Delete("DELETE FROM document_block WHERE document_version_id = #{versionId}")
    int deleteByVersionId(@Param("versionId") Long versionId);

    @Insert("""
            INSERT INTO document_block
                (document_version_id, block_index, block_type, content, table_json,
                 source_location, embedding)
            VALUES
                (#{block.documentVersionId}, #{block.blockIndex}, #{block.blockType},
                 #{block.content}, CAST(#{block.tableJson} AS jsonb),
                 CAST(#{block.sourceLocation} AS jsonb),
                 CAST(#{block.embedding} AS vector))
            """)
    int insertParsedBlock(@Param("block") DocumentBlock block);

    /**
     * 预览解析块时排除体积较大的 embedding 向量。
     */
    @Select("""
            SELECT id, document_version_id, block_index, block_type, content,
                   table_json::text AS table_json,
                   source_location::text AS source_location,
                   created_at
            FROM document_block
            WHERE document_version_id = #{versionId}
            ORDER BY block_index
            """)
    List<DocumentBlock> selectPreviewByVersionId(@Param("versionId") Long versionId);
}
