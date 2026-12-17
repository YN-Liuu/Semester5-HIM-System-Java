package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Nurse;
import org.apache.ibatis.annotations.Mapper;

/**
 * 护士数据访问接口（nurse）。
 */
@Mapper
public interface NurseMapper extends BaseMapper<Nurse> {
}
