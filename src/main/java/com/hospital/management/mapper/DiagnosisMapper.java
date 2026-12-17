package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Diagnosis;
import org.apache.ibatis.annotations.Mapper;

/**
 * 诊断书数据访问接口（diagnosis）。
 */
@Mapper
public interface DiagnosisMapper extends BaseMapper<Diagnosis> {
}
