package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.Receipt;
import org.apache.ibatis.annotations.Mapper;

/**
 * 收据数据访问接口（receipt）。
 */
@Mapper
public interface ReceiptMapper extends BaseMapper<Receipt> {
}
