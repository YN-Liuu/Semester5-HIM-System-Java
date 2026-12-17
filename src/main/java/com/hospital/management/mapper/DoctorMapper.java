package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Doctor;
import org.apache.ibatis.annotations.Mapper;

/**
 * 医生数据访问接口（doctor）。
 */
@Mapper
public interface DoctorMapper extends BaseMapper<Doctor> {
}
