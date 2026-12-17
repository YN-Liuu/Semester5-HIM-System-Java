package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Patient;
import org.apache.ibatis.annotations.Mapper;

/**
 * 病人住院记录数据访问接口（patient）。
 */
@Mapper
public interface PatientMapper extends BaseMapper<Patient> {
}
