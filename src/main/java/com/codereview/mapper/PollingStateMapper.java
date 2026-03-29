package com.codereview.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codereview.model.entity.PollingState;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 轮询状态 Mapper
 */
@Mapper
public interface PollingStateMapper extends BaseMapper<PollingState> {

    /**
     * 根据项目ID和分支查找轮询状态
     */
    @Select("SELECT * FROM polling_state WHERE project_id = #{projectId} AND branch = #{branch}")
    PollingState findByProjectIdAndBranch(String projectId, String branch);
}
