package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Bed;
import org.apache.ibatis.annotations.Mapper;

/**
 * 病床数据访问接口（bed）。
 */
@Mapper
public interface BedMapper extends BaseMapper<Bed> {
}
