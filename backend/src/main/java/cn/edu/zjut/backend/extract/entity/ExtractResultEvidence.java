package cn.edu.zjut.backend.extract.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("extract_result_evidence")
public class ExtractResultEvidence {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long resultId;
    private Long evidenceBlockId;
    private Integer ordinal;
}
