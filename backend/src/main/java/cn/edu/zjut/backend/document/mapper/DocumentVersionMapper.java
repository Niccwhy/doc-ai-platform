package cn.edu.zjut.backend.document.mapper;

import cn.edu.zjut.backend.document.entity.DocumentVersion;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DocumentVersionMapper extends BaseMapper<DocumentVersion> {

		@Update("""
						UPDATE document_version
						SET parse_status = 'PARSING'
						WHERE id = #{versionId}
							AND parse_status IN ('UPLOADED', 'FAILED')
						""")
		int claimForParsing(@Param("versionId") Long versionId);

		@Update("UPDATE document_version SET parse_status = 'PARSED' WHERE id = #{versionId}")
		int markParsed(@Param("versionId") Long versionId);

		@Update("UPDATE document_version SET parse_status = 'FAILED' WHERE id = #{versionId}")
		int markParseFailed(@Param("versionId") Long versionId);
}
