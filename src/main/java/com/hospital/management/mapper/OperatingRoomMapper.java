package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.OperatingRoom;
import org.apache.ibatis.annotations.Mapper;

/**
 * 手术室数据访问接口（operating_room）。
 */
@Mapper
public interface OperatingRoomMapper extends BaseMapper<OperatingRoom> {
}
