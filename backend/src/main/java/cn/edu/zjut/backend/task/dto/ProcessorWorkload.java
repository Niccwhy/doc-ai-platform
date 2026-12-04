package cn.edu.zjut.backend.task.dto;

import lombok.Data;

/**
 * 处理员负载查询的数据库投影。
 */
@Data
public class ProcessorWorkload {

    private Long userId;
    private String username;
    private String realName;
    private long activeTaskCount;
    private long totalTaskCount;
}
