package com.hospital.management.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.hospital.management.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统用户数据访问接口（sys_user）。
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUser> {
}
