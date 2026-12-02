package cn.edu.zjut.backend.document.mapper;

import cn.edu.zjut.backend.document.entity.DocumentTagRel;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface DocumentTagRelMapper extends BaseMapper<DocumentTagRel> {

    @Insert("""
            INSERT INTO document_tag_rel (document_id, tag_id)
            VALUES (#{documentId}, #{tagId})
            ON CONFLICT (document_id, tag_id) DO NOTHING
            """)
    int insertIfAbsent(@Param("documentId") Long documentId, @Param("tagId") Long tagId);
}
