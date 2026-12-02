package cn.edu.zjut.backend.parsing.mapper;

import cn.edu.zjut.backend.parsing.entity.DocumentBlock;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DocumentBlockMapper extends BaseMapper<DocumentBlock> {

    @Delete("DELETE FROM document_block WHERE document_version_id = #{versionId}")
    int deleteByVersionId(@Param("versionId") Long versionId);

    @Insert("""
            INSERT INTO document_block
                (document_version_id, block_index, block_type, content, table_json, embedding)
            VALUES
                (#{block.documentVersionId}, #{block.blockIndex}, #{block.blockType},
                 #{block.content}, CAST(#{block.tableJson} AS jsonb),
                 CAST(#{block.embedding} AS vector))
            """)
    int insertParsedBlock(@Param("block") DocumentBlock block);
}
