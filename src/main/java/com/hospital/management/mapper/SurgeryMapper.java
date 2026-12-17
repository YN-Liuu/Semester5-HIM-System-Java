package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Surgery;
import org.apache.ibatis.annotations.Mapper;

/**
 * 手术数据访问接口（surgery）。
 */
@Mapper
public interface SurgeryMapper extends BaseMapper<Surgery> {
}
