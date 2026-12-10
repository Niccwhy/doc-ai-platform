package cn.edu.zjut.backend.editable.mapper;

import cn.edu.zjut.backend.editable.entity.EditableDoc;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface EditableDocMapper extends BaseMapper<EditableDoc> {

    @Insert("""
            INSERT INTO editable_doc (dept_id, creator_id, title, source_task_id, status)
            VALUES (#{deptId}, #{creatorId}, #{title}, #{sourceTaskId}, #{status})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertDoc(EditableDoc doc);

    @Update("""
            UPDATE editable_doc
            SET title = #{title},
                status = #{status},
                updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
              AND dept_id = #{deptId}
            """)
    int updateDoc(EditableDoc doc);

    @Update("UPDATE editable_doc SET updated_at = CURRENT_TIMESTAMP WHERE id = #{id}")
    int touch(@Param("id") Long id);

    @Update("""
            UPDATE editable_doc
            SET status = #{status},
                updated_at = CURRENT_TIMESTAMP
            WHERE id = #{id}
            """)
    int updateStatus(@Param("id") Long id, @Param("status") String status);
}
