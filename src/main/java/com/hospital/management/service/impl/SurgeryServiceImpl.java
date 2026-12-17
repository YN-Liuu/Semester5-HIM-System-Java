package com.hospital.management.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hospital.management.entity.Patient;
import com.hospital.management.entity.Surgery;
import com.hospital.management.mapper.SurgeryMapper;
import com.hospital.management.service.PatientService;
import com.hospital.management.service.SurgeryService;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * 手术服务实现（surgery）。
 * 校验范围严格限定为"同一手术室/主刀医生 + 同一日期 + 同一开始时间"，
 * 因为数据库只有 start_time，没有结束时间与时长，无法判断区间重叠。
 */
@Service
public class SurgeryServiceImpl extends ServiceImpl<SurgeryMapper, Surgery> implements SurgeryService {

    /**
     * PatientService 与 PatientServiceImpl 之间存在互相引用（患者删除需统计手术数），
     * 这里用 @Lazy 打破构造器循环依赖。
     */
    private final PatientService patientService;

    public SurgeryServiceImpl(@Lazy PatientService patientService) {
        this.patientService = patientService;
    }

    @Override
    public boolean hasRoomConflict(String roomNo, LocalDate surgeryDate, LocalTime startTime, String excludeSurgeryNo) {
        if (startTime == null) {
            return false;
        }
        return count(Wrappers.<Surgery>lambdaQuery()
                .eq(Surgery::getRoomNo, roomNo)
                .eq(Surgery::getSurgeryDate, surgeryDate)
                .eq(Surgery::getStartTime, startTime)
                .ne(excludeSurgeryNo != null && !excludeSurgeryNo.isBlank(),
                        Surgery::getSurgeryNo, excludeSurgeryNo)) > 0;
    }

    @Override
    public boolean hasDoctorConflict(String doctorNo, LocalDate surgeryDate, LocalTime startTime, String excludeSurgeryNo) {
        if (startTime == null) {
            return false;
        }
        return count(Wrappers.<Surgery>lambdaQuery()
                .eq(Surgery::getDoctorNo, doctorNo)
                .eq(Surgery::getSurgeryDate, surgeryDate)
                .eq(Surgery::getStartTime, startTime)
                .ne(excludeSurgeryNo != null && !excludeSurgeryNo.isBlank(),
                        Surgery::getSurgeryNo, excludeSurgeryNo)) > 0;
    }

    @Override
    public void validatePatientStayPeriod(String admissionNo, LocalDate surgeryDate) {
        if (admissionNo == null || admissionNo.isBlank()) {
            throw new IllegalArgumentException("住院号不能为空");
        }
        if (surgeryDate == null) {
            throw new IllegalArgumentException("手术日期不能为空");
        }

        Patient patient = patientService.getById(admissionNo.trim());
        if (patient == null) {
            throw new IllegalStateException("住院记录 " + admissionNo + " 不存在或已被删除");
        }
        if (surgeryDate.isBefore(patient.getAdmissionDate())) {
            throw new IllegalArgumentException("手术日期不能早于入院日期 " + patient.getAdmissionDate());
        }
        if (patient.getDischargeDate() != null && surgeryDate.isAfter(patient.getDischargeDate())) {
            throw new IllegalArgumentException("患者已于 " + patient.getDischargeDate()
                    + " 出院，手术日期不能晚于出院日期");
        }
    }
}
