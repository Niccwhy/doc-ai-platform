package cn.edu.zjut.backend.document.mapper;

import cn.edu.zjut.backend.document.entity.SysTag;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface SysTagMapper extends BaseMapper<SysTag> {

    @Select("""
            SELECT t.*
            FROM sys_tag t
            JOIN document_tag_rel rel ON rel.tag_id = t.id
            WHERE rel.document_id = #{documentId}
              AND t.dept_id = #{deptId}
            ORDER BY t.tag_name, t.id
            """)
    List<SysTag> selectByDocumentInDept(@Param("documentId") Long documentId,
                                        @Param("deptId") Long deptId);
}
