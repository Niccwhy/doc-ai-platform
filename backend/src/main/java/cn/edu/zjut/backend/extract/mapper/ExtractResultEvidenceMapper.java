package cn.edu.zjut.backend.extract.mapper;

import cn.edu.zjut.backend.extract.entity.ExtractResultEvidence;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface ExtractResultEvidenceMapper extends BaseMapper<ExtractResultEvidence> {

    @Insert("""
            INSERT INTO extract_result_evidence (result_id, evidence_block_id, ordinal)
            VALUES (#{resultId}, #{evidenceBlockId}, #{ordinal})
            ON CONFLICT (result_id, evidence_block_id) DO NOTHING
            """)
    int insertEvidence(ExtractResultEvidence evidence);
}
