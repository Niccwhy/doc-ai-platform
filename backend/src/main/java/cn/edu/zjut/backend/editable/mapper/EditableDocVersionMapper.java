package cn.edu.zjut.backend.editable.mapper;

import cn.edu.zjut.backend.editable.entity.EditableDocVersion;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface EditableDocVersionMapper extends BaseMapper<EditableDocVersion> {

    @Insert("""
            INSERT INTO editable_doc_version
                (editable_doc_id, version_no, content_json, operation_type, created_by)
            VALUES
                (#{editableDocId}, #{versionNo}, CAST(#{contentJson} AS jsonb),
                 #{operationType}, #{createdBy})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insertVersion(EditableDocVersion version);

    @Select("SELECT COALESCE(MAX(version_no), 0) FROM editable_doc_version WHERE editable_doc_id = #{docId}")
    int selectMaxVersionNo(@Param("docId") Long docId);

    @Select("""
            SELECT id,
                   editable_doc_id AS "editableDocId",
                   version_no AS "versionNo",
                   content_json::text AS "contentJson",
                   operation_type AS "operationType",
                   created_by AS "createdBy",
                   created_at AS "createdAt"
            FROM editable_doc_version
            WHERE editable_doc_id = #{docId}
            ORDER BY version_no DESC
            LIMIT 1
            """)
    EditableDocVersion selectCurrent(@Param("docId") Long docId);

    @Select("""
            SELECT id,
                   editable_doc_id AS "editableDocId",
                   version_no AS "versionNo",
                   content_json::text AS "contentJson",
                   operation_type AS "operationType",
                   created_by AS "createdBy",
                   created_at AS "createdAt"
            FROM editable_doc_version
            WHERE editable_doc_id = #{docId}
              AND id = #{versionId}
            """)
    EditableDocVersion selectVersion(@Param("docId") Long docId, @Param("versionId") Long versionId);

    @Select("""
            SELECT id,
                   editable_doc_id AS "editableDocId",
                   version_no AS "versionNo",
                   content_json::text AS "contentJson",
                   operation_type AS "operationType",
                   created_by AS "createdBy",
                   created_at AS "createdAt"
            FROM editable_doc_version
            WHERE editable_doc_id = #{docId}
            ORDER BY version_no ASC
            """)
    List<EditableDocVersion> selectByDoc(@Param("docId") Long docId);

    @Delete("DELETE FROM editable_doc_version WHERE editable_doc_id = #{docId} AND version_no > #{versionNo}")
    int deleteAfterVersion(@Param("docId") Long docId, @Param("versionNo") Integer versionNo);
}
