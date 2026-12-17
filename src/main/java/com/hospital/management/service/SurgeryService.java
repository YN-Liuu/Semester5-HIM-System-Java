package com.hospital.management.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.hospital.management.entity.Surgery;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 手术服务接口（surgery）。
 * 本接口只提供手术排期校验能力，手术协助人员由独立模块维护。
 * 数据库没有结束时间与时长字段，因此只能校验"同一天 + 同一开始时间"的精确冲突，
 * 无法判断手术时间区间是否重叠。
 */
public interface SurgeryService extends IService<Surgery> {

    /**
     * 检查同一手术室在同一天、同一开始时间是否已有其他手术。
     *
     * @param roomNo          手术室编号
     * @param surgeryDate     手术日期
     * @param startTime       开始时间，为空时不参与冲突检查
     * @param excludeSurgeryNo 需要排除的手术编号（编辑时为当前手术），新增时传 null
     * @return true 表示存在冲突
     */
    boolean hasRoomConflict(String roomNo, LocalDate surgeryDate, LocalTime startTime, String excludeSurgeryNo);

    /**
     * 检查同一主刀医生在同一天、同一开始时间是否已有其他主刀手术。
     * 不检查医生作为协助人员的安排。
     */
    boolean hasDoctorConflict(String doctorNo, LocalDate surgeryDate, LocalTime startTime, String excludeSurgeryNo);

    /**
     * 校验手术日期是否落在患者住院区间内。
     * 在院患者只要求不早于入院日期；已出院患者还要求不晚于出院日期。
     */
    void validatePatientStayPeriod(String admissionNo, LocalDate surgeryDate);
}
