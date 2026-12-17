package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Doctor;
import com.hospital.management.mapper.DoctorMapper;
import com.hospital.management.service.DoctorService;
import org.springframework.stereotype.Service;

/**
 * 医生服务实现（doctor）。
 */
@Service
public class DoctorServiceImpl extends ServiceImpl<DoctorMapper, Doctor> implements DoctorService {
}
