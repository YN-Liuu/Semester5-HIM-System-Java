package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Bed;
import com.hospital.management.mapper.BedMapper;
import com.hospital.management.service.BedService;
import org.springframework.stereotype.Service;

/**
 * 病床服务实现（bed）。
 */
@Service
public class BedServiceImpl extends ServiceImpl<BedMapper, Bed> implements BedService {
}
