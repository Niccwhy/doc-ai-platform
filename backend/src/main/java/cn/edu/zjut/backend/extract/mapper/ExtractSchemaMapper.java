package cn.edu.zjut.backend.extract.mapper;

import cn.edu.zjut.backend.extract.entity.ExtractSchema;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Update;

/**
 * schema_json 为 PostgreSQL jsonb，写入时显式转换，避免字符串参数类型不匹配。
 */
@Mapper
public interface ExtractSchemaMapper extends BaseMapper<ExtractSchema> {

    @Insert("""
            INSERT INTO extract_schema (dept_id, creator_id, name, prompt_text, schema_json)
            VALUES (#{deptId}, #{creatorId}, #{name}, #{promptText}, CAST(#{schemaJson} AS jsonb))
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertSchema(ExtractSchema schema);

    @Update("""
            UPDATE extract_schema
            SET name = #{name},
                prompt_text = #{promptText},
                schema_json = CAST(#{schemaJson} AS jsonb)
            WHERE id = #{id}
              AND dept_id = #{deptId}
            """)
    int updateSchema(ExtractSchema schema);
}
