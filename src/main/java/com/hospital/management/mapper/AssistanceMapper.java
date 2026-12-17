package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Assistance;
import org.apache.ibatis.annotations.Mapper;

/**
 * 手术协助数据访问接口（assistance）。
 */
@Mapper
public interface AssistanceMapper extends BaseMapper<Assistance> {
}
