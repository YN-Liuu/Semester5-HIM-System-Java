package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.OperatingRoom;
import com.hospital.management.mapper.OperatingRoomMapper;
import com.hospital.management.service.OperatingRoomService;
import org.springframework.stereotype.Service;

/**
 * 手术室服务实现（operating_room）。
 */
@Service
public class OperatingRoomServiceImpl extends ServiceImpl<OperatingRoomMapper, OperatingRoom> implements OperatingRoomService {
}
