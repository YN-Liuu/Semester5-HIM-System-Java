package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Prescription;
import org.apache.ibatis.annotations.Mapper;

/**
 * 处方药品行数据访问接口（prescription）。
 */
@Mapper
public interface PrescriptionMapper extends BaseMapper<Prescription> {
}
