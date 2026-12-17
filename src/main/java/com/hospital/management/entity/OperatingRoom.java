package com.hospital.management.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 手术室（对应表 operating_room）。
 */
@Data
@TableName("operating_room")
public class OperatingRoom {

    /** 手术室编号，业务主键，非自增 */
    @TableId(value = "room_no", type = IdType.INPUT)
    private String roomNo;

    /** 手术室类型 */
    private String type;

    /** 记录创建时间 */
    private LocalDateTime createdAt;

    /** 记录更新时间 */
    private LocalDateTime updatedAt;
}
