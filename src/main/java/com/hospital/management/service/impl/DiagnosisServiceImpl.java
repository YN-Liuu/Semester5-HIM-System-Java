package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Diagnosis;
import com.hospital.management.mapper.DiagnosisMapper;
import com.hospital.management.service.DiagnosisService;
import org.springframework.stereotype.Service;

/**
 * 诊断书服务实现（diagnosis）。
 */
@Service
public class DiagnosisServiceImpl extends ServiceImpl<DiagnosisMapper, Diagnosis> implements DiagnosisService {
}
