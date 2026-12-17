package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Nurse;
import com.hospital.management.mapper.NurseMapper;
import com.hospital.management.service.NurseService;
import org.springframework.stereotype.Service;

/**
 * 护士服务实现（nurse）。
 */
@Service
public class NurseServiceImpl extends ServiceImpl<NurseMapper, Nurse> implements NurseService {
}
